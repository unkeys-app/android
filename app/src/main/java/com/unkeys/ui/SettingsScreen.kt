package com.unkeys.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.unkeys.BuildConfig
import com.unkeys.R
import com.unkeys.data.AppUpdater
import com.unkeys.data.BackupImportResult
import com.unkeys.data.ModelCatalog
import com.unkeys.data.ReleaseInfo
import com.unkeys.data.RuleMode
import com.unkeys.data.SettingsBackupManager
import com.unkeys.data.SpeechLanguages
import com.unkeys.data.UnkeysSettings
import com.unkeys.data.UpdateCheckResult
import com.unkeys.stt.AudioInputHelper
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun SettingsTabContent(
    modifier: Modifier = Modifier,
    settings: UnkeysSettings,
    loadedModelId: String?,
    onAppLanguage: (String) -> Unit,
    onWhisperLanguage: (String) -> Unit,
    onSenseVoiceLanguage: (String) -> Unit,
    onCanaryLanguage: (String) -> Unit,
    onImportBackup: (UnkeysSettings) -> Unit,
    onIdleUnload: (Int) -> Unit,
    onHaptics: (Boolean) -> Unit,
    onAutoSpace: (Boolean) -> Unit,
    onSmartCase: (Boolean) -> Unit,
    onAutoSwitchBack: (Boolean) -> Unit,
    onHistoryEnabled: (Boolean) -> Unit,
    onClipboardHistoryEnabled: (Boolean) -> Unit,
    onHoldToTalk: (Boolean) -> Unit,
    onMuteSounds: (Boolean) -> Unit,
    onMicMonitoring: (Boolean) -> Unit,
    onPreferredMic: (String) -> Unit,
    onOpenLayoutEditor: () -> Unit,
    onTelemetry: (Boolean) -> Unit,
    onOpenWordRules: () -> Unit,
    onOpenRegexRules: () -> Unit,
    onUnloadNow: () -> Unit,
    onReplayOnboarding: () -> Unit,
) {
    var showAppLangDialog by remember { mutableStateOf(false) }
    var showWhisperLangDialog by remember { mutableStateOf(false) }
    var showSenseVoiceLangDialog by remember { mutableStateOf(false) }
    var showCanaryLangDialog by remember { mutableStateOf(false) }
    var showMicDialog by remember { mutableStateOf(false) }
    var showUnloadDialog by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showTermsDialog by remember { mutableStateOf(false) }
    var showLicensesDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val backupExportedMsg = stringResource(R.string.backup_exported)
    val backupImportedMsg = stringResource(R.string.backup_imported)
    val backupExportErrorMsg = stringResource(R.string.backup_export_error)

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val json = SettingsBackupManager.encode(settings)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("null output stream")
            Toast.makeText(context, backupExportedMsg, Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(context, backupExportErrorMsg, Toast.LENGTH_SHORT).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            }.orEmpty()
            when (val res = SettingsBackupManager.decode(raw, base = settings)) {
                is BackupImportResult.Success -> {
                    onImportBackup(res.settings)
                    Toast.makeText(context, backupImportedMsg, Toast.LENGTH_SHORT).show()
                }
                is BackupImportResult.Error -> {
                    Toast.makeText(
                        context,
                        context.getString(R.string.backup_import_error, res.message),
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        } catch (e: Exception) {
            Toast.makeText(
                context,
                context.getString(R.string.backup_import_error, e.message ?: "unknown"),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    val autoLabel = stringResource(R.string.lang_auto)
    val ruLabel = stringResource(R.string.lang_ru)
    val enLabel = stringResource(R.string.lang_en)
    val esLabel = stringResource(R.string.lang_es)
    val deLabel = stringResource(R.string.lang_de)
    val frLabel = stringResource(R.string.lang_fr)
    val zhLabel = stringResource(R.string.lang_zh)

    val appLangLabel = when (settings.appLanguage) {
        "en" -> enLabel
        "ru" -> ruLabel
        "es" -> esLabel
        "de" -> deLabel
        "fr" -> frLabel
        "zh" -> zhLabel
        else -> autoLabel
    }
    val whisperLangLabel = SpeechLanguages.labelFor(
        code = settings.whisperLanguage,
        list = SpeechLanguages.whisperLanguages,
        autoLabel = autoLabel,
    )
    val senseVoiceLangLabel = SpeechLanguages.labelFor(
        code = settings.senseVoiceLanguage,
        list = SpeechLanguages.senseVoiceLanguages,
        autoLabel = autoLabel,
    )
    val canaryLangLabel = SpeechLanguages.labelFor(
        code = SpeechLanguages.sanitizeForCanary(settings.canaryLanguage),
        list = SpeechLanguages.canaryLanguages,
        autoLabel = autoLabel,
    )
    val unloadLabel = if (settings.idleUnloadMinutes == 0) {
        stringResource(R.string.unload_never)
    } else {
        stringResource(R.string.unload_minutes, settings.idleUnloadMinutes)
    }

    val cardColor = if (isSystemInDarkTheme()) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(4.dp))
        SettingsGroup(cardColor) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.setting_check_updates),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilledTonalButton(
                    onClick = { showUpdateDialog = true },
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.update_check_action),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        SettingsGroup(cardColor) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenLayoutEditor)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_keyboard),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.setting_layout),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "${settings.imeLayout.cols}×${settings.imeLayout.rows} · ${stringResource(R.string.layout_editor_dp, settings.imeLayout.heightDp)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_down),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(-90f),
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.section_text))
        SettingsGroup(cardColor) {
            val wordsCount = settings.rules.count { it.mode == RuleMode.PLAIN && it.enabled }
            val regexCount = settings.rules.count { it.mode != RuleMode.PLAIN && it.enabled }
            ClickableRow(
                title = stringResource(R.string.setting_rules_words),
                value = if (wordsCount == 0) stringResource(R.string.setting_rules_empty) else wordsCount.toString(),
                onClick = onOpenWordRules,
            )
            RowDivider()
            ClickableRow(
                title = stringResource(R.string.setting_rules_regex),
                value = if (regexCount == 0) stringResource(R.string.setting_rules_empty) else regexCount.toString(),
                onClick = onOpenRegexRules,
            )
        }

        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.section_input))
        SettingsGroup(cardColor) {
            val micAutoLabel = stringResource(R.string.mic_auto)
            val micBuiltinLabel = stringResource(R.string.mic_builtin)
            val micWiredLabel = stringResource(R.string.mic_wired)
            val micBtLabel = stringResource(R.string.mic_bluetooth)
            val currentMicLabel = when (settings.preferredMic) {
                AudioInputHelper.MODE_BUILTIN -> micBuiltinLabel
                AudioInputHelper.MODE_WIRED -> micWiredLabel
                AudioInputHelper.MODE_BLUETOOTH -> micBtLabel
                else -> micAutoLabel
            }
            ClickableRow(
                title = stringResource(R.string.setting_microphone),
                value = currentMicLabel,
                onClick = { showMicDialog = true },
            )
            RowDivider()
            SwitchRow(
                title = stringResource(R.string.setting_hold_to_talk),
                checked = settings.holdToTalk,
                onCheckedChange = onHoldToTalk,
            )
            RowDivider()
            SwitchRow(
                title = stringResource(R.string.setting_mute_sounds),
                checked = settings.muteSystemSounds,
                onCheckedChange = onMuteSounds,
            )
            RowDivider()
            SwitchRow(
                title = stringResource(R.string.setting_mic_monitoring),
                checked = settings.micMonitoring,
                onCheckedChange = onMicMonitoring,
            )
            RowDivider()
            SwitchRow(
                title = stringResource(R.string.setting_auto_space),
                checked = settings.autoSpace,
                onCheckedChange = onAutoSpace,
            )
            RowDivider()
            SwitchRow(
                title = stringResource(R.string.setting_smart_case),
                checked = settings.smartCase,
                onCheckedChange = onSmartCase,
            )
            RowDivider()
            SwitchRow(
                title = stringResource(R.string.setting_auto_switch_back),
                checked = settings.autoSwitchBack,
                onCheckedChange = onAutoSwitchBack,
            )
            RowDivider()
            SwitchRow(
                title = stringResource(R.string.setting_haptics),
                checked = settings.hapticsEnabled,
                onCheckedChange = onHaptics,
            )
        }

        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.section_recognition))
        SettingsGroup(cardColor) {
            ClickableRow(
                title = stringResource(R.string.setting_whisper_language),
                value = whisperLangLabel,
                onClick = { showWhisperLangDialog = true },
            )
            RowDivider()
            ClickableRow(
                title = stringResource(R.string.setting_sensevoice_language),
                value = senseVoiceLangLabel,
                onClick = { showSenseVoiceLangDialog = true },
            )
            RowDivider()
            ClickableRow(
                title = stringResource(R.string.setting_canary_language),
                value = canaryLangLabel,
                onClick = { showCanaryLangDialog = true },
            )
            RowDivider()
            ClickableRow(
                title = stringResource(R.string.setting_idle_unload),
                value = unloadLabel,
                onClick = { showUnloadDialog = true },
            )
            if (loadedModelId != null) {
                RowDivider()
                val loadedDisplayName = ModelCatalog.findById(loadedModelId)?.displayName ?: loadedModelId
                ClickableRow(
                    title = stringResource(R.string.setting_unload_now),
                    value = loadedDisplayName,
                    onClick = onUnloadNow,
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.section_app))
        SettingsGroup(cardColor) {
            ClickableRow(
                title = stringResource(R.string.setting_app_language),
                value = appLangLabel,
                onClick = { showAppLangDialog = true },
            )
            RowDivider()
            ClickableRow(
                title = stringResource(R.string.setting_replay_onboarding),
                value = null,
                onClick = onReplayOnboarding,
            )
            RowDivider()
            SwitchRow(
                title = stringResource(R.string.setting_history_enabled),
                checked = settings.historyEnabled,
                onCheckedChange = onHistoryEnabled,
            )
            RowDivider()
            SwitchRow(
                title = stringResource(R.string.setting_clipboard_history_enabled),
                checked = settings.clipboardHistoryEnabled,
                onCheckedChange = onClipboardHistoryEnabled,
            )
            RowDivider()
            SwitchRow(
                title = stringResource(R.string.setting_telemetry),
                checked = settings.telemetryEnabled,
                onCheckedChange = onTelemetry,
            )
        }

        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.section_backup))
        SettingsGroup(cardColor) {
            ClickableRow(
                title = stringResource(R.string.setting_export_backup),
                value = null,
                onClick = { exportLauncher.launch("unkeys-backup.json") },
            )
            RowDivider()
            ClickableRow(
                title = stringResource(R.string.setting_import_backup),
                value = null,
                onClick = { importLauncher.launch(arrayOf("application/json", "text/*")) },
            )
        }

        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.section_about))
        SettingsGroup(cardColor) {
            SupportProjectRow(
                title = stringResource(R.string.setting_support),
                isDark = isSystemInDarkTheme(),
                onClick = { openUrl(context, "https://boosty.to/qumeqa") },
            )
            ClickableRow(
                title = stringResource(R.string.setting_privacy_policy),
                value = null,
                onClick = { showPrivacyDialog = true },
            )
            RowDivider()
            ClickableRow(
                title = stringResource(R.string.setting_terms_of_use),
                value = null,
                onClick = { showTermsDialog = true },
            )
            RowDivider()
            ClickableRow(
                title = stringResource(R.string.setting_licenses),
                value = null,
                onClick = { showLicensesDialog = true },
            )
            RowDivider()
            ClickableRow(
                title = stringResource(R.string.setting_source_code),
                value = "GitHub",
                onClick = { openUrl(context, AppUpdater.REPO_URL) },
            )
        }

        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val footerStyle = MaterialTheme.typography.bodySmall
            val footerColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            Text(
                text = "unKeys v${BuildConfig.VERSION_NAME} · ",
                style = footerStyle,
                color = footerColor,
            )
            Text(
                text = "qumeqa",
                style = footerStyle,
                color = footerColor,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { openUrl(context, "https://github.com/qumeqa") }
                    .padding(horizontal = 2.dp, vertical = 2.dp),
            )
        }

        Spacer(Modifier.height(104.dp))
    }

    if (showMicDialog) {
        val micAutoLabel = stringResource(R.string.mic_auto)
        val micBuiltinLabel = stringResource(R.string.mic_builtin)
        val micWiredLabel = stringResource(R.string.mic_wired)
        val micBtLabel = stringResource(R.string.mic_bluetooth)
        val btDev = AudioInputHelper.findDevice(context, AudioInputHelper.MODE_BLUETOOTH)
        val wiredDev = AudioInputHelper.findDevice(context, AudioInputHelper.MODE_WIRED)
        val builtinDev = AudioInputHelper.findDevice(context, AudioInputHelper.MODE_BUILTIN)
        val btText = if (btDev != null) {
            "$micBtLabel (${AudioInputHelper.describeDevice(btDev)})"
        } else {
            micBtLabel
        }
        val wiredText = if (wiredDev != null) {
            "$micWiredLabel (${AudioInputHelper.describeDevice(wiredDev)})"
        } else {
            micWiredLabel
        }
        val builtinText = if (builtinDev != null) {
            "$micBuiltinLabel (${AudioInputHelper.describeDevice(builtinDev)})"
        } else {
            micBuiltinLabel
        }
        OptionDialog(
            title = stringResource(R.string.setting_microphone),
            options = listOf(
                AudioInputHelper.MODE_AUTO to micAutoLabel,
                AudioInputHelper.MODE_BUILTIN to builtinText,
                AudioInputHelper.MODE_WIRED to wiredText,
                AudioInputHelper.MODE_BLUETOOTH to btText,
            ),
            selected = settings.preferredMic,
            onSelect = {
                onPreferredMic(it)
                showMicDialog = false
            },
            onDismiss = { showMicDialog = false },
        )
    }

    if (showAppLangDialog) {
        OptionDialog(
            title = stringResource(R.string.setting_app_language),
            options = listOf(
                "" to autoLabel,
                "en" to enLabel,
                "ru" to ruLabel,
                "es" to esLabel,
                "de" to deLabel,
                "fr" to frLabel,
                "zh" to zhLabel,
            ),
            selected = settings.appLanguage,
            onSelect = {
                onAppLanguage(it)
                showAppLangDialog = false
            },
            onDismiss = { showAppLangDialog = false },
        )
    }

    if (showWhisperLangDialog) {
        OptionDialog(
            title = stringResource(R.string.setting_whisper_language),
            options = buildList {
                add("" to autoLabel)
                SpeechLanguages.whisperLanguages.forEach { add(it.code to it.label) }
            },
            selected = settings.whisperLanguage,
            onSelect = {
                onWhisperLanguage(it)
                showWhisperLangDialog = false
            },
            onDismiss = { showWhisperLangDialog = false },
        )
    }

    if (showSenseVoiceLangDialog) {
        OptionDialog(
            title = stringResource(R.string.setting_sensevoice_language),
            options = buildList {
                add("" to autoLabel)
                SpeechLanguages.senseVoiceLanguages.forEach { add(it.code to it.label) }
            },
            selected = settings.senseVoiceLanguage,
            onSelect = {
                onSenseVoiceLanguage(it)
                showSenseVoiceLangDialog = false
            },
            onDismiss = { showSenseVoiceLangDialog = false },
        )
    }

    if (showCanaryLangDialog) {
        OptionDialog(
            title = stringResource(R.string.setting_canary_language),
            options = SpeechLanguages.canaryLanguages.map { it.code to it.label },
            selected = SpeechLanguages.sanitizeForCanary(settings.canaryLanguage),
            onSelect = {
                onCanaryLanguage(it)
                showCanaryLangDialog = false
            },
            onDismiss = { showCanaryLangDialog = false },
        )
    }

    if (showUnloadDialog) {
        OptionDialog(
            title = stringResource(R.string.setting_idle_unload),
            options = listOf(
                1 to stringResource(R.string.unload_minutes, 1),
                3 to stringResource(R.string.unload_minutes, 3),
                10 to stringResource(R.string.unload_minutes, 10),
                0 to stringResource(R.string.unload_never),
            ),
            selected = settings.idleUnloadMinutes,
            onSelect = {
                onIdleUnload(it)
                showUnloadDialog = false
            },
            onDismiss = { showUnloadDialog = false },
        )
    }

    if (showUpdateDialog) {
        UpdateDialog(onDismiss = { showUpdateDialog = false })
    }
    if (showPrivacyDialog) {
        PrivacyPolicyDialog(onDismiss = { showPrivacyDialog = false })
    }
    if (showTermsDialog) {
        TermsOfUseDialog(onDismiss = { showTermsDialog = false })
    }
    if (showLicensesDialog) {
        OpenSourceLicensesDialog(onDismiss = { showLicensesDialog = false })
    }
}

