package com.unkeys.data

import android.content.Context
import androidx.annotation.StringRes
import com.unkeys.BuildConfig
import com.unkeys.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class ModelFamily {
    NEMO_TRANSDUCER,
    NEMO_CTC,
    MOONSHINE,
    WHISPER,
    SENSE_VOICE,
    CANARY,
    OMNILINGUAL_CTC,
}

enum class ModelSpeed(@param:StringRes val labelRes: Int) {
    FAST(R.string.speed_fast),
    BALANCED(R.string.speed_balanced),
    SLOW(R.string.speed_slow),
}

enum class ModelAccuracy(@param:StringRes val labelRes: Int) {
    BASIC(R.string.accuracy_basic),
    GOOD(R.string.accuracy_good),
    HIGH(R.string.accuracy_high),
}

data class ModelSpec(
    val id: String,
    val displayName: String,
    val shortName: String,
    val languagesLabel: String,
    val filterLanguages: Set<String>,
    val speed: ModelSpeed,
    val accuracy: ModelAccuracy,
    val author: String,
    val architecture: String,
    val descriptions: Map<String, String>,
    val allLanguagesMap: Map<String, String>,
    val languagesShortMap: Map<String, String>? = null,
    val hasPunctuation: Boolean,
    val ramEstimateMb: Int,
    val family: ModelFamily,
    val hfRepo: String,
    val downloadSizeMb: Int,
    val featureDim: Int,
    val supportsLanguageSelection: Boolean = false,
    val recommended: Boolean = false,
    val files: ModelFiles,
    val sha256: Map<String, String> = emptyMap(),
) {
    fun fileUrl(fileName: String): String =
        "https://huggingface.co/$hfRepo/resolve/main/$fileName"

    fun localizedDescription(appLanguage: String): String =
        resolveLocalized(descriptions, appLanguage)

    fun localizedAllLanguages(appLanguage: String): String =
        resolveLocalized(allLanguagesMap, appLanguage)

    fun localizedLanguagesShort(appLanguage: String): String? =
        languagesShortMap?.let { resolveLocalized(it, appLanguage).ifEmpty { null } }

    private fun resolveLocalized(map: Map<String, String>, appLanguage: String): String {
        if (map.isEmpty()) return ""
        val lang = appLanguage.trim().lowercase()
            .ifEmpty { Locale.getDefault().language.lowercase() }
            .substringBefore('-')
            .substringBefore('_')
        return map[lang]
            ?: map["en"]
            ?: map.values.firstOrNull().orEmpty()
    }
}

data class ModelFiles(
    val tokens: String,
    val model: String? = null,
    val encoder: String? = null,
    val decoder: String? = null,
    val joiner: String? = null,
    val preprocessor: String? = null,
    val uncachedDecoder: String? = null,
    val cachedDecoder: String? = null,
) {
    fun requiredFileNames(): List<String> = buildList {
        add(tokens)
        model?.let(::add)
        encoder?.let(::add)
        decoder?.let(::add)
        joiner?.let(::add)
        preprocessor?.let(::add)
        uncachedDecoder?.let(::add)
        cachedDecoder?.let(::add)
    }
}

/**
 * Remote-updatable model catalog backed by a JSON file hosted on GitHub Pages,
 * with a local disk cache and the bundled `assets/models.json` as an offline fallback.
 *
 * Unknown model families or entries requiring a higher `minVersionCode` are safely skipped
 * so older app versions never break when new models are published remotely.
 */
object ModelCatalog {
    const val REMOTE_CATALOG_URL = "https://unkeys-app.github.io/website/models.json"
    private const val BUNDLED_ASSET_NAME = "models.json"
    private const val CACHE_FILE_NAME = "models_catalog.json"
    private const val DEFAULT_CHIPS = "EN,RU,DE,FR,ES,IT,UK,ZH,JA,KO,YUE"

    private val defaultChipList = DEFAULT_CHIPS.split(",")
    private val _modelsFlow = MutableStateFlow<List<ModelSpec>>(emptyList())
    private val _filterChipsFlow = MutableStateFlow(defaultChipList)

