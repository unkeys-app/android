package com.unkeys.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.unkeys.R
import com.unkeys.UnkeysApp
import com.unkeys.data.LocaleHelper
import com.unkeys.data.ModelCatalog
import com.unkeys.data.ModelDownloadState
import com.unkeys.data.ModelSpec
import com.unkeys.data.UnkeysSettings
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val pendingOpenModelId = mutableStateOf<String?>(null)
    private val pendingOpenLayoutEditor = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingOpenModelId.value = intent?.getStringExtra(EXTRA_OPEN_MODEL_ID)
        pendingOpenLayoutEditor.value = intent?.getBooleanExtra(EXTRA_OPEN_LAYOUT_EDITOR, false) == true
        val app = application as UnkeysApp

        setContent {
            UnkeysTheme {
                UnkeysRoot(
                    activity = this,
                    app = app,
                    openModelId = pendingOpenModelId.value,
                    onConsumeOpenModelId = { pendingOpenModelId.value = null },
                    openLayoutEditor = pendingOpenLayoutEditor.value,
                    onConsumeOpenLayoutEditor = { pendingOpenLayoutEditor.value = false },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val modelId = intent.getStringExtra(EXTRA_OPEN_MODEL_ID)
        if (!modelId.isNullOrBlank()) {
            pendingOpenModelId.value = modelId
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_LAYOUT_EDITOR, false)) {
            pendingOpenLayoutEditor.value = true
        }
    }

    companion object {
        const val EXTRA_OPEN_MODEL_ID = "com.unkeys.EXTRA_OPEN_MODEL_ID"
        const val EXTRA_OPEN_LAYOUT_EDITOR = "com.unkeys.EXTRA_OPEN_LAYOUT_EDITOR"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnkeysRoot(
    activity: ComponentActivity,
    app: UnkeysApp,
    openModelId: String? = null,
    onConsumeOpenModelId: () -> Unit = {},
    openLayoutEditor: Boolean = false,
    onConsumeOpenLayoutEditor: () -> Unit = {},
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val settingsState by app.settingsStore.settingsFlow.collectAsState(initial = null)
    val settings = settingsState ?: return

    val localizedContext = remember(settings.appLanguage, activity) {
        LocaleHelper.wrapContext(activity, settings.appLanguage)
    }

    LaunchedEffect(Unit) {
        app.analytics.trackAppOpened()
    }

    val downloadedIds by app.modelManager.downloadedIds.collectAsState()
    val downloadStates by app.modelManager.downloadStates.collectAsState()
    val historyEntries by app.historyStore.entries.collectAsState()

    var hasMicPermission by remember { mutableStateOf(checkMicPermission(activity)) }
    var isImeEnabled by remember { mutableStateOf(checkImeEnabled(activity)) }
    var hasNotifPermission by remember { mutableStateOf(checkNotifPermission(activity)) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0 Models, 1 History, 2 Settings
    var activeRulesSection by remember { mutableStateOf<RulesSectionKind?>(null) }
    var showLayoutEditor by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<com.unkeys.data.ReleaseInfo?>(null) }
    var showBannerUpdateDialog by remember { mutableStateOf(false) }
    var freeSpaceMb by remember { mutableStateOf(app.modelManager.availableSpaceMb()) }

    LaunchedEffect(openModelId) {
        if (!openModelId.isNullOrBlank()) {
            selectedTab = 0
            activeRulesSection = null
            showLayoutEditor = false
        }
    }

    LaunchedEffect(openLayoutEditor) {
        if (openLayoutEditor) {
            selectedTab = 2
            activeRulesSection = null
            showLayoutEditor = true
            onConsumeOpenLayoutEditor()
        }
    }

    LaunchedEffect(settings.lastUpdateCheckMs, settings.dismissedUpdateVersion) {
        if (com.unkeys.BuildConfig.DEBUG) return@LaunchedEffect
        val now = System.currentTimeMillis()
        val twelveHoursMs = 12L * 60L * 60L * 1000L
        if (now - settings.lastUpdateCheckMs >= twelveHoursMs) {
            app.settingsStore.setLastUpdateCheckMs(now)
            val result = com.unkeys.data.AppUpdater.checkForUpdate()
            if (result is com.unkeys.data.UpdateCheckResult.UpdateAvailable &&
                result.release.versionName != settings.dismissedUpdateVersion
            ) {
                availableUpdate = result.release
            }
        }
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasMicPermission = granted
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotifPermission = granted || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU
    }

    fun ensureNotificationPermissionForDownload() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                activity,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasMicPermission = checkMicPermission(activity)
                isImeEnabled = checkImeEnabled(activity)
                hasNotifPermission = checkNotifPermission(activity)
                app.modelManager.refreshDownloaded()
                freeSpaceMb = app.modelManager.availableSpaceMb()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalConfiguration provides localizedContext.resources.configuration,
    ) {
        val bgColor = MaterialTheme.colorScheme.surfaceContainerLow
        val rootRoute = when {
            !settings.onboardingCompleted -> 0
            showLayoutEditor -> 3
            activeRulesSection != null -> 2
            else -> 1
        }

        AnimatedContent(
            targetState = rootRoute,
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor),
            transitionSpec = {
                val fadeInSpec = tween<Float>(240, easing = FastOutSlowInEasing)
                val fadeOutSpec = tween<Float>(180, easing = FastOutSlowInEasing)
                val slideSpec = tween<androidx.compose.ui.unit.IntOffset>(280, easing = FastOutSlowInEasing)
                when {
                    initialState == 0 && targetState == 1 ->
                        (fadeIn(fadeInSpec) + slideInHorizontally(slideSpec) { it / 6 }) togetherWith
                            (fadeOut(fadeOutSpec) + slideOutHorizontally(slideSpec) { -it / 6 })
                    initialState == 1 && (targetState == 2 || targetState == 3) ->
                        (fadeIn(fadeInSpec) + slideInHorizontally(slideSpec) { it / 4 }) togetherWith
                            (fadeOut(fadeOutSpec) + slideOutHorizontally(slideSpec) { -it / 6 })
                    (initialState == 2 || initialState == 3) && targetState == 1 ->
                        (fadeIn(fadeInSpec) + slideInHorizontally(slideSpec) { -it / 6 }) togetherWith
                            (fadeOut(fadeOutSpec) + slideOutHorizontally(slideSpec) { it / 4 })
                    else -> fadeIn(fadeInSpec) togetherWith fadeOut(fadeOutSpec)
                }
            },
            label = "root_route",
        ) { route ->
            when (route) {
                0 -> OnboardingScreen(
                    appLanguage = settings.appLanguage,
                    hasMicPermission = hasMicPermission,
                    isImeEnabled = isImeEnabled,
                    hasNotifPermission = hasNotifPermission,
                    downloadedIds = downloadedIds,
                    downloadStates = downloadStates,
                    onRequestMic = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    onOpenImeSettings = {
                        activity.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                    },
                    onRequestNotifications = {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            hasNotifPermission = true
                        }
                    },
                    onDownloadModel = { spec, onComplete ->
                        app.modelManager.startDownload(spec) {
                            freeSpaceMb = app.modelManager.availableSpaceMb()
                            app.analytics.trackModelDownloaded(spec.id, success = true)
                            onComplete()
                        }
                    },
                    onCancelDownload = { app.modelManager.cancelDownload(it) },
                    onSelectModel = { modelId ->
                        scope.launch { app.settingsStore.setActiveModelId(modelId) }
                    },
                    onFinish = {
                        app.analytics.trackOnboardingCompleted(settings.activeModelId)
                        scope.launch { app.settingsStore.setOnboardingCompleted(true) }
                    },
                )

                2 -> TextRulesScreen(
                    kind = activeRulesSection ?: RulesSectionKind.WORDS,
                    rules = settings.rules,
                    onRulesChange = { updated ->
                        scope.launch { app.settingsStore.setRules(updated) }
                    },
                    onBack = { activeRulesSection = null },
                )

                3 -> LayoutEditorScreen(
                    layout = settings.imeLayout,
                    onLayoutChange = { updated ->
                        scope.launch { app.settingsStore.setImeLayout(updated) }
                    },
                    onBack = { showLayoutEditor = false },
                )

                else -> {
                    Scaffold(
                        containerColor = bgColor,
                        topBar = {
                            CenterAlignedTopAppBar(
                                navigationIcon = {
                                    val supportColor = Color(0xFFF15F2C)
                                    Box(
                                        modifier = Modifier
                                            .padding(start = 8.dp)
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(supportColor.copy(alpha = 0.14f))
                                            .clickable {
                                                runCatching {
                                                    val intent = Intent(
                                                        Intent.ACTION_VIEW,
                                                        android.net.Uri.parse("https://boosty.to/qumeqa"),
                                                    )
                                                    activity.startActivity(intent)
                                                }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_ui_heart_filled),
                                            contentDescription = stringResource(R.string.setting_support),
                                            tint = supportColor,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                },
                                title = {
                                    AnimatedContent(
                                        targetState = selectedTab,
                                        transitionSpec = {
                                            fadeIn(tween(200)) togetherWith fadeOut(tween(150))
                                        },
                                        label = "top_bar_title",
                                    ) { tab ->
                                        Text(
                                            text = when (tab) {
                                                0 -> stringResource(R.string.app_name)
                                                1 -> stringResource(R.string.tab_history)
                                                else -> stringResource(R.string.tab_settings)
                                            },
                                            style = MaterialTheme.typography.titleLarge,
                                        )
                                    }
                                },
                                actions = {
                                    AnimatedContent(
                                        targetState = selectedTab == 1 && historyEntries.isNotEmpty(),
                                        transitionSpec = {
                                            fadeIn(tween(200)) togetherWith fadeOut(tween(150))
                                        },
                                        label = "top_bar_actions",
                                    ) { showTrash ->
                                        if (showTrash) {
                                            IconButton(onClick = { showClearHistoryDialog = true }) {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_ui_delete),
                                                    contentDescription = stringResource(R.string.cd_clear_history),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        } else {
                                            Spacer(Modifier.size(48.dp))
                                        }
                                    }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = bgColor,
                                ),
                            )
                        },
                    ) { innerPadding ->
                        Box(modifier = Modifier.fillMaxSize()) {
                            val contentModifier = Modifier
                                .padding(top = innerPadding.calculateTopPadding())

                            AnimatedContent(
                                targetState = selectedTab,
                                modifier = Modifier.fillMaxSize(),
                                transitionSpec = {
                                    val forward = targetState > initialState
                                    val fadeSpec = tween<Float>(220, easing = FastOutSlowInEasing)
                                    val slideSpec = tween<androidx.compose.ui.unit.IntOffset>(260, easing = FastOutSlowInEasing)
                                    (fadeIn(fadeSpec) + slideInHorizontally(slideSpec) { if (forward) it / 8 else -it / 8 }) togetherWith
                                        (fadeOut(fadeSpec) + slideOutHorizontally(slideSpec) { if (forward) -it / 8 else it / 8 })
                                },
                                label = "main_tab",
                            ) { tab ->
                                when (tab) {
                                    0 -> ModelsTabContent(
                                        modifier = contentModifier,
                                        settings = settings,
                                        downloadedIds = downloadedIds,
                                        downloadStates = downloadStates,
                                        freeSpaceMb = freeSpaceMb,
                                        hasMicPermission = hasMicPermission,
                                        isImeEnabled = isImeEnabled,
                                        availableUpdate = availableUpdate,
                                        openModelId = openModelId,
                                        onConsumeOpenModelId = onConsumeOpenModelId,
                                        onOpenUpdate = { showBannerUpdateDialog = true },
                                        onDismissUpdate = {
                                            val v = availableUpdate?.versionName.orEmpty()
                                            availableUpdate = null
                                            if (v.isNotEmpty()) {
                                                scope.launch { app.settingsStore.setDismissedUpdateVersion(v) }
                                            }
                                        },
                                        onRequestMic = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                        onOpenImeSettings = {
                                            activity.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                                        },
                                        onShowImePicker = {
                                            val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                                            imm.showInputMethodPicker()
                                        },
                                        onDownload = { spec ->
                                            ensureNotificationPermissionForDownload()
                                            app.modelManager.startDownload(spec) {
                                                freeSpaceMb = app.modelManager.availableSpaceMb()
                                                app.analytics.trackModelDownloaded(spec.id, success = true)
                                                if (settings.activeModelId.isEmpty()) {
                                                    scope.launch { app.settingsStore.setActiveModelId(spec.id) }
                                                }
                                            }
                                        },
                                        onCancel = { app.modelManager.cancelDownload(it) },
                                        onSelect = { modelId ->
                                            scope.launch { app.settingsStore.setActiveModelId(modelId) }
                                        },
                                        onDelete = { spec ->
                                            scope.launch {
                                                if (app.sttEngine.loadedModelId == spec.id) {
                                                    app.sttEngine.unload()
                                                }
                                                app.modelManager.deleteModel(spec)
                                                freeSpaceMb = app.modelManager.availableSpaceMb()
                                                if (settings.activeModelId == spec.id) {
                                                    val fallback = ModelCatalog.models
                                                        .firstOrNull { it.id != spec.id && it.id in app.modelManager.downloadedIds.value }
                                                    app.settingsStore.setActiveModelId(fallback?.id.orEmpty())
                                                }
                                            }
                                        },
                                    )

                                    1 -> HistoryTabContent(
                                        entries = historyEntries,
                                        historyEnabled = settings.historyEnabled,
                                        onTogglePin = { id -> scope.launch { app.historyStore.togglePin(id) } },
                                        onDelete = { id -> scope.launch { app.historyStore.delete(id) } },
                                        modifier = contentModifier,
                                    )

                                    else -> SettingsTabContent(
                                        modifier = contentModifier,
                                        settings = settings,
                                        loadedModelId = app.sttEngine.loadedModelId,
                                        onAppLanguage = { lang ->
                                            scope.launch {
                                                app.settingsStore.setAppLanguage(lang)
                                                LocaleHelper.applySystemAppLocale(activity, lang)
                                            }
                                        },
                                        onWhisperLanguage = { lang -> scope.launch { app.settingsStore.setWhisperLanguage(lang) } },
                                        onSenseVoiceLanguage = { lang -> scope.launch { app.settingsStore.setSenseVoiceLanguage(lang) } },
                                        onCanaryLanguage = { lang -> scope.launch { app.settingsStore.setCanaryLanguage(lang) } },
                                        onImportBackup = { imported ->
                                            scope.launch {
                                                app.settingsStore.applyBackup(imported)
                                                LocaleHelper.applySystemAppLocale(activity, imported.appLanguage)
                                            }
                                        },
                                        onIdleUnload = { m -> scope.launch { app.settingsStore.setIdleUnloadMinutes(m) } },
                                        onHaptics = { e -> scope.launch { app.settingsStore.setHapticsEnabled(e) } },
                                        onAutoSpace = { e -> scope.launch { app.settingsStore.setAutoSpace(e) } },
                                        onSmartCase = { e -> scope.launch { app.settingsStore.setSmartCase(e) } },
                                        onAutoSwitchBack = { e -> scope.launch { app.settingsStore.setAutoSwitchBack(e) } },
                                        onHistoryEnabled = { e -> scope.launch { app.settingsStore.setHistoryEnabled(e) } },
                                        onClipboardHistoryEnabled = { e ->
                                            scope.launch { app.settingsStore.setClipboardHistoryEnabled(e) }
                                        },
                                        onHoldToTalk = { e -> scope.launch { app.settingsStore.setHoldToTalk(e) } },
                                        onMuteSounds = { e -> scope.launch { app.settingsStore.setMuteSystemSounds(e) } },
                                        onMicMonitoring = { e -> scope.launch { app.settingsStore.setMicMonitoring(e) } },
                                        onPreferredMic = { m -> scope.launch { app.settingsStore.setPreferredMic(m) } },
                                        onOpenLayoutEditor = { showLayoutEditor = true },
                                        onTelemetry = { e -> scope.launch { app.settingsStore.setTelemetryEnabled(e) } },
                                        onOpenWordRules = { activeRulesSection = RulesSectionKind.WORDS },
                                        onOpenRegexRules = { activeRulesSection = RulesSectionKind.REGEX },
                                        onUnloadNow = { scope.launch { app.sttEngine.unload() } },
                                        onReplayOnboarding = {
                                            selectedTab = 0
                                            scope.launch { app.settingsStore.setOnboardingCompleted(false) }
                                        },
                                    )
                                }
                            }

                            // Soft bottom fade so scrolled content dissolves cleanly behind the floating bar
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(116.dp)
                                    .background(
                                        Brush.verticalGradient(
                                            0.0f to Color.Transparent,
                                            0.52f to bgColor.copy(alpha = 0.80f),
                                            1.0f to bgColor,
                                        ),
                                    ),
                            )

                            FloatingBottomBar(
                                selectedTab = selectedTab,
                                onSelectTab = { selectedTab = it },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(bottom = 14.dp),
                            )
                        }
                    }
                }
            }
        }
        if (showBannerUpdateDialog && availableUpdate != null) {
            UpdateDialog(
                initialRelease = availableUpdate,
                onDismiss = { showBannerUpdateDialog = false },
            )
        }
        if (showClearHistoryDialog) {
            AlertDialog(
                onDismissRequest = { showClearHistoryDialog = false },
                title = { Text(stringResource(R.string.history_clear_title)) },
                text = { Text(stringResource(R.string.history_clear_message)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            scope.launch { app.historyStore.clear() }
                            showClearHistoryDialog = false
                        },
                    ) {
                        Text(
                            text = stringResource(R.string.history_clear_action),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showClearHistoryDialog = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
            )
        }
    }
}

@Composable
private fun FloatingBottomBar(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = isSystemInDarkTheme()
    val containerColor = if (isDark) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }

    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = containerColor,
        shadowElevation = if (isDark) 10.dp else 8.dp,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FloatingNavItem(
                selected = selectedTab == 0,
                iconRes = R.drawable.ic_ui_memory,
                contentDescription = stringResource(R.string.tab_models),
                onClick = { onSelectTab(0) },
            )
            FloatingNavItem(
                selected = selectedTab == 1,
                iconRes = R.drawable.ic_ui_history,
                contentDescription = stringResource(R.string.tab_history),
                onClick = { onSelectTab(1) },
            )
            FloatingNavItem(
                selected = selectedTab == 2,
                iconRes = R.drawable.ic_settings,
                contentDescription = stringResource(R.string.tab_settings),
                onClick = { onSelectTab(2) },
            )
        }
    }
}