@Composable
fun UpdateDialog(
    initialRelease: ReleaseInfo? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var checkResult by remember {
        mutableStateOf<UpdateCheckResult?>(
            if (initialRelease != null) UpdateCheckResult.UpdateAvailable(initialRelease) else null,
        )
    }
    var isChecking by remember { mutableStateOf(initialRelease == null) }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var downloadedFile by remember { mutableStateOf<File?>(null) }
    var downloadError by remember { mutableStateOf<String?>(null) }
    var needsInstallPerm by remember { mutableStateOf(false) }

    fun runCheck() {
        isChecking = true
        checkResult = null
        downloadError = null
        needsInstallPerm = false
        downloadedFile = null
        scope.launch {
            checkResult = AppUpdater.checkForUpdate()
            isChecking = false
        }
    }

    fun startDownload(release: ReleaseInfo) {
        isDownloading = true
        downloadProgress = 0f
        downloadError = null
        needsInstallPerm = false
        scope.launch {
            try {
                val file = AppUpdater.downloadApk(context, release) { done, total ->
                    if (total > 0L) {
                        downloadProgress = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    }
                }
                downloadedFile = file
                isDownloading = false
                val launched = AppUpdater.installApk(context, file)
                needsInstallPerm = !launched
            } catch (e: Exception) {
                isDownloading = false
                downloadError = e.localizedMessage ?: "Download failed"
            }
        }
    }

    LaunchedEffect(Unit) {
        if (initialRelease == null) runCheck()
    }

    val available = (checkResult as? UpdateCheckResult.UpdateAvailable)?.release

    AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        title = { Text(stringResource(R.string.update_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    isChecking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(
                                text = stringResource(R.string.update_checking),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }

                    isDownloading -> {
                        Text(
                            text = stringResource(R.string.update_downloading, (downloadProgress * 100).toInt()),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        LinearProgressIndicator(
                            progress = { downloadProgress },
                            modifier = Modifier.fillMaxWidth(),
                            gapSize = 0.dp,
                            drawStopIndicator = {},
                        )
                    }

                    downloadError != null -> {
                        Text(
                            text = stringResource(R.string.update_error, downloadError.orEmpty()),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    needsInstallPerm -> {
                        Text(
                            text = stringResource(R.string.update_permission_needed),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    available != null -> {
                        val sizeMb = if (available.apkSizeBytes > 0L) {
                            available.apkSizeBytes / (1024f * 1024f)
                        } else {
                            0f
                        }
                        Text(
                            text = stringResource(
                                R.string.update_available_message,
                                available.versionName,
                                BuildConfig.VERSION_NAME,
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        if (sizeMb > 0f) {
                            Text(
                                text = stringResource(R.string.size_mb, sizeMb.toInt()),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (available.releaseNotes.isNotBlank()) {
                            val formattedNotes = remember(available.releaseNotes) {
                                formatReleaseNotesMarkdown(available.releaseNotes)
                            }
                            Text(
                                text = formattedNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.verticalScroll(rememberScrollState()),
                            )
                        }
                    }

                    checkResult is UpdateCheckResult.UpToDate -> {
                        Text(
                            text = stringResource(R.string.update_up_to_date, BuildConfig.VERSION_NAME),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    checkResult is UpdateCheckResult.RepoPrivateOrUnavailable -> {
                        Text(
                            text = stringResource(R.string.update_repo_private),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    checkResult is UpdateCheckResult.Error -> {
                        Text(
                            text = stringResource(
                                R.string.update_error,
                                (checkResult as UpdateCheckResult.Error).message,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            when {
                isDownloading -> Unit
                needsInstallPerm && downloadedFile != null -> {
                    TextButton(
                        onClick = {
                            val file = downloadedFile ?: return@TextButton
                            needsInstallPerm = !AppUpdater.installApk(context, file)
                        },
                    ) {
                        Text(stringResource(R.string.update_install_action))
                    }
                }
                available != null -> {
                    TextButton(onClick = { startDownload(available) }) {
                        Text(stringResource(R.string.update_download_action))
                    }
                }
                checkResult is UpdateCheckResult.RepoPrivateOrUnavailable -> {
                    TextButton(
                        onClick = { openUrl(context, AppUpdater.RELEASES_URL) },
                    ) {
                        Text(stringResource(R.string.update_open_releases))
                    }
                }
                checkResult is UpdateCheckResult.Error -> {
                    TextButton(onClick = { runCheck() }) {
                        Text(stringResource(R.string.action_retry))
                    }
                }
                else -> {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_close))
                    }
                }
            }
        },
        dismissButton = {
            if (!isDownloading && (available != null || checkResult is UpdateCheckResult.RepoPrivateOrUnavailable || checkResult is UpdateCheckResult.Error || needsInstallPerm)) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_close))
                }
            }
        },
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun SettingsGroup(
    containerColor: androidx.compose.ui.graphics.Color,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
    ) {
        Column { content() }
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp) {
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

private val BoostyAccent = Color(0xFFF15F2C)

private fun openUrl(context: android.content.Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

@Composable
private fun SupportProjectRow(
    title: String,
    isDark: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(BoostyAccent.copy(alpha = if (isDark) 0.14f else 0.08f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(BoostyAccent.copy(alpha = if (isDark) 0.22f else 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_ui_heart_filled),
                contentDescription = null,
                tint = BoostyAccent,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

@Composable
private fun ClickableRow(
    title: String,
    value: String?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        if (value != null) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun formatReleaseNotesMarkdown(raw: String): AnnotatedString {
    val linkRegex = Regex("\\[([^]]+)]\\([^)]+\\)")
    val inlineRegex = Regex("(\\*\\*([^*]+)\\*\\*|`([^`]+)`)")
    return buildAnnotatedString {
        val lines = raw.replace("\r\n", "\n").lines()
        lines.forEachIndexed { idx, original ->
            val trimmed = original.trim()
            val isHeading = trimmed.startsWith("#")
            val content = when {
                isHeading -> trimmed.trimStart('#').trim()
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> "• " + trimmed.substring(2).trim()
                else -> trimmed
            }.replace(linkRegex, "$1")

            if (content.isNotEmpty()) {
                val headingStart = length
                var cursor = 0
                for (m in inlineRegex.findAll(content)) {
                    if (m.range.first > cursor) {
                        append(content.substring(cursor, m.range.first))
                    }
                    val boldText = m.groups[2]?.value
                    val codeText = m.groups[3]?.value
                    if (boldText != null) {
                        val s = length
                        append(boldText)
                        addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), s, length)
                    } else if (codeText != null) {
                        val s = length
                        append(codeText)
                        addStyle(SpanStyle(fontFamily = FontFamily.Monospace), s, length)
                    }
                    cursor = m.range.last + 1
                }
                if (cursor < content.length) {
                    append(content.substring(cursor))
                }
                if (isHeading) {
                    addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), headingStart, length)
                }
            }
            if (idx < lines.lastIndex) {
                append('\n')
            }
        }
    }
}

@Composable
private fun <T> OptionDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { (value, label) ->
                    val isSelected = value == selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(value) }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { onSelect(value) },
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}
