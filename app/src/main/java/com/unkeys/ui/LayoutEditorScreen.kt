package com.unkeys.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.unkeys.R
import com.unkeys.data.ImeKeyItem
import com.unkeys.data.ImeKeyType
import com.unkeys.data.ImeLayoutConfig
import com.unkeys.data.ImeLayoutData
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class ResizeEdge { LEFT, RIGHT, TOP, BOTTOM }

private val GridSpring = spring<Float>(
    dampingRatio = 0.84f,
    stiffness = Spring.StiffnessMedium,
)

private val ScaleSpring = spring<Float>(
    dampingRatio = 0.78f,
    stiffness = Spring.StiffnessMedium,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LayoutEditorScreen(
    layout: ImeLayoutData,
    onLayoutChange: (ImeLayoutData) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val noSpaceMsg = stringResource(R.string.layout_editor_no_space)

    // Optimistic local state so drag/drop, resize & slider never snap back waiting for DataStore
    var workingLayout by remember { mutableStateOf(layout) }
    var pendingLayout by remember { mutableStateOf<ImeLayoutData?>(null) }

    var selectedType by remember { mutableStateOf<ImeKeyType?>(ImeKeyType.SPACE) }
    var lastShownItem by remember { mutableStateOf<ImeKeyItem?>(null) }
    var draggingStartItem by remember { mutableStateOf<ImeKeyItem?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var hoverCell by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    LaunchedEffect(layout) {
        if (layout == pendingLayout) {
            pendingLayout = null
        } else if (pendingLayout == null && draggingStartItem == null) {
            workingLayout = layout
        }
    }

    val commitLayout: (ImeLayoutData) -> Unit = { next ->
        workingLayout = next
        pendingLayout = next
        onLayoutChange(next)
    }

    val latestLayout by rememberUpdatedState(workingLayout)
    val latestCommit by rememberUpdatedState(commitLayout)

    BackHandler(onBack = onBack)

    val isDark = isSystemInDarkTheme()
    val bgColor = MaterialTheme.colorScheme.surfaceContainerLow
    val cardColor = if (isDark) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val keyBgColor = if (isDark) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val slotColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.055f else 0.045f)

    val placedTypes = remember(workingLayout.items) { workingLayout.items.map { it.type }.toSet() }
    val availableButtons = remember(placedTypes) {
        ImeKeyType.entries.filter { it !in placedTypes && !isPunctuationKey(it) }
    }
    val availableMarks = remember(placedTypes) {
        ImeKeyType.entries.filter { it !in placedTypes && isPunctuationKey(it) }
    }
    val selectedItem = remember(workingLayout.items, selectedType) {
        workingLayout.items.firstOrNull { it.type == selectedType }
    }
    if (selectedItem != null) {
        lastShownItem = selectedItem
    }

    Scaffold(
        containerColor = bgColor,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.layout_editor_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(
                            text = stringResource(R.string.action_back),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            commitLayout(ImeLayoutConfig.defaultLayout())
                            selectedType = ImeKeyType.SPACE
                        },
                    ) {
                        Text(
                            text = stringResource(R.string.layout_editor_reset),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = bgColor),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState(), enabled = draggingStartItem == null)
                .padding(start = 16.dp, end = 16.dp, top = 4.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = cardColor,
            ) {
                Text(
                    text = stringResource(R.string.layout_editor_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                )
            }

            // Preview + collapsible inspector grouped together so deselecting never creates double spacing
            Column(modifier = Modifier.fillMaxWidth()) {
                // Live resizable keyboard preview & interactive drag / swap / edge-resize canvas
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = cardColor,
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                            .height(ImeLayoutConfig.DEFAULT_HEIGHT_DP.dp),
                    ) {
                        val density = LocalDensity.current
                        val gap = 6.dp
                        val cols = workingLayout.cols
                        val rows = workingLayout.rows
                        val cellW = (maxWidth - gap * (cols - 1)) / cols
                        val cellH = (maxHeight - gap * (rows - 1)) / rows
                        val cellWPx = with(density) { cellW.toPx() }
                        val cellHPx = with(density) { cellH.toPx() }
                        val gapPx = with(density) { gap.toPx() }
                        val strideXPx = cellWPx + gapPx
                        val strideYPx = cellHPx + gapPx

                        // Background empty cells (tap to move selected button here)
                        for (r in 0 until rows) {
                            for (c in 0 until cols) {
                                key(r * 100 + c) {
                                    Box(
                                        modifier = Modifier
                                            .offset(
                                                x = (cellW + gap) * c,
                                                y = (cellH + gap) * r,
                                            )
                                            .size(width = cellW, height = cellH)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(slotColor)
                                            .clickable(
                                                enabled = selectedItem != null && draggingStartItem == null,
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                            ) {
                                                val sel = selectedItem ?: return@clickable
                                                ImeLayoutConfig.moveOrSwap(latestLayout, sel.type, c, r)
                                                    ?.let { (next, _) ->
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        latestCommit(next)
                                                    }
                                            },
                                    )
                                }
                            }
                        }

                        // Smooth drop / swap ghost highlight while dragging
                        val activeStart = draggingStartItem
                        val target = hoverCell
                        if (activeStart != null && target != null) {
                            val result = ImeLayoutConfig.moveOrSwap(workingLayout, activeStart.type, target.first, target.second)
                            val isSwap = result?.second == true
                            val valid = result != null
                            val animGhostCol by animateFloatAsState(target.first.toFloat(), GridSpring, label = "ghost_col")
                            val animGhostRow by animateFloatAsState(target.second.toFloat(), GridSpring, label = "ghost_row")
                            val ghostW = cellW * activeStart.colSpan + gap * (activeStart.colSpan - 1)
                            val ghostH = cellH * activeStart.rowSpan + gap * (activeStart.rowSpan - 1)

                            val ghostFill by animateColorAsState(
                                when {
                                    isSwap -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.24f)
                                    valid -> MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
                                    else -> MaterialTheme.colorScheme.error.copy(alpha = 0.20f)
                                },
                                animationSpec = tween(140),
                                label = "ghost_fill",
                            )
                            val ghostStroke by animateColorAsState(
                                when {
                                    isSwap -> MaterialTheme.colorScheme.tertiary
                                    valid -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.error
                                },
                                animationSpec = tween(140),
                                label = "ghost_stroke",
                            )
                            Box(
                                modifier = Modifier
                                    .zIndex(1f)
                                    .offset(
                                        x = (cellW + gap) * animGhostCol,
                                        y = (cellH + gap) * animGhostRow,
                                    )
                                    .size(width = ghostW, height = ghostH)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(ghostFill)
                                    .border(1.5.dp, ghostStroke, RoundedCornerShape(14.dp)),
                            )
                        }

                        // Buttons animate in fractional grid coordinates so height slider drags stay 100% locked
                        workingLayout.items.forEach { item ->
                            key(item.type) {
                                val isSelected = item.type == selectedType
                                val isDragging = draggingStartItem?.type == item.type

                                val animCol = remember { Animatable(item.col.toFloat()) }
                                val animRow = remember { Animatable(item.row.toFloat()) }
                                val animColSpan = remember { Animatable(item.colSpan.toFloat()) }
                                val animRowSpan = remember { Animatable(item.rowSpan.toFloat()) }

                                LaunchedEffect(item.col, item.row, isDragging) {
                                    if (!isDragging) {
                                        launch { animCol.animateTo(item.col.toFloat(), GridSpring) }
                                        launch { animRow.animateTo(item.row.toFloat(), GridSpring) }
                                    }
                                }
                                LaunchedEffect(item.colSpan, item.rowSpan) {
                                    launch { animColSpan.animateTo(item.colSpan.toFloat(), GridSpring) }
                                    launch { animRowSpan.animateTo(item.rowSpan.toFloat(), GridSpring) }
                                }

                                val animScale by animateFloatAsState(
                                    targetValue = if (isDragging) 1.06f else 1f,
                                    animationSpec = ScaleSpring,
                                    label = "key_scale",
                                )
                                val animAlpha by animateFloatAsState(
                                    targetValue = if (isDragging) 0.92f else 1f,
                                    animationSpec = tween(120),
                                    label = "key_alpha",
                                )

                                val keyW = cellW * animColSpan.value + gap * (animColSpan.value - 1f)
                                val keyH = cellH * animRowSpan.value + gap * (animRowSpan.value - 1f)
                                val keyX = (cellW + gap) * animCol.value
                                val keyY = (cellH + gap) * animRow.value

                                Box(
                                    modifier = Modifier
                                        .zIndex(if (isDragging) 20f else if (isSelected) 5f else 2f)
                                        .offset(x = keyX, y = keyY)
                                        .size(width = keyW, height = keyH)
                                        .graphicsLayer {
                                            scaleX = animScale
                                            scaleY = animScale
                                            alpha = animAlpha
                                            shadowElevation = if (isDragging) 16f else 0f
                                            shape = RoundedCornerShape(14.dp)
                                            clip = false
                                        },
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .pointerInput(item.type, strideXPx, strideYPx) {
                                                var lastSnap: Pair<Int, Int>? = null
                                                detectDragGestures(
                                                    onDragStart = {
                                                        val start = latestLayout.items.firstOrNull { it.type == item.type }
                                                            ?: return@detectDragGestures
                                                        selectedType = item.type
                                                        draggingStartItem = start
                                                        dragOffset = Offset.Zero
                                                        lastSnap = start.col to start.row
                                                        hoverCell = lastSnap
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        val start = draggingStartItem ?: return@detectDragGestures
                                                        if (start.type != item.type) return@detectDragGestures
                                                        change.consume()
                                                        dragOffset += dragAmount
                                                        val fracCol = start.col + dragOffset.x / strideXPx
                                                        val fracRow = start.row + dragOffset.y / strideYPx
                                                        scope.launch {
                                                            animCol.snapTo(fracCol)
                                                            animRow.snapTo(fracRow)
                                                        }
                                                        val rawCol = fracCol.roundToInt()
                                                            .coerceIn(0, (latestLayout.cols - start.colSpan).coerceAtLeast(0))
                                                        val rawRow = fracRow.roundToInt()
                                                            .coerceIn(0, (latestLayout.rows - start.rowSpan).coerceAtLeast(0))
                                                        val nextSnap = rawCol to rawRow
                                                        if (nextSnap != lastSnap) {
                                                            lastSnap = nextSnap
                                                            hoverCell = nextSnap
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        val start = draggingStartItem
                                                        val drop = hoverCell
                                                        if (start != null && start.type == item.type && drop != null) {
                                                            ImeLayoutConfig.moveOrSwap(latestLayout, start.type, drop.first, drop.second)
                                                                ?.let { (next, _) -> latestCommit(next) }
                                                        }
                                                        draggingStartItem = null
                                                        dragOffset = Offset.Zero
                                                        hoverCell = null
                                                        lastSnap = null
                                                    },
                                                    onDragCancel = {
                                                        draggingStartItem = null
                                                        dragOffset = Offset.Zero
                                                        hoverCell = null
                                                        lastSnap = null
                                                    },
                                                )
                                            }
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                            ) {
                                                selectedType = if (selectedType == item.type) null else item.type
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        EditorKeyVisual(
                                            item = item,
                                            isSelected = isSelected,
                                            keyBgColor = keyBgColor,
                                            maxW = keyW,
                                            maxH = keyH,
                                        )
                                    }

                                    // 4 smooth outer resize handles (placed slightly outside the button edge so they never fight drags)
                                    val handleAlpha by animateFloatAsState(
                                        targetValue = if (isSelected && !isDragging) 1f else 0f,
                                        animationSpec = tween(150),
                                        label = "handle_alpha",
                                    )
                                    if (handleAlpha > 0.01f) {
                                        ResizeHandle(
                                            edge = ResizeEdge.RIGHT,
                                            itemType = item.type,
                                            strideXPx = strideXPx,
                                            strideYPx = strideYPx,
                                            latestLayout = workingLayout,
                                            haloColor = cardColor,
                                            onLayoutChange = latestCommit,
                                            onSnap = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                                            modifier = Modifier
                                                .align(Alignment.CenterEnd)
                                                .alpha(handleAlpha),
                                        )
                                        ResizeHandle(
                                            edge = ResizeEdge.LEFT,
                                            itemType = item.type,
                                            strideXPx = strideXPx,
                                            strideYPx = strideYPx,
                                            latestLayout = workingLayout,
                                            haloColor = cardColor,
                                            onLayoutChange = latestCommit,
                                            onSnap = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                                            modifier = Modifier
                                                .align(Alignment.CenterStart)
                                                .alpha(handleAlpha),
                                        )
                                        ResizeHandle(
                                            edge = ResizeEdge.BOTTOM,
                                            itemType = item.type,
                                            strideXPx = strideXPx,
                                            strideYPx = strideYPx,
                                            latestLayout = workingLayout,
                                            haloColor = cardColor,
                                            onLayoutChange = latestCommit,
                                            onSnap = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .alpha(handleAlpha),
                                        )
                                        ResizeHandle(
                                            edge = ResizeEdge.TOP,
                                            itemType = item.type,
                                            strideXPx = strideXPx,
                                            strideYPx = strideYPx,
                                            latestLayout = workingLayout,
                                            haloColor = cardColor,
                                            onLayoutChange = latestCommit,
                                            onSnap = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .alpha(handleAlpha),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Selected button inspector — updates in-place with zero blink on move or resize
                AnimatedVisibility(
                    visible = selectedItem != null,
                    enter = fadeIn(tween(150)) + expandVertically(tween(180)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(160)),
                ) {
                    val item = selectedItem ?: lastShownItem
                    if (item != null) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp),
                            shape = RoundedCornerShape(20.dp),
                            color = cardColor,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(keyLabelRes(item.type)),
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                commitLayout(workingLayout.copy(items = workingLayout.items.filterNot { it.type == item.type }))
                                                selectedType = null
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_ui_delete),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = stringResource(R.string.layout_editor_remove),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }

                                StepperRow(
                                    label = stringResource(R.string.layout_editor_width),
                                    valueText = "${item.colSpan} / ${workingLayout.cols}",
                                    canDec = item.colSpan > 1,
                                    canInc = item.colSpan < workingLayout.cols &&
                                        ImeLayoutConfig.resizeItem(workingLayout, item.type, newColSpan = item.colSpan + 1) != null,
                                    onDec = {
                                        ImeLayoutConfig.resizeItem(workingLayout, item.type, newColSpan = item.colSpan - 1)
                                            ?.let {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                commitLayout(it)
                                            }
                                    },
                                    onInc = {
                                        ImeLayoutConfig.resizeItem(workingLayout, item.type, newColSpan = item.colSpan + 1)
                                            ?.let {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                commitLayout(it)
                                            }
                                    },
                                )
                                StepperRow(
                                    label = stringResource(R.string.layout_editor_height),
                                    valueText = "${item.rowSpan} / ${workingLayout.rows}",
                                    canDec = item.rowSpan > 1,
                                    canInc = item.rowSpan < workingLayout.rows &&
                                        ImeLayoutConfig.resizeItem(workingLayout, item.type, newRowSpan = item.rowSpan + 1) != null,
                                    onDec = {
                                        ImeLayoutConfig.resizeItem(workingLayout, item.type, newRowSpan = item.rowSpan - 1)
                                            ?.let {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                commitLayout(it)
                                            }
                                    },
                                    onInc = {
                                        ImeLayoutConfig.resizeItem(workingLayout, item.type, newRowSpan = item.rowSpan + 1)
                                            ?.let {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                commitLayout(it)
                                            }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Grid dimensions & Panel height card
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.layout_editor_grid),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = cardColor,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        StepperRow(
                            label = stringResource(R.string.layout_editor_cols),
                            valueText = "${workingLayout.cols}",
                            canDec = workingLayout.cols > ImeLayoutConfig.MIN_COLS,
                            canInc = workingLayout.cols < ImeLayoutConfig.MAX_COLS,
                            onDec = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                commitLayout(ImeLayoutConfig.resizeGrid(workingLayout, workingLayout.cols - 1, workingLayout.rows))
                            },
                            onInc = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                commitLayout(ImeLayoutConfig.resizeGrid(workingLayout, workingLayout.cols + 1, workingLayout.rows))
                            },
                        )
                        StepperRow(
                            label = stringResource(R.string.layout_editor_rows),
                            valueText = "${workingLayout.rows}",
                            canDec = workingLayout.rows > ImeLayoutConfig.MIN_ROWS,
                            canInc = workingLayout.rows < ImeLayoutConfig.MAX_ROWS,
                            onDec = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                commitLayout(ImeLayoutConfig.resizeGrid(workingLayout, workingLayout.cols, workingLayout.rows - 1))
                            },
                            onInc = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                commitLayout(ImeLayoutConfig.resizeGrid(workingLayout, workingLayout.cols, workingLayout.rows + 1))
                            },
                        )
                        Column(
                            modifier = Modifier.padding(top = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.layout_editor_panel_height),
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = stringResource(R.string.layout_editor_dp, workingLayout.heightDp),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = GeistMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            MinimalHeightSlider(
                                value = workingLayout.heightDp,
                                min = ImeLayoutConfig.MIN_HEIGHT_DP,
                                max = ImeLayoutConfig.MAX_HEIGHT_DP,
                                onValueChange = { snapped ->
                                    if (snapped != workingLayout.heightDp) {
                                        commitLayout(workingLayout.copy(heightDp = snapped))
                                    }
                                },
                            )
                        }
                    }
                }
            }

            // Add-button & punctuation palettes split cleanly
            val addKeyAction: (ImeKeyType) -> Unit = { keyType ->
                val desiredW = keyType.defaultColSpan.coerceAtMost(workingLayout.cols)
                val desiredH = keyType.defaultRowSpan.coerceAtMost(workingLayout.rows)
                val spot = ImeLayoutConfig.findFreeSpot(workingLayout, desiredW, desiredH)
                    ?: ImeLayoutConfig.findFreeSpot(workingLayout, 1, 1)
                if (spot == null) {
                    Toast.makeText(context, noSpaceMsg, Toast.LENGTH_SHORT).show()
                } else {
                    val w = if (ImeLayoutConfig.canPlace(
                            workingLayout.items,
                            ImeKeyItem(keyType, spot.first, spot.second, desiredW, desiredH),
                            workingLayout.cols,
                            workingLayout.rows,
                        )
                    ) desiredW else 1
                    val h = if (ImeLayoutConfig.canPlace(
                            workingLayout.items,
                            ImeKeyItem(keyType, spot.first, spot.second, w, desiredH),
                            workingLayout.cols,
                            workingLayout.rows,
                        )
                    ) desiredH else 1
                    val newItem = ImeKeyItem(keyType, spot.first, spot.second, w, h)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    commitLayout(workingLayout.copy(items = workingLayout.items + newItem))
                    selectedType = keyType
                }
            }

            AddPaletteSection(
                title = stringResource(R.string.layout_editor_add),
                emptyText = stringResource(R.string.layout_editor_all_added),
                keys = availableButtons,
                cardColor = cardColor,
                onAdd = addKeyAction,
            )

            AddPaletteSection(
                title = stringResource(R.string.layout_editor_add_marks),
                emptyText = stringResource(R.string.layout_editor_all_marks_added),
                keys = availableMarks,
                cardColor = cardColor,
                onAdd = addKeyAction,
            )

            Spacer(Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun AddPaletteSection(
    title: String,
    emptyText: String,
    keys: List<ImeKeyType>,
    cardColor: Color,
    onAdd: (ImeKeyType) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = cardColor,
        ) {
            if (keys.isEmpty()) {
                Text(
                    text = emptyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                )
            } else {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        keys.forEach { keyType ->
                            FilledTonalButton(
                                onClick = { onAdd(keyType) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = stringResource(keyLabelRes(keyType)),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun isPunctuationKey(type: ImeKeyType): Boolean = when (type) {
    ImeKeyType.COMMA,
    ImeKeyType.PERIOD,
    ImeKeyType.QUESTION,
    ImeKeyType.EXCLAMATION,
    ImeKeyType.COLON,
    ImeKeyType.SEMICOLON,
    ImeKeyType.HYPHEN,
    ImeKeyType.QUOTE,
    -> true
    else -> false
}

@Composable
private fun MinimalHeightSlider(
    value: Int,
    min: Int,
    max: Int,
    onValueChange: (Int) -> Unit,
) {
    val fraction = ((value - min).toFloat() / (max - min).coerceAtLeast(1)).coerceIn(0f, 1f)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val barHeight = 28.dp
    val handleInset = 8.dp
    val handleWidth = 3.5.dp
    val handleHeight = 14.dp
    val density = LocalDensity.current

    fun snapFromFraction(f: Float): Int {
        val raw = min + f.coerceIn(0f, 1f) * (max - min)
        return ((raw / 8f).roundToInt() * 8).coerceIn(min, max)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(barHeight),
        contentAlignment = Alignment.CenterStart,
    ) {
        val totalWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val fillWidth = (maxWidth * fraction).coerceAtLeast(barHeight)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .pointerInput(min, max, totalWidthPx) {
                    detectTapGestures { offset ->
                        latestOnValueChange(snapFromFraction(offset.x / totalWidthPx))
                    }
                }
                .pointerInput(min, max, totalWidthPx) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        latestOnValueChange(snapFromFraction(change.position.x / totalWidthPx))
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .width(fillWidth)
                    .height(barHeight)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(
                    modifier = Modifier
                        .padding(end = handleInset)
                        .size(width = handleWidth, height = handleHeight)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.88f)),
                )
            }
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    valueText: String,
    canDec: Boolean,
    canInc: Boolean,
    onDec: () -> Unit,
    onInc: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        FilledTonalIconButton(
            onClick = onDec,
            enabled = canDec,
            modifier = Modifier.size(34.dp),
        ) {
            Text("−", fontSize = 18.sp, fontWeight = FontWeight.Medium)
        }
        Text(
            text = valueText,
            style = MaterialTheme.typography.titleSmall.copy(fontFamily = GeistMonoFontFamily),
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        FilledTonalIconButton(
            onClick = onInc,
            enabled = canInc,
            modifier = Modifier.size(34.dp),
        ) {
            Text("+", fontSize = 18.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun ResizeHandle(
    edge: ResizeEdge,
    itemType: ImeKeyType,
    strideXPx: Float,
    strideYPx: Float,
    latestLayout: ImeLayoutData,
    haloColor: Color,
    onLayoutChange: (ImeLayoutData) -> Unit,
    onSnap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isVerticalBar = edge == ResizeEdge.LEFT || edge == ResizeEdge.RIGHT
    val touchW = if (isVerticalBar) 24.dp else 32.dp
    val touchH = if (isVerticalBar) 32.dp else 24.dp
    val pillW = if (isVerticalBar) 4.dp else 14.dp
    val pillH = if (isVerticalBar) 14.dp else 4.dp
    val offsetX = when (edge) {
        ResizeEdge.LEFT -> (-11).dp
        ResizeEdge.RIGHT -> 11.dp
        else -> 0.dp
    }
    val offsetY = when (edge) {
        ResizeEdge.TOP -> (-11).dp
        ResizeEdge.BOTTOM -> 11.dp
        else -> 0.dp
    }

    val currentLayout by rememberUpdatedState(latestLayout)
    val currentOnChange by rememberUpdatedState(onLayoutChange)
    val currentOnSnap by rememberUpdatedState(onSnap)

    Box(
        modifier = modifier
            .zIndex(15f)
            .offset(x = offsetX, y = offsetY)
            .size(touchW, touchH)
            .pointerInput(itemType, edge, strideXPx, strideYPx) {
                var accumX = 0f
                var accumY = 0f
                var startItem: ImeKeyItem? = null
                detectDragGestures(
                    onDragStart = {
                        accumX = 0f
                        accumY = 0f
                        startItem = currentLayout.items.firstOrNull { it.type == itemType }
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val origin = startItem ?: return@detectDragGestures
                        accumX += dragAmount.x
                        accumY += dragAmount.y
                        val dCols = (accumX / strideXPx).roundToInt()
                        val dRows = (accumY / strideYPx).roundToInt()
                        val candidate = when (edge) {
                            ResizeEdge.RIGHT -> origin.copy(
                                colSpan = (origin.colSpan + dCols).coerceIn(1, currentLayout.cols - origin.col),
                            )
                            ResizeEdge.LEFT -> {
                                val newCol = (origin.col + dCols).coerceIn(0, origin.col + origin.colSpan - 1)
                                origin.copy(col = newCol, colSpan = origin.col + origin.colSpan - newCol)
                            }
                            ResizeEdge.BOTTOM -> origin.copy(
                                rowSpan = (origin.rowSpan + dRows).coerceIn(1, currentLayout.rows - origin.row),
                            )
                            ResizeEdge.TOP -> {
                                val newRow = (origin.row + dRows).coerceIn(0, origin.row + origin.rowSpan - 1)
                                origin.copy(row = newRow, rowSpan = origin.row + origin.rowSpan - newRow)
                            }
                        }
                        val existing = currentLayout.items.firstOrNull { it.type == itemType }
                        if (existing != candidate) {
                            ImeLayoutConfig.setItemBounds(currentLayout, itemType, candidate)?.let {
                                currentOnSnap()
                                currentOnChange(it)
                            }
                        }
                    },
                    onDragEnd = { startItem = null },
                    onDragCancel = { startItem = null },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(haloColor)
                .padding(2.5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(pillW, pillH)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

@Composable
private fun EditorKeyVisual(
    item: ImeKeyItem,
    isSelected: Boolean,
    keyBgColor: Color,
    maxW: Dp,
    maxH: Dp,
) {
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = tween(150),
        label = "key_border",
    )
    if (item.type == ImeKeyType.MIC) {
        val diameter = (minOf(maxW, maxH) - 10.dp).coerceIn(32.dp, 88.dp)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(16.dp))
                .border(2.dp, borderColor, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(diameter)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_mic),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size((diameter * 0.42f).coerceIn(16.dp, 32.dp)),
                )
            }
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(14.dp))
            .background(keyBgColor)
            .border(2.dp, borderColor, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center,
    ) {
        val tint = MaterialTheme.colorScheme.onSurface
        val iconSize = (minOf(maxW, maxH) * 0.44f).coerceIn(16.dp, 24.dp)
        when (item.type) {
            ImeKeyType.MENU -> Icon(painterResource(R.drawable.ic_ui_menu), null, tint = tint, modifier = Modifier.size(iconSize))
            ImeKeyType.MODEL -> Icon(painterResource(R.drawable.ic_ui_memory), null, tint = tint, modifier = Modifier.size(iconSize))
            ImeKeyType.LANGUAGE -> Icon(painterResource(R.drawable.ic_ui_language), null, tint = tint, modifier = Modifier.size(iconSize))
            ImeKeyType.CLIPBOARD -> Icon(painterResource(R.drawable.ic_ui_clipboard), null, tint = tint, modifier = Modifier.size(iconSize))
            ImeKeyType.HISTORY -> Icon(painterResource(R.drawable.ic_ui_history), null, tint = tint, modifier = Modifier.size(iconSize))
            ImeKeyType.SETTINGS -> Icon(painterResource(R.drawable.ic_settings), null, tint = tint, modifier = Modifier.size(iconSize))
            ImeKeyType.SWITCH -> Icon(painterResource(R.drawable.ic_keyboard), null, tint = tint, modifier = Modifier.size(iconSize))
            ImeKeyType.SPACE -> Icon(painterResource(R.drawable.ic_space), null, tint = tint, modifier = Modifier.size(iconSize))
            ImeKeyType.BACKSPACE -> Icon(painterResource(R.drawable.ic_backspace), null, tint = tint, modifier = Modifier.size(iconSize))
            ImeKeyType.ENTER -> Icon(painterResource(R.drawable.ic_enter), null, tint = tint, modifier = Modifier.size(iconSize))
            ImeKeyType.UNDO -> Icon(painterResource(R.drawable.ic_ui_undo), null, tint = tint, modifier = Modifier.size(iconSize))
            ImeKeyType.COMMA -> Text(",", fontSize = 28.sp, fontWeight = FontWeight.Medium, color = tint)
            ImeKeyType.PERIOD -> Text(".", fontSize = 28.sp, fontWeight = FontWeight.Medium, color = tint)
            ImeKeyType.QUESTION -> Text("?", fontSize = 24.sp, fontWeight = FontWeight.Medium, color = tint)
            ImeKeyType.EXCLAMATION -> Text("!", fontSize = 24.sp, fontWeight = FontWeight.Medium, color = tint)
            ImeKeyType.COLON -> Text(":", fontSize = 28.sp, fontWeight = FontWeight.Medium, color = tint)
            ImeKeyType.SEMICOLON -> Text(";", fontSize = 28.sp, fontWeight = FontWeight.Medium, color = tint)
            ImeKeyType.HYPHEN -> Text("-", fontSize = 28.sp, fontWeight = FontWeight.Medium, color = tint)
            ImeKeyType.QUOTE -> Text("\"", fontSize = 23.sp, fontWeight = FontWeight.Medium, color = tint)
            ImeKeyType.MIC -> Unit
        }
    }
}

private fun keyLabelRes(type: ImeKeyType): Int = when (type) {
    ImeKeyType.MIC -> R.string.layout_key_mic
    ImeKeyType.MENU -> R.string.layout_key_menu
    ImeKeyType.MODEL -> R.string.layout_key_model
    ImeKeyType.LANGUAGE -> R.string.layout_key_language
    ImeKeyType.CLIPBOARD -> R.string.layout_key_clipboard
    ImeKeyType.HISTORY -> R.string.layout_key_history
    ImeKeyType.SETTINGS -> R.string.layout_key_settings
    ImeKeyType.SWITCH -> R.string.layout_key_switch
    ImeKeyType.SPACE -> R.string.layout_key_space
    ImeKeyType.BACKSPACE -> R.string.layout_key_backspace
    ImeKeyType.ENTER -> R.string.layout_key_enter
    ImeKeyType.UNDO -> R.string.layout_key_undo
    ImeKeyType.COMMA -> R.string.layout_key_comma
    ImeKeyType.PERIOD -> R.string.layout_key_period
    ImeKeyType.QUESTION -> R.string.layout_key_question
    ImeKeyType.EXCLAMATION -> R.string.layout_key_exclamation
    ImeKeyType.COLON -> R.string.layout_key_colon
    ImeKeyType.SEMICOLON -> R.string.layout_key_semicolon
    ImeKeyType.HYPHEN -> R.string.layout_key_hyphen
    ImeKeyType.QUOTE -> R.string.layout_key_quote
}