    val modelsFlow: StateFlow<List<ModelSpec>> = _modelsFlow.asStateFlow()
    val filterChipsFlow: StateFlow<List<String>> = _filterChipsFlow.asStateFlow()

    val models: List<ModelSpec>
        get() = _modelsFlow.value

    val filterChips: List<String>
        get() = _filterChipsFlow.value

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    @Volatile
    private var initialized = false

    fun initialize(context: Context) {
        if (initialized && _modelsFlow.value.isNotEmpty()) return
        synchronized(this) {
            if (initialized && _modelsFlow.value.isNotEmpty()) return
            val cachedFile = File(context.filesDir, CACHE_FILE_NAME)
            val cachedParsed = if (cachedFile.isFile) {
                runCatching { parseCatalog(cachedFile.readText(Charsets.UTF_8)) }.getOrNull()
            } else {
                null
            }
            val bundledParsed = runCatching {
                context.assets.open(BUNDLED_ASSET_NAME).bufferedReader(Charsets.UTF_8).use {
                    parseCatalog(it.readText())
                }
            }.getOrNull()

            // Prefer the cached remote catalog only if its version is at least as new as the bundled one
            val chosen = when {
                cachedParsed != null && bundledParsed != null ->
                    if (cachedParsed.version >= bundledParsed.version) cachedParsed else bundledParsed
                cachedParsed != null -> cachedParsed
                bundledParsed != null -> bundledParsed
                else -> null
            }
            if (chosen != null && chosen.models.isNotEmpty()) {
                _modelsFlow.value = chosen.models
                _filterChipsFlow.value = chosen.filterChips.ifEmpty { defaultChipList }
            }
            initialized = true
        }
    }

