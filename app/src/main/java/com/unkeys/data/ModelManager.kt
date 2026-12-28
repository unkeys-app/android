package com.unkeys.data

import android.content.Context
import android.os.StatFs
import com.unkeys.BuildConfig
import com.unkeys.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

sealed interface ModelDownloadState {
    data object Idle : ModelDownloadState
    data class Downloading(val progress: Float, val downloadedMb: Int, val totalMb: Int) : ModelDownloadState
    data class Error(val message: String) : ModelDownloadState
}

/**
 * Downloads uncompressed ONNX model files directly from Hugging Face using parallel HTTP Range
 * streams — zero archive extraction wait time and minimal temporary disk usage.
 */
class ModelManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val appLanguageProvider: () -> String = { "" },
) {
    private val modelsRoot = File(context.noBackupFilesDir, "models").apply { mkdirs() }

    private fun locCtx(): Context = LocaleHelper.wrapContext(context, appLanguageProvider())

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val activeJobs = mutableMapOf<String, Job>()
    private val activeCancelFlags = mutableMapOf<String, AtomicBoolean>()
    private val activeLock = Any()

    private fun notifyForeground(spec: ModelSpec, progress: Float, doneMb: Int, totalMb: Int) {
        val activeCount = synchronized(activeLock) { activeJobs.size.coerceAtLeast(1) }
        ModelDownloadService.updateProgress(
            context = context,
            modelId = spec.id,
            modelName = spec.displayName,
            doneMb = doneMb,
            totalMb = totalMb,
            progress = progress,
            activeCount = activeCount,
        )
    }

    private fun stopForegroundIfIdle() {
        val empty = synchronized(activeLock) { activeJobs.isEmpty() }
        if (empty) {
            ModelDownloadService.stop(context)
        }
    }

    private val _downloadedIds = MutableStateFlow<Set<String>>(scanDownloadedIds())
    val downloadedIds: StateFlow<Set<String>> = _downloadedIds.asStateFlow()

    private val _downloadStates = MutableStateFlow<Map<String, ModelDownloadState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, ModelDownloadState>> = _downloadStates.asStateFlow()

    fun modelDir(spec: ModelSpec): File = File(modelsRoot, spec.id)

    fun availableSpaceMb(): Long {
        return try {
            val stat = StatFs(modelsRoot.absolutePath)
            stat.availableBytes / (1024L * 1024L)
        } catch (_: Exception) {
            Long.MAX_VALUE
        }
    }

    fun refreshDownloaded() {
        _downloadedIds.value = scanDownloadedIds()
    }

    fun startDownload(spec: ModelSpec, onComplete: (() -> Unit)? = null) {
        val alreadyActive = synchronized(activeLock) { activeJobs[spec.id]?.isActive == true }
        if (alreadyActive) return
        val requiredMb = spec.downloadSizeMb.toLong() + 80L
        val freeMb = availableSpaceMb()
        if (freeMb < requiredMb) {
            setState(
                spec.id,
                ModelDownloadState.Error(locCtx().getString(R.string.dl_error_low_space, requiredMb)),
            )
            return
        }

        val cancelled = AtomicBoolean(false)
        val job = scope.launch(Dispatchers.IO) {
            val stagingDir = File(modelsRoot, "${spec.id}.staging")
            val finalDir = modelDir(spec)

            try {
                if (cancelled.get()) return@launch
                setState(spec.id, ModelDownloadState.Downloading(0f, 0, spec.downloadSizeMb))
                notifyForeground(spec, 0f, 0, spec.downloadSizeMb)
                if (stagingDir.exists()) stagingDir.deleteRecursively()
                stagingDir.mkdirs()

                val fileNames = spec.files.requiredFileNames()
                // Wrap async fan-out in coroutineScope so transient network failures
                // (e.g. mobile data -> Wi-Fi switch) are caught cleanly instead of crashing appScope.
                val fileInfos = coroutineScope {
                    fileNames.map { name ->
                        async { probeFile(spec.fileUrl(name), name) }
                    }.awaitAll()
                }
                if (cancelled.get()) throw CancellationException("Cancelled")

                val knownTotal = fileInfos.sumOf { it.size.coerceAtLeast(0L) }
                val totalBytes = if (knownTotal > 0L) knownTotal else spec.downloadSizeMb * 1024L * 1024L
                val totalMb = (totalBytes / (1024L * 1024L)).toInt().coerceAtLeast(1)

                val downloadedCounter = AtomicLong(0L)
                val lastEmitMs = AtomicLong(0L)
                val lastNotifMs = AtomicLong(0L)

                fun onBytes(delta: Long) {
                    if (cancelled.get()) return
                    val done = downloadedCounter.addAndGet(delta).coerceAtLeast(0L)
                    val now = System.currentTimeMillis()
                    val prev = lastEmitMs.get()
                    if ((now - prev >= 100L || done >= totalBytes) && lastEmitMs.compareAndSet(prev, now)) {
                        if (cancelled.get()) return
                        val progress = (done.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        val doneMb = (done / (1024L * 1024L)).toInt()
                        setState(spec.id, ModelDownloadState.Downloading(progress, doneMb, totalMb))
                        val prevNotif = lastNotifMs.get()
                        if ((now - prevNotif >= 450L || done >= totalBytes) && lastNotifMs.compareAndSet(prevNotif, now)) {
                            notifyForeground(spec, progress, doneMb, totalMb)
                        }
                    }
                }

                // Download all model files concurrently; large files are also split into Range chunks
                coroutineScope {
                    fileInfos.map { info ->
                        async {
                            val outFile = File(stagingDir, info.name)
                            if (info.supportsRanges && info.size >= PARALLEL_THRESHOLD_BYTES) {
                                downloadParallelRanges(info.url, outFile, info.size, ::onBytes)
                            } else {
                                downloadSingleStreamWithRetry(info.url, outFile, info.supportsRanges, ::onBytes)
                            }
                        }
                    }.awaitAll()
                }
                if (cancelled.get()) throw CancellationException("Cancelled")

                val missing = fileNames.filter { !File(stagingDir, it).isFile }
                if (missing.isNotEmpty()) {
                    throw IllegalStateException(
                        locCtx().getString(R.string.dl_error_missing_files, missing.joinToString()),
                    )
                }

                // Verify SHA-256 checksums for files that specify a digest in models.json
                for ((fileName, expectedHash) in spec.sha256) {
                    val file = File(stagingDir, fileName)
                    if (file.isFile && !verifyFileSha256(file, expectedHash)) {
                        file.delete()
                        throw SecurityException(
                            locCtx().getString(R.string.dl_error_checksum, fileName),
                        )
                    }
                }

                if (finalDir.exists()) finalDir.deleteRecursively()
                if (!stagingDir.renameTo(finalDir)) {
                    stagingDir.copyRecursively(finalDir, overwrite = true)
                    stagingDir.deleteRecursively()
                }

                _downloadedIds.value = scanDownloadedIds()
                setState(spec.id, ModelDownloadState.Idle)
                withContext(Dispatchers.Main) {
                    if (!cancelled.get()) onComplete?.invoke()
                }
            } catch (ce: CancellationException) {
                stagingDir.deleteRecursively()
                setState(spec.id, ModelDownloadState.Idle)
                throw ce
            } catch (e: Exception) {
                stagingDir.deleteRecursively()
                if (!cancelled.get()) {
                    setState(
                        spec.id,
                        ModelDownloadState.Error(e.message ?: locCtx().getString(R.string.dl_error_generic)),
                    )
                } else {
                    setState(spec.id, ModelDownloadState.Idle)
                }
            } finally {
                synchronized(activeLock) {
                    activeJobs.remove(spec.id)
                    activeCancelFlags.remove(spec.id)
                }
                stopForegroundIfIdle()
            }
        }
        synchronized(activeLock) {
            activeJobs[spec.id] = job
            activeCancelFlags[spec.id] = cancelled
        }
    }

    fun cancelDownload(modelId: String) {
        val (job, flag) = synchronized(activeLock) {
            activeJobs.remove(modelId) to activeCancelFlags.remove(modelId)
        }
        flag?.set(true)
        setState(modelId, ModelDownloadState.Idle)
        job?.cancel()
        stopForegroundIfIdle()
    }

    fun cancelAllDownloads() {
        val snapshot = synchronized(activeLock) {
            val copy = activeJobs.toMap()
            activeCancelFlags.values.forEach { it.set(true) }
            activeJobs.clear()
            activeCancelFlags.clear()
            copy
        }
        snapshot.forEach { (id, job) ->
            setState(id, ModelDownloadState.Idle)
            job.cancel()
        }
        stopForegroundIfIdle()
    }

    fun deleteModel(spec: ModelSpec) {
        cancelDownload(spec.id)
        val dir = modelDir(spec)
        if (dir.exists()) dir.deleteRecursively()
        _downloadedIds.value = scanDownloadedIds()
        setState(spec.id, ModelDownloadState.Idle)
    }

    private data class RemoteFileInfo(
        val name: String,
        val url: String,
        val size: Long,
        val supportsRanges: Boolean,
    )

    private fun probeFile(url: String, name: String): RemoteFileInfo {
        return try {
            val request = Request.Builder()
                .url(url)
                .head()
                .header("User-Agent", USER_AGENT)
                .build()
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code} ($name)")
                }
                val size = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                val acceptRanges = resp.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
                RemoteFileInfo(name, resp.request.url.toString(), size, acceptRanges)
            }
        } catch (e: IllegalStateException) {
            throw e
        } catch (_: Exception) {
            RemoteFileInfo(name, url, -1L, false)
        }
    }

    private suspend fun downloadParallelRanges(
        url: String,
        outFile: File,
        totalSize: Long,
        onBytes: (Long) -> Unit,
    ) {
        // Pre-allocate exact target size once so parallel writers write non-overlapping regions safely
        RandomAccessFile(outFile, "rw").use { it.setLength(totalSize) }

        val parts = PARALLEL_PARTS
        val chunkSize = (totalSize + parts - 1) / parts
        val ranges = (0 until parts).mapNotNull { idx ->
            val start = idx * chunkSize
            val end = minOf(totalSize - 1, start + chunkSize - 1)
            if (start <= end) start to end else null
        }

        val fileProgress = AtomicLong(0L)
        fun onChunkBytes(delta: Long) {
            fileProgress.addAndGet(delta)
            onBytes(delta)
        }

        val failedRange = try {
            coroutineScope {
                ranges.map { (start, end) ->
                    async(Dispatchers.IO) {
                        downloadRangeSegment(url, outFile, start, end, ::onChunkBytes)
                    }
                }.awaitAll()
            }
            false
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            true
        }

        if (failedRange) {
            // Roll back partial byte count before retrying as a single stream
            onBytes(-fileProgress.get())
            if (outFile.exists()) outFile.delete()
            downloadSingleStreamWithRetry(url, outFile, supportsRanges = false, onBytes = onBytes)
        }
    }

    private suspend fun downloadRangeSegment(
        url: String,
        outFile: File,
        start: Long,
        end: Long,
        onBytes: (Long) -> Unit,
    ) {
        var currentStart = start
        var lastError: Exception? = null
        for (attempt in 0 until MAX_RETRIES) {
            currentCoroutineContext().ensureActive()
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Range", "bytes=$currentStart-$end")
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (response.code != 206) {
                        throw IllegalStateException("Range not honored: HTTP ${response.code}")
                    }
                    response.body.byteStream().use { input ->
                        RandomAccessFile(outFile, "rw").use { raf ->
                            raf.seek(currentStart)
                            val buffer = ByteArray(IO_BUFFER_BYTES)
                            var expectedRemaining = end - currentStart + 1
                            while (expectedRemaining > 0) {
                                currentCoroutineContext().ensureActive()
                                val toRead = minOf(buffer.size.toLong(), expectedRemaining).toInt()
                                val read = input.read(buffer, 0, toRead)
                                if (read == -1) break
                                raf.write(buffer, 0, read)
                                currentStart += read
                                expectedRemaining -= read
                                onBytes(read.toLong())
                            }
                            if (expectedRemaining > 0) {
                                throw java.io.IOException("Incomplete range segment")
                            }
                        }
                    }
                }
                return
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: IllegalStateException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (attempt < MAX_RETRIES - 1) {
                    delay(1200L * (attempt + 1))
                }
            }
        }
        throw lastError ?: java.io.IOException("Range download failed")
    }

    private suspend fun downloadSingleStreamWithRetry(
        url: String,
        outFile: File,
        supportsRanges: Boolean,
        onBytes: (Long) -> Unit,
    ) {
        var lastError: Exception? = null
        var reportedBytes = 0L
        for (attempt in 0 until MAX_RETRIES) {
            currentCoroutineContext().ensureActive()
            try {
                val resumeFrom = if (supportsRanges && outFile.isFile) outFile.length() else 0L
                val deltaTracker = AtomicLong(0L)
                val restarted = downloadSingleStream(url, outFile, resumeFrom) { delta ->
                    deltaTracker.addAndGet(delta)
                    onBytes(delta)
                }
                if (restarted) {
                    reportedBytes = deltaTracker.get()
                } else {
                    reportedBytes += deltaTracker.get()
                }
                return
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastError = e
                if (!supportsRanges) {
                    onBytes(-reportedBytes)
                    reportedBytes = 0L
                    if (outFile.exists()) outFile.delete()
                } else {
                    reportedBytes = if (outFile.isFile) outFile.length() else 0L
                }
                if (attempt < MAX_RETRIES - 1) {
                    delay(1200L * (attempt + 1))
                }
            }
        }
        throw lastError ?: java.io.IOException("Download failed")
    }

    /**
     * Streams [url] into [outFile]. If [resumeFrom] > 0, sends a `Range` header and appends on HTTP 206.
     * Returns `true` if the server ignored Range and restarted from byte 0.
     */
    private suspend fun downloadSingleStream(
        url: String,
        outFile: File,
        resumeFrom: Long,
        onBytes: (Long) -> Unit,
    ): Boolean {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
        if (resumeFrom > 0L) {
            builder.header("Range", "bytes=$resumeFrom-")
        }

        httpClient.newCall(builder.build()).execute().use { response ->
            val appending = resumeFrom > 0L && response.code == 206
            if (!response.isSuccessful && response.code != 416) {
                throw IllegalStateException("HTTP ${response.code}")
            }
            if (response.code == 416) {
                return false
            }
            if (resumeFrom > 0L && !appending) {
                // Server ignored Range and sent full body from byte 0
                onBytes(-resumeFrom)
            }
            response.body.byteStream().use { input ->
                FileOutputStream(outFile, appending).use { output ->
                    val buffer = ByteArray(IO_BUFFER_BYTES)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        onBytes(read.toLong())
                    }
                }
            }
            return resumeFrom > 0L && !appending
        }
    }

    private fun scanDownloadedIds(): Set<String> {
        return ModelCatalog.models.filter { spec ->
            val dir = File(modelsRoot, spec.id)
            dir.isDirectory && spec.files.requiredFileNames().all { File(dir, it).isFile }
        }.map { it.id }.toSet()
    }

    private fun setState(modelId: String, state: ModelDownloadState) {
        _downloadStates.update { current -> current + (modelId to state) }
    }

    companion object {
        private const val USER_AGENT = "unKeys/${BuildConfig.VERSION_NAME}"
        private const val IO_BUFFER_BYTES = 256 * 1024
        private const val PARALLEL_THRESHOLD_BYTES = 16L * 1024L * 1024L
        private const val PARALLEL_PARTS = 4
        private const val MAX_RETRIES = 4

        fun computeFileSha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        fun verifyFileSha256(file: File, expectedHex: String): Boolean {
            val expected = expectedHex.trim().lowercase()
            if (expected.length != 64 || !file.isFile) return false
            return computeFileSha256(file) == expected
        }
    }
}