@Composable
private fun FloatingNavItem(
    selected: Boolean,
    iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val activePillBg = MaterialTheme.colorScheme.secondaryContainer
    // Fade alpha on the same RGB instead of Color.Transparent (0x00000000) to avoid dark/black lerp flash
    val pillColor by animateColorAsState(
        targetValue = if (selected) activePillBg else activePillBg.copy(alpha = 0f),
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "nav_pill_bg",
    )
    val tint by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "nav_pill_tint",
    )

    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(pillColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun ModelsTabContent(
    modifier: Modifier = Modifier,
    settings: UnkeysSettings,
    downloadedIds: Set<String>,
    downloadStates: Map<String, ModelDownloadState>,
    freeSpaceMb: Long,
    hasMicPermission: Boolean,
    isImeEnabled: Boolean,
    availableUpdate: com.unkeys.data.ReleaseInfo? = null,
    openModelId: String? = null,
    onConsumeOpenModelId: () -> Unit = {},
    onOpenUpdate: () -> Unit = {},
    onDismissUpdate: () -> Unit = {},
    onRequestMic: () -> Unit,
    onOpenImeSettings: () -> Unit,
    onShowImePicker: () -> Unit,
    onDownload: (ModelSpec) -> Unit,
    onCancel: (String) -> Unit,
    onSelect: (String) -> Unit,
    onDelete: (ModelSpec) -> Unit,
) {
    var testText by remember { mutableStateOf("") }
    var detailModel by remember { mutableStateOf<ModelSpec?>(null) }
    var pendingDeleteModel by remember { mutableStateOf<ModelSpec?>(null) }
    var selectedLangFilter by remember { mutableStateOf<String?>(null) }
    var showFilterBar by remember { mutableStateOf(false) }
    val catalogModels by ModelCatalog.modelsFlow.collectAsState()
    val catalogChips by ModelCatalog.filterChipsFlow.collectAsState()
    LaunchedEffect(openModelId, catalogModels) {
        if (!openModelId.isNullOrBlank() && catalogModels.isNotEmpty()) {
            catalogModels.firstOrNull { it.id == openModelId }?.let { spec ->
                detailModel = spec
            }
            onConsumeOpenModelId()
        }
    }
    val filteredModels = remember(selectedLangFilter, catalogModels) {
        val code = selectedLangFilter?.lowercase()
        if (code == null) catalogModels
        else catalogModels.filter { code in it.filterLanguages }
    }
    val effectiveActiveId = remember(settings.activeModelId, downloadedIds, catalogModels) {
        when {
            settings.activeModelId.isNotEmpty() && settings.activeModelId in downloadedIds -> settings.activeModelId
            else -> catalogModels.firstOrNull { it.id in downloadedIds }?.id.orEmpty()
        }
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
            .padding(start = 16.dp, end = 16.dp, top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (!hasMicPermission) {
            InlineActionBanner(
                text = stringResource(R.string.banner_need_mic),
                actionLabel = stringResource(R.string.action_allow),
                onAction = onRequestMic,
            )
        } else if (!isImeEnabled) {
            InlineActionBanner(
                text = stringResource(R.string.banner_ime_disabled),
                actionLabel = stringResource(R.string.action_enable),
                onAction = onOpenImeSettings,
            )
        } else if (availableUpdate != null) {
            UpdateAvailableBanner(
                versionName = availableUpdate.versionName,
                onUpdate = onOpenUpdate,
                onDismiss = onDismissUpdate,
            )
        }

        val clearAlpha by animateFloatAsState(
            targetValue = if (testText.isNotEmpty()) 1f else 0f,
            animationSpec = tween(180, easing = FastOutSlowInEasing),
            label = "clear_btn_alpha",
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(116.dp),
            shape = RoundedCornerShape(20.dp),
            color = cardColor,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                TextField(
                    value = testText,
                    onValueChange = { testText = it },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    placeholder = {
                        Text(
                            text = stringResource(R.string.test_field_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    maxLines = 4,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                    ),
                )

                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(top = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        onClick = { testText = "" },
                        enabled = testText.isNotEmpty(),
                        modifier = Modifier
                            .size(36.dp)
                            .alpha(clearAlpha),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(R.string.cd_dismiss),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Surface(
                        onClick = onShowImePicker,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painterResource(R.drawable.ic_keyboard),
                                contentDescription = stringResource(R.string.cd_prev_keyboard),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }

        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.tab_models),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.free_space_gb, freeSpaceMb / 1024.0),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                val filterActive = showFilterBar || selectedLangFilter != null
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (filterActive) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                        )
                        .clickable { showFilterBar = !showFilterBar }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_ui_filter),
                        contentDescription = stringResource(R.string.cd_filter),
                        tint = if (filterActive) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp),
                    )
                    if (selectedLangFilter != null && !showFilterBar) {
                        Text(
                            text = selectedLangFilter!!,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }

            // Collapsible minimal language filter strip
            AnimatedVisibility(
                visible = showFilterBar,
                enter = expandVertically(tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(200, easing = FastOutSlowInEasing)) + fadeOut(tween(140)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MinimalFilterTab(
                        label = stringResource(R.string.filter_all),
                        selected = selectedLangFilter == null,
                        onClick = { selectedLangFilter = null },
                    )
                    catalogChips.forEach { lang ->
                        MinimalFilterTab(
                            label = lang,
                            selected = selectedLangFilter == lang,
                            onClick = {
                                selectedLangFilter = if (selectedLangFilter == lang) null else lang
                            },
                        )
                    }
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = cardColor,
            ) {
                Column {
                    filteredModels.forEachIndexed { index, spec ->
                        val isDownloaded = spec.id in downloadedIds
                        val isActive = spec.id == effectiveActiveId
                        val dlState = downloadStates[spec.id] ?: ModelDownloadState.Idle

                        ModelListRow(
                            spec = spec,
                            isDownloaded = isDownloaded,
                            isActive = isActive,
                            downloadState = dlState,
                            onRowClick = { detailModel = spec },
                            onDownload = { onDownload(spec) },
                            onCancel = { onCancel(spec.id) },
                            onSelect = { onSelect(spec.id) },
                            onDelete = { pendingDeleteModel = spec },
                        )
                        if (index < filteredModels.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            )
                        }
                    }
                }
            }
        }

        // Extra space so last row scrolls cleanly above the floating bottom bar
        Spacer(Modifier.height(104.dp))
    }

    detailModel?.let { spec ->
        ModelDetailSheet(
            spec = spec,
            appLanguage = settings.appLanguage,
            isDownloaded = spec.id in downloadedIds,
            isActive = spec.id == effectiveActiveId,
            downloadState = downloadStates[spec.id] ?: ModelDownloadState.Idle,
            onDownload = { onDownload(spec) },
            onCancel = { onCancel(spec.id) },
            onSelect = { onSelect(spec.id) },
            onDelete = { pendingDeleteModel = spec },
            onDismiss = { detailModel = null },
        )
    }

    pendingDeleteModel?.let { spec ->
        val sizeText = stringResource(R.string.size_mb, spec.downloadSizeMb)
        AlertDialog(
            onDismissRequest = { pendingDeleteModel = null },
            title = { Text(stringResource(R.string.delete_model_title)) },
            text = {
                Text(stringResource(R.string.delete_model_message, spec.displayName, sizeText))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(spec)
                        if (detailModel?.id == spec.id) {
                            detailModel = null
                        }
                        pendingDeleteModel = null
                    },
                ) {
                    Text(
                        text = stringResource(R.string.model_action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteModel = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun MinimalFilterTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent
    val fg = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModelDetailSheet(
    spec: ModelSpec,
    appLanguage: String,
    isDownloaded: Boolean,
    isActive: Boolean,
    downloadState: ModelDownloadState,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showLanguagesDialog by remember { mutableStateOf(false) }
    val groupColor = if (isSystemInDarkTheme()) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = spec.displayName,
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = spec.localizedDescription(appLanguage),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = groupColor,
            ) {
                Column {
                    DetailRow(stringResource(R.string.model_detail_author), spec.author)
                    SheetDivider()
                    DetailRow(stringResource(R.string.model_detail_arch), spec.architecture)
                    SheetDivider()
                    val shortLangs = spec.localizedLanguagesShort(appLanguage)
                    val allLangs = spec.localizedAllLanguages(appLanguage)
                    if (shortLangs != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showLanguagesDialog = true }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.model_detail_languages),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = shortLangs,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.model_detail_show_languages),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
                        DetailRow(
                            stringResource(R.string.model_detail_languages),
                            allLangs,
                        )
                    }
                    SheetDivider()
                    DetailRow(
                        stringResource(R.string.model_detail_speed),
                        stringResource(spec.speed.labelRes),
                    )
                    SheetDivider()
                    DetailRow(
                        stringResource(R.string.model_detail_accuracy),
                        stringResource(spec.accuracy.labelRes),
                    )
                    SheetDivider()
                    DetailRow(
                        stringResource(R.string.model_detail_punctuation),
                        stringResource(if (spec.hasPunctuation) R.string.model_detail_yes else R.string.model_detail_no),
                    )
                    SheetDivider()
                    DetailRow(
                        stringResource(R.string.model_detail_size),
                        stringResource(R.string.size_mb, spec.downloadSizeMb),
                    )
                    SheetDivider()
                    DetailRow(
                        stringResource(R.string.model_detail_ram),
                        "~${stringResource(R.string.size_mb, spec.ramEstimateMb)}",
                    )
                }
            }

            when (downloadState) {
                is ModelDownloadState.Downloading -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(
                            progress = { downloadState.progress },
                            modifier = Modifier.fillMaxWidth(),
                            gapSize = 0.dp,
                            drawStopIndicator = {},
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.download_progress,
                                    downloadState.downloadedMb,
                                    downloadState.totalMb,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = onCancel) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                    }
                }

                is ModelDownloadState.Error -> {
                    Text(
                        text = downloadState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Button(
                        onClick = onDownload,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text(stringResource(R.string.action_retry))
                    }
                }

                ModelDownloadState.Idle -> {
                    if (!isDownloaded) {
                        Button(
                            onClick = onDownload,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Text(stringResource(R.string.action_download_size, spec.downloadSizeMb))
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (onDelete != null) {
                                OutlinedButton(
                                    onClick = onDelete,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp),
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    Text(stringResource(R.string.model_action_delete))
                                }
                            }
                            Button(
                                onClick = {
                                    onSelect()
                                    onDismiss()
                                },
                                enabled = !isActive,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Text(
                                    stringResource(
                                        if (isActive) R.string.model_action_active else R.string.model_action_use,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLanguagesDialog) {
        val shortLangs = spec.localizedLanguagesShort(appLanguage)
        val allLangs = spec.localizedAllLanguages(appLanguage)
        AlertDialog(
            onDismissRequest = { showLanguagesDialog = false },
            title = {
                Text(
                    text = "${spec.displayName} · ${shortLangs ?: allLangs}",
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = allLangs,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguagesDialog = false }) {
                    Text(stringResource(R.string.action_close))
                }
            },
        )
    }
}

@Composable
private fun SheetDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun InlineActionBanner(
    text: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun UpdateAvailableBanner(
    versionName: String,
    onUpdate: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.banner_update_available, versionName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onUpdate) {
                Text(stringResource(R.string.update_download_action))
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.cd_dismiss),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun ModelListRow(
    spec: ModelSpec,
    isDownloaded: Boolean,
    isActive: Boolean,
    downloadState: ModelDownloadState,
    onRowClick: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    val sizeText = stringResource(R.string.size_mb, spec.downloadSizeMb)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onRowClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isDownloaded && downloadState is ModelDownloadState.Idle) {
                RadioButton(
                    selected = isActive,
                    onClick = onSelect,
                )
                Spacer(Modifier.width(4.dp))
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = spec.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                )
                Text(
                    text = "${spec.languagesLabel} · $sizeText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.68f),
                )
            }

            when (downloadState) {
                is ModelDownloadState.Downloading -> {
                    IconButton(onClick = onCancel) {
                        Icon(
                            painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(R.string.cd_cancel),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                is ModelDownloadState.Error -> {
                    TextButton(onClick = onDownload) {
                        Text(stringResource(R.string.action_retry))
                    }
                }

                ModelDownloadState.Idle -> {
                    if (isDownloaded) {
                        IconButton(onClick = onDelete) {
                            Icon(
                                painterResource(R.drawable.ic_ui_delete),
                                contentDescription = stringResource(R.string.cd_delete),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        IconButton(onClick = onDownload) {
                            Icon(
                                painterResource(R.drawable.ic_ui_download),
                                contentDescription = stringResource(R.string.cd_download),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }

        when (downloadState) {
            is ModelDownloadState.Downloading -> {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { downloadState.progress },
                    modifier = Modifier.fillMaxWidth(),
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        R.string.download_progress,
                        downloadState.downloadedMb,
                        downloadState.totalMb,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            is ModelDownloadState.Error -> {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = downloadState.message,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            ModelDownloadState.Idle -> Unit
        }
    }
}

private fun checkMicPermission(context: Context): Boolean {
    return ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
}

private fun checkImeEnabled(context: Context): Boolean {
    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    return imm.enabledInputMethodList.any { it.packageName == context.packageName }
}

private fun checkNotifPermission(context: Context): Boolean {
    return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}