    /**
     * Fetches the latest remote `models.json`. Returns `true` if the catalog changed.
     * Silently keeps the cached/bundled catalog on network errors or invalid payloads.
     */
    suspend fun refreshFromRemote(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (!initialized) initialize(context)
        try {
            val request = Request.Builder()
                .url(REMOTE_CATALOG_URL)
                .header("User-Agent", "unKeys/${BuildConfig.VERSION_NAME}")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext false
                val body = response.body.string()
                if (body.isBlank() || body.length > 2_000_000) return@withContext false
                val parsed = parseCatalog(body)
                if (parsed.models.isEmpty()) return@withContext false

                val cacheFile = File(context.filesDir, CACHE_FILE_NAME)
                val tmpFile = File(context.filesDir, "$CACHE_FILE_NAME.tmp")
                tmpFile.writeText(body, Charsets.UTF_8)
                if (!tmpFile.renameTo(cacheFile)) {
                    cacheFile.writeText(body, Charsets.UTF_8)
                    tmpFile.delete()
                }

                val changed = parsed.models != _modelsFlow.value ||
                    (parsed.filterChips.isNotEmpty() && parsed.filterChips != _filterChipsFlow.value)
                _modelsFlow.value = parsed.models
                if (parsed.filterChips.isNotEmpty()) {
                    _filterChipsFlow.value = parsed.filterChips
                }
                changed
            }
        } catch (_: Exception) {
            false
        }
    }

    fun findById(id: String): ModelSpec? = _modelsFlow.value.firstOrNull { it.id == id }

    private data class ParsedCatalog(
        val version: Int,
        val filterChips: List<String>,
        val models: List<ModelSpec>,
    )

    private fun parseCatalog(json: String): ParsedCatalog {
        val root = JSONObject(json)
        val version = root.optInt("version", 1)
        val chipsArr = root.optJSONArray("filterChips")
        val chips = buildList {
            if (chipsArr != null) {
                for (i in 0 until chipsArr.length()) {
                    val v = chipsArr.optString(i).trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }
        val modelsArr = root.optJSONArray("models") ?: JSONArray()
        val parsed = mutableListOf<ModelSpec>()
        val seenIds = HashSet<String>()
        for (i in 0 until modelsArr.length()) {
            val obj = modelsArr.optJSONObject(i) ?: continue
            val spec = parseModel(obj) ?: continue
            if (seenIds.add(spec.id)) {
                parsed.add(spec)
            }
        }
        return ParsedCatalog(version = version, filterChips = chips, models = parsed)
    }

    private fun parseModel(obj: JSONObject): ModelSpec? {
        val minVersion = obj.optInt("minVersionCode", 1)
        if (minVersion > BuildConfig.VERSION_CODE) return null

        val familyName = obj.optString("family").trim().uppercase()
        val family = ModelFamily.entries.firstOrNull { it.name == familyName } ?: return null

        val id = obj.optString("id").trim()
        val hfRepo = obj.optString("hfRepo").trim()
        if (id.isEmpty() || hfRepo.isEmpty()) return null

        val filesObj = obj.optJSONObject("files") ?: return null
        val tokens = filesObj.optString("tokens").trim()
        if (tokens.isEmpty()) return null
        val files = ModelFiles(
            tokens = tokens,
            model = filesObj.optNullableString("model"),
            encoder = filesObj.optNullableString("encoder"),
            decoder = filesObj.optNullableString("decoder"),
            joiner = filesObj.optNullableString("joiner"),
            preprocessor = filesObj.optNullableString("preprocessor"),
            uncachedDecoder = filesObj.optNullableString("uncachedDecoder"),
            cachedDecoder = filesObj.optNullableString("cachedDecoder"),
        )

        val speed = ModelSpeed.entries.firstOrNull {
            it.name == obj.optString("speed").trim().uppercase()
        } ?: ModelSpeed.BALANCED
        val accuracy = ModelAccuracy.entries.firstOrNull {
            it.name == obj.optString("accuracy").trim().uppercase()
        } ?: ModelAccuracy.GOOD

        val filterLangs = buildSet {
            val arr = obj.optJSONArray("filterLanguages")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val code = arr.optString(i).trim().lowercase()
                    if (code.isNotEmpty()) add(code)
                }
            }
        }

        val displayName = obj.optString("displayName").trim().ifEmpty { id }
        val shortName = obj.optString("shortName").trim().ifEmpty { displayName }

        return ModelSpec(
            id = id,
            displayName = displayName,
            shortName = shortName,
            languagesLabel = obj.optString("languagesLabel").trim(),
            filterLanguages = filterLangs,
            speed = speed,
            accuracy = accuracy,
            author = obj.optString("author").trim(),
            architecture = obj.optString("architecture").trim(),
            descriptions = obj.optLocalizedMap("description"),
            allLanguagesMap = obj.optLocalizedMap("allLanguages"),
            languagesShortMap = obj.optObjectOrNull("languagesShort")?.toLocalizedMap(),
            hasPunctuation = obj.optBoolean("hasPunctuation", true),
            ramEstimateMb = obj.optInt("ramEstimateMb", 400).coerceAtLeast(50),
            family = family,
            hfRepo = hfRepo,
            downloadSizeMb = obj.optInt("downloadSizeMb", 100).coerceAtLeast(1),
            featureDim = obj.optInt("featureDim", 80).coerceIn(16, 256),
            supportsLanguageSelection = obj.optBoolean("supportsLanguageSelection", false),
            recommended = obj.optBoolean("recommended", false),
            files = files,
            sha256 = obj.optObjectOrNull("sha256")?.toSha256Map().orEmpty(),
        )
    }

    private fun JSONObject.toSha256Map(): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        val keys = keys()
        while (keys.hasNext()) {
            val k = keys.next().trim()
            val v = optString(k).trim().lowercase()
            if (k.isNotEmpty() && v.length == 64) {
                map[k] = v
            }
        }
        return map
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).trim().ifEmpty { null }
    }

    private fun JSONObject.optObjectOrNull(key: String): JSONObject? =
        if (has(key) && !isNull(key)) optJSONObject(key) else null

    private fun JSONObject.optLocalizedMap(key: String): Map<String, String> {
        val nested = optObjectOrNull(key)
        if (nested != null) return nested.toLocalizedMap()
        val raw = optNullableString(key) ?: return emptyMap()
        return mapOf("en" to raw)
    }

    private fun JSONObject.toLocalizedMap(): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        val keys = keys()
        while (keys.hasNext()) {
            val k = keys.next().trim().lowercase()
            val v = optString(k).trim()
            if (k.isNotEmpty() && v.isNotEmpty()) {
                map[k] = v
            }
        }
        return map
    }
}
