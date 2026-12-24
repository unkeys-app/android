package com.unkeys.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.unkeys.R
import com.unkeys.data.ModelCatalog
import com.unkeys.data.ModelDownloadState
import com.unkeys.data.ModelSpec

private const val TOTAL_STEPS = 5

@Composable
fun OnboardingScreen(
    appLanguage: String,
    hasMicPermission: Boolean,
    isImeEnabled: Boolean,
    hasNotifPermission: Boolean,
    downloadedIds: Set<String>,
    downloadStates: Map<String, ModelDownloadState>,
    onRequestMic: () -> Unit,
    onOpenImeSettings: () -> Unit,
    onRequestNotifications: () -> Unit,
    onDownloadModel: (ModelSpec, () -> Unit) -> Unit,
    onCancelDownload: (String) -> Unit,
    onSelectModel: (String) -> Unit,
    onFinish: () -> Unit,
) {
    // 5 steps: 0 Mic -> 1 Enable unKeys -> 2 Notifications -> 3 Model -> 4 Settings tips
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { TOTAL_STEPS })
    val scope = rememberCoroutineScope()
    val step = pagerState.currentPage
    fun goToStep(target: Int) {
        scope.launch {
            pagerState.animateScrollToPage(
                target.coerceIn(0, TOTAL_STEPS - 1),
                animationSpec = tween(280, easing = FastOutSlowInEasing),
            )
        }
    }
    val catalogModels by ModelCatalog.modelsFlow.collectAsState()
    var prevMic by remember { mutableStateOf(hasMicPermission) }
    var prevIme by remember { mutableStateOf(isImeEnabled) }
    var prevNotif by remember { mutableStateOf(hasNotifPermission) }
    var selectedModelId by remember {
        mutableStateOf(
            downloadStates.entries.firstOrNull { it.value is ModelDownloadState.Downloading }?.key
                ?: downloadedIds.firstOrNull()
                ?: catalogModels.firstOrNull()?.id.orEmpty(),
        )
    }
    var cancelledModelId by remember { mutableStateOf<String?>(null) }
    var detailModel by remember { mutableStateOf<ModelSpec?>(null) }

    LaunchedEffect(hasMicPermission) {
        if (pagerState.currentPage == 0 && !prevMic && hasMicPermission) {
            pagerState.animateScrollToPage(1, animationSpec = tween(280, easing = FastOutSlowInEasing))
        }
        prevMic = hasMicPermission
    }
    LaunchedEffect(isImeEnabled) {
        if (pagerState.currentPage == 1 && !prevIme && isImeEnabled) {
            pagerState.animateScrollToPage(2, animationSpec = tween(280, easing = FastOutSlowInEasing))
        }
        prevIme = isImeEnabled
    }
    LaunchedEffect(hasNotifPermission) {
        if (pagerState.currentPage == 2 && !prevNotif && hasNotifPermission) {
            pagerState.animateScrollToPage(3, animationSpec = tween(280, easing = FastOutSlowInEasing))
        }
        prevNotif = hasNotifPermission
    }

    val selectedSpec = catalogModels.firstOrNull { it.id == selectedModelId } ?: catalogModels.first()
    val rawDlState = downloadStates[selectedSpec.id] ?: ModelDownloadState.Idle
    // Reset local optimistic cancel latch once the store reflects Idle/Error
    LaunchedEffect(rawDlState, selectedSpec.id) {
        if (cancelledModelId == selectedSpec.id && rawDlState !is ModelDownloadState.Downloading) {
            cancelledModelId = null
        }
    }
    val selectedDlState = if (cancelledModelId == selectedSpec.id && rawDlState is ModelDownloadState.Downloading) {
        ModelDownloadState.Idle
    } else {
        rawDlState
    }
    val isSelectedDownloaded = selectedSpec.id in downloadedIds
    val cardColor = if (isSystemInDarkTheme()) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }

    val bgColor = MaterialTheme.colorScheme.surfaceContainerLow

    Scaffold(
        containerColor = bgColor,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    if (step > 0) {
                        TextButton(
                            onClick = { goToStep(step - 1) },
                            modifier = Modifier.align(Alignment.CenterStart),
                        ) {
                            Text(
                                text = stringResource(R.string.action_back),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        repeat(TOTAL_STEPS) { index ->
                            val pillWidth by animateDpAsState(
                                targetValue = if (index == step) 28.dp else 10.dp,
                                animationSpec = tween(260, easing = FastOutSlowInEasing),
                                label = "step_pill_w",
                            )
                            val pillColor by animateColorAsState(
                                targetValue = if (index <= step) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                animationSpec = tween(260, easing = FastOutSlowInEasing),
                                label = "step_pill_c",
                            )
                            Box(
                                modifier = Modifier
                                    .height(4.dp)
                                    .width(pillWidth)
                                    .clip(CircleShape)
                                    .background(pillColor),
                            )
                        }
                    }
                    if (step < TOTAL_STEPS - 1) {
                        TextButton(
                            onClick = onFinish,
                            modifier = Modifier.align(Alignment.CenterEnd),
                        ) {
                            Text(
                                text = stringResource(if (step == 3) R.string.action_later else R.string.action_skip),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) { currentStep ->
                    when (currentStep) {
                        0 -> IllustratedStepBody(
                            illustration = {
                                AdaptiveDoodle(
                                    resId = R.drawable.doodle_mic,
                                    modifier = Modifier.size(210.dp),
                                )
                            },
                            title = stringResource(R.string.onboarding_mic_title),
                            subtitle = stringResource(R.string.onboarding_mic_subtitle),
                        )

                        1 -> IllustratedStepBody(
                            illustration = {
                                AdaptiveDoodle(
                                    resId = R.drawable.doodle_keyboard,
                                    modifier = Modifier.size(210.dp),
                                )
                            },
                            title = stringResource(R.string.onboarding_ime_title),
                            subtitle = stringResource(R.string.onboarding_ime_subtitle),
                        )

                        2 -> IllustratedStepBody(
                            illustration = {
                                AdaptiveDoodle(
                                    resId = R.drawable.doodle_notif,
                                    modifier = Modifier.size(210.dp),
                                )
                            },
                            title = stringResource(R.string.onboarding_notif_title),
                            subtitle = stringResource(R.string.onboarding_notif_subtitle),
                        )

                        3 -> ModelStepBody(
                            models = catalogModels,
                            selectedModelId = selectedModelId,
                            downloadedIds = downloadedIds,
                            downloadStates = downloadStates,
                            cardColor = cardColor,
                            onSelect = { selectedModelId = it },
                            onShowInfo = { detailModel = it },
                        )

                        else -> IllustratedStepBody(
                            illustration = {
                                AdaptiveDoodle(
                                    resId = R.drawable.doodle_settings,
                                    modifier = Modifier.size(210.dp),
                                )
                            },
                            title = stringResource(R.string.onboarding_settings_title),
                            subtitle = stringResource(R.string.onboarding_settings_subtitle),
                        )
                    }
                }
            }

            // Soft bottom fade matching the Home screen's floating bar backdrop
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

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (step) {
                    0 -> Button(
                        onClick = { if (hasMicPermission) goToStep(1) else onRequestMic() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text(stringResource(if (hasMicPermission) R.string.action_next else R.string.action_allow))
                    }

                    1 -> Button(
                        onClick = { if (isImeEnabled) goToStep(2) else onOpenImeSettings() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text(
                            stringResource(
                                if (isImeEnabled) R.string.action_next else R.string.action_open_settings,
                            ),
                        )
                    }

                    2 -> Button(
                        onClick = { if (hasNotifPermission) goToStep(3) else onRequestNotifications() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text(stringResource(if (hasNotifPermission) R.string.action_next else R.string.action_allow))
                    }

                    3 -> {
                        val ctaMode = when (selectedDlState) {
                            is ModelDownloadState.Downloading -> 1
                            is ModelDownloadState.Error -> 2
                            ModelDownloadState.Idle -> 0
                        }
                        AnimatedContent(
                            targetState = ctaMode,
                            transitionSpec = {
                                fadeIn(tween(150, easing = FastOutSlowInEasing)) togetherWith
                                    fadeOut(tween(120, easing = FastOutSlowInEasing))
                            },
                            label = "onboarding_dl_cta",
                        ) { mode ->
                            when (mode) {
                                1 -> {
                                    val dl = selectedDlState as? ModelDownloadState.Downloading
                                    val progress = dl?.progress?.coerceIn(0f, 1f) ?: 0f
                                    val animatedProgress by animateFloatAsState(
                                        targetValue = progress,
                                        animationSpec = tween(180, easing = FastOutSlowInEasing),
                                        label = "onboarding_dl_fill",
                                    )
                                    val pct = (progress * 100f).toInt().coerceIn(0, 100)
                                    val progressLabel = "$pct% · ${
                                        stringResource(
                                            R.string.download_progress,
                                            dl?.downloadedMb ?: 0,
                                            dl?.totalMb ?: selectedSpec.downloadSizeMb,
                                        )
                                    }"
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(52.dp)
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(MaterialTheme.colorScheme.secondaryContainer),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = progressLabel,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                maxLines = 1,
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .matchParentSize()
                                                    .drawWithContent {
                                                        clipRect(right = size.width * animatedProgress) {
                                                            this@drawWithContent.drawContent()
                                                        }
                                                    }
                                                    .background(MaterialTheme.colorScheme.primary),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = progressLabel,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                        FilledTonalIconButton(
                                            onClick = {
                                                cancelledModelId = selectedSpec.id
                                                onCancelDownload(selectedSpec.id)
                                            },
                                            modifier = Modifier.size(52.dp),
                                            shape = RoundedCornerShape(16.dp),
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_close),
                                                contentDescription = stringResource(R.string.action_cancel),
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }

                                2 -> {
                                    val errMsg = (selectedDlState as? ModelDownloadState.Error)?.message.orEmpty()
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (errMsg.isNotEmpty()) {
                                            Text(
                                                text = errMsg,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                        }
                                        Button(
                                            onClick = {
                                                cancelledModelId = null
                                                onDownloadModel(selectedSpec) {
                                                    onSelectModel(selectedSpec.id)
                                                    goToStep(4)
                                                }
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(52.dp),
                                            shape = RoundedCornerShape(16.dp),
                                        ) {
                                            Text(stringResource(R.string.action_retry))
                                        }
                                    }
                                }

                                else -> Button(
                                    onClick = {
                                        if (isSelectedDownloaded) {
                                            onSelectModel(selectedSpec.id)
                                            goToStep(4)
                                        } else {
                                            cancelledModelId = null
                                            onDownloadModel(selectedSpec) {
                                                onSelectModel(selectedSpec.id)
                                                goToStep(4)
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp),
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    Text(
                                        if (isSelectedDownloaded) {
                                            stringResource(R.string.action_next)
                                        } else {
                                            stringResource(R.string.action_download_size, selectedSpec.downloadSizeMb)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    else -> Button(
                        onClick = onFinish,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text(stringResource(R.string.action_done))
                    }
                }
            }
        }

        detailModel?.let { spec ->
            val rawState = downloadStates[spec.id] ?: ModelDownloadState.Idle
            val sheetDlState = if (cancelledModelId == spec.id && rawState is ModelDownloadState.Downloading) {
                ModelDownloadState.Idle
            } else {
                rawState
            }
            ModelDetailSheet(
                spec = spec,
                appLanguage = appLanguage,
                isDownloaded = spec.id in downloadedIds,
                isActive = spec.id == selectedModelId,
                downloadState = sheetDlState,
                onDownload = {
                    cancelledModelId = null
                    selectedModelId = spec.id
                    onDownloadModel(spec) {
                        onSelectModel(spec.id)
                        goToStep(4)
                    }
                    detailModel = null
                },
                onCancel = {
                    cancelledModelId = spec.id
                    onCancelDownload(spec.id)
                },
                onSelect = { selectedModelId = spec.id },
                onDismiss = { detailModel = null },
            )
        }
    }
}

@Composable
private fun AdaptiveDoodle(
    resId: Int,
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(resId),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onBackground),
        modifier = modifier,
    )
}

@Composable
private fun IllustratedStepBody(
    illustration: @Composable () -> Unit,
    title: String,
    subtitle: String,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        illustration()
        Spacer(Modifier.height(28.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ModelStepBody(
    models: List<ModelSpec>,
    selectedModelId: String,
    downloadedIds: Set<String>,
    downloadStates: Map<String, ModelDownloadState>,
    cardColor: androidx.compose.ui.graphics.Color,
    onSelect: (String) -> Unit,
    onShowInfo: (ModelSpec) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = 12.dp, bottom = 84.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.onboarding_model_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.onboarding_model_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = cardColor,
        ) {
            Column {
                models.forEachIndexed { index, spec ->
                    val isSelected = spec.id == selectedModelId
                    val isDownloaded = spec.id in downloadedIds
                    val isBusy = downloadStates[spec.id] is ModelDownloadState.Downloading
                    val sizeText = stringResource(R.string.size_mb, spec.downloadSizeMb)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isBusy) { onSelect(spec.id) }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { if (!isBusy) onSelect(spec.id) },
                        )
                        Spacer(Modifier.width(4.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = spec.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                            )
                            Text(
                                text = "${spec.languagesLabel} · $sizeText",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.68f),
                            )
                        }
                        val dlState = downloadStates[spec.id]
                        if (dlState is ModelDownloadState.Downloading) {
                            Spacer(Modifier.width(4.dp))
                            CircularProgressIndicator(
                                progress = { dlState.progress },
                                modifier = Modifier
                                    .padding(end = 2.dp)
                                    .size(20.dp),
                                strokeWidth = 2.2.dp,
                                gapSize = 0.dp,
                            )
                        } else if (isDownloaded) {
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                painter = painterResource(R.drawable.ic_ui_check),
                                contentDescription = stringResource(R.string.badge_downloaded),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(end = 2.dp)
                                    .size(20.dp),
                            )
                        }
                        IconButton(
                            onClick = { onShowInfo(spec) },
                            modifier = Modifier.size(38.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_ui_info),
                                contentDescription = spec.displayName,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    if (index < models.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 52.dp, end = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                        )
                    }
                }
            }
        }
    }
}
