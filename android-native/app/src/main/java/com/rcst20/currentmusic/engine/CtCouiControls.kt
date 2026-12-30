package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.flow.first
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.suqi8.coui.kmp.basic.ChipTabDefaults
import io.github.suqi8.coui.kmp.basic.ChipTabMaterialType
import io.github.suqi8.coui.kmp.basic.ChipTabRow
import io.github.suqi8.coui.kmp.basic.CircularProgressIndicator as CouiCircularProgress
import io.github.suqi8.coui.kmp.basic.LinearProgressIndicator as CouiLinearProgress
import io.github.suqi8.coui.kmp.basic.ProgressIndicatorDefaults
import io.github.suqi8.coui.kmp.basic.SegmentButton
import io.github.suqi8.coui.kmp.basic.SegmentButtonDefaults
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode
import io.github.suqi8.coui.kmp.theme.ThemeController

/** 非有限值不进入 COUI Canvas；无真实进度的任务由 null 单独表示。 */
internal fun ctSafeProgress(value: Float): Float =
    if (value.isFinite()) value.coerceIn(0f, 1f) else 0f

/** 只按真实业务 ID 查找，不维护第二份选中索引，也不虚构默认选中项。 */
internal fun ctChoiceIndex(ids: List<String>, selected: String): Int = ids.indexOf(selected)

/** 仅为指定 COUI 控件提供深浅色环境，不替换外部 Material 3 主题。 */
@Composable
private fun CtCouiComponentTheme(content: @Composable () -> Unit) {
    val dark = CtTheme.colorScheme.dark
    val controller = remember(dark) {
        ThemeController(colorSchemeMode = if (dark) ColorSchemeMode.Dark else ColorSchemeMode.Light)
    }
    COUITheme(controller = controller, content = content)
}

/** 官方圆形加载使用独立帧时钟，后台/系统关闭动画时必须移出动画分支。 */
@Composable
private fun ctLoadingMotionAllowed(): Boolean {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by lifecycle.currentStateFlow.collectAsState()
    val systemReduced = rememberReducedMotion()
    return state.isAtLeast(Lifecycle.State.STARTED) && !LocalReducedMotion.current && !systemReduced
}

@Composable
internal fun CtCouiLinearProgress(
    progress: Float?,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    height: Dp = ProgressIndicatorDefaults.DefaultLinearProgressIndicatorHeight,
    enabled: Boolean = true,
) {
    val theme = MaterialTheme.colorScheme
    val colors = ProgressIndicatorDefaults.progressIndicatorColors(
        foregroundColor = color,
        backgroundColor = trackColor,
        disabledForegroundColor = theme.onSurface.copy(alpha = .38f),
        disabledBackgroundColor = theme.onSurface.copy(alpha = .12f),
    )
    // 海报与播放器缓冲的真实进度直接交给官方裁剪轨道，不为每张海报创建动画。
    if (progress != null) {
        CouiLinearProgress(modifier = modifier, progress = ctSafeProgress(progress),
            enabled = enabled, colors = colors, height = height)
    } else if (enabled && ctLoadingMotionAllowed()) {
        CouiLinearProgress(modifier = modifier, progress = null, colors = colors, height = height)
    } else {
        // 静态轨道仅占据原布局空间；无障碍仍明确为不确定进度，而非伪造百分比。
        Box(modifier.fillMaxWidth().height(height).clearAndSetSemantics {
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        }) {
            CouiLinearProgress(progress = 0f, enabled = enabled, colors = colors, height = height)
        }
    }
}

@Composable
internal fun CtCouiCircularLoading(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    size: Dp = ProgressIndicatorDefaults.DefaultLoadingViewSize,
) {
    val theme = MaterialTheme.colorScheme
    val colors = ProgressIndicatorDefaults.loadingViewColors(
        foregroundColor = color,
        backgroundColor = if (color == Color.White) Color.White.copy(alpha = .24f)
            else theme.secondaryContainer,
        disabledForegroundColor = theme.onSurface.copy(alpha = .38f),
    )
    val stroke = if (size >= ProgressIndicatorDefaults.LargeLoadingViewSize)
        ProgressIndicatorDefaults.LargeLoadingViewStrokeWidth
    else ProgressIndicatorDefaults.DefaultLoadingViewStrokeWidth
    if (ctLoadingMotionAllowed()) {
        CouiCircularProgress(modifier = modifier, colors = colors, size = size, strokeWidth = stroke)
    } else {
        Box(modifier.size(size).clearAndSetSemantics {
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        }, contentAlignment = Alignment.Center) {
            Text("…", color = color, style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** 官方横向滚动、12dp 边缘渐隐及按压反馈；顶栏已模糊，不再逐个胶囊采集背景。 */
@Composable
internal fun CtCouiChipTabs(
    options: Map<String, String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val entries = options.entries.toList()
    val ids = entries.map { it.key }
    val theme = MaterialTheme.colorScheme
    CtCouiComponentTheme {
        val scrollState = rememberScrollState()
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val labelStyle = ChipTabDefaults.textStyle()
        val labels = entries.map { it.value }
        val index = ctChoiceIndex(ids, selected)
        val labelTooWide = remember(labels, labelStyle, density, measurer) {
            val limit = with(density) { ChipTabDefaults.TextMaxWidth.roundToPx() }
            labels.any { label ->
                measurer.measure(AnnotatedString(label), style = labelStyle,
                    maxLines = 1, softWrap = false).size.width > limit
            }
        }
        val widths = remember(labels, labelStyle, density, measurer) {
            with(density) {
                val limit = ChipTabDefaults.TextMaxWidth.roundToPx()
                val minWidth = ChipTabDefaults.MinWidth.roundToPx()
                val inside = 12.dp.roundToPx() * 2
                labels.map { label ->
                    val textWidth = measurer.measure(
                        AnnotatedString(label), style = labelStyle,
                        maxLines = 1, softWrap = false,
                        constraints = Constraints(maxWidth = limit),
                    ).size.width
                    maxOf(minWidth, textWidth + inside)
                }
            }
        }
        if (labelTooWide) {
            // 官方标签正文上限 200dp；极长文本/放大字体改用现有 M3 单选菜单，
            // 避免用户只能看到截断的分类名称。
            Box(modifier.fillMaxWidth().padding(horizontal = ChipTabDefaults.RowHorizontalPadding)) {
                CtChoiceMenu("选择分类", options, selected, change = {
                    if (it != selected) onSelect(it)
                })
            }
            return@CtCouiComponentTheme
        }
        // 官方 Row 只在点击时修正边缘截断。对于恢复/外部更新的 ID，
        // 按官方文字宽度和布局常量计算目标；不在普通重组或手动滚动时重置位置。
        LaunchedEffect(selected, ids, widths) {
            if (index < 0) return@LaunchedEffect
            withFrameNanos { }
            snapshotFlow { scrollState.maxValue }.first { it != Int.MAX_VALUE }
            val viewport = scrollState.viewportSize
            if (viewport <= 0 || scrollState.isScrollInProgress) return@LaunchedEffect
            val inset = with(density) { ChipTabDefaults.RowHorizontalPadding.roundToPx() }
            val spacing = with(density) { ChipTabDefaults.ItemSpacing.roundToPx() }
            val fade = with(density) { ChipTabDefaults.FadingEdgeLength.roundToPx() }
            val start = inset + widths.take(index).sum() + spacing * index
            val end = start + widths[index]
            val current = scrollState.value
            val max = scrollState.maxValue
            val safeStart = current + if (current > 0) inset + fade else 0
            val safeEnd = current + viewport - if (current < max) inset + fade else 0
            val target = when {
                start < safeStart -> start - inset - fade
                end > safeEnd -> end - viewport + inset + fade
                else -> current
            }.coerceIn(0, max)
            if (target != current) scrollState.scrollTo(target)
        }
        // NoBlur + materialEffect=false：采用 M3 色值的官方普通胶囊，不叠加材质/Shader。
        val colors = ChipTabDefaults.chipTabColors(
            containerColor = theme.surfaceContainer.copy(alpha = .78f),
            selectedContainerColor = theme.secondaryContainer,
            selectedHighlightColor = Color.Transparent,
            selectedStrokeColor = theme.outlineVariant.copy(alpha = .55f),
            contentColor = theme.onSurface,
            disabledContentColor = theme.onSurface.copy(alpha = .38f),
        )
        // 官方 Row 的垂直外边距为 8dp；默认胶囊 32dp，整体 48dp。
        ChipTabRow(
            tabs = labels,
            selectedTabIndex = index,
            onTabSelected = { index ->
                ids.getOrNull(index)?.takeIf { it != selected }?.let(onSelect)
            },
            modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
            colors = colors,
            materialType = ChipTabMaterialType.NoBlur,
            materialEffect = false,
            horizontalPadding = ChipTabDefaults.RowHorizontalPadding,
            itemSpacing = ChipTabDefaults.ItemSpacing,
            scrollState = scrollState,
        )
    }
}

/** 少量固定互斥选项采用官方滑块；窄屏/大字体保留 M3 单选行以免文字互相挤压。 */
@Composable
internal fun CtCouiSegments(
    options: Map<String, String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val entries = options.entries.toList()
    val ids = entries.map { it.key }
    val index = ctChoiceIndex(ids, selected)
    val theme = MaterialTheme.colorScheme
    val fontScale = LocalDensity.current.fontScale
    val systemReduced = rememberReducedMotion()
    val reduced = LocalReducedMotion.current || systemReduced
    BoxWithConstraints(modifier) {
        if (index < 0 || entries.size < 2 || entries.size > 4 ||
            maxWidth < (entries.size * 88).dp || fontScale > 1.3f) {
            Column(Modifier.fillMaxWidth()) {
                entries.forEach { entry ->
                    CtRadioOptionRow(entry.value, entry.key == selected, {
                        if (entry.key != selected) onSelect(entry.key)
                    })
                }
            }
        } else {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                CtCouiComponentTheme {
                    SegmentButton(
                        items = entries.map { it.value },
                        selectedIndex = index,
                        onSelectedIndexChange = { next ->
                            ids.getOrNull(next)?.takeIf { it != selected }?.let(onSelect)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        materialEffect = false,
                        responsiveWidthEnabled = false,
                        dragAnimationEnabled = !reduced,
                        hapticFeedbackEnabled = !reduced,
                        height = SegmentButtonDefaults.Height,
                        padding = SegmentButtonDefaults.Padding,
                        colors = SegmentButtonDefaults.segmentButtonColors(
                            backgroundColor = theme.surfaceContainerHighest,
                            indicatorColor = theme.secondaryContainer,
                            selectedTextColor = theme.onSecondaryContainer,
                            unselectedTextColor = theme.onSurface,
                        ),
                        textStyle = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}


// The library InputField clears its text when collapsed. Keep it in edit mode after the
// first focus so a submitted query remains visible; the IME is dismissed independently.
@Composable
internal fun CtCouiSearchBar(
    value: String, onValueChange: (String) -> Unit, placeholder: String,
    onSubmit: () -> Unit, onClear: () -> Unit, modifier: Modifier = Modifier
) {
    var editing by remember { mutableStateOf(false) }
    CtCouiComponentTheme {
        io.github.suqi8.coui.kmp.basic.InputField(
            query = value, onQueryChange = { if (it.isEmpty()) onClear() else onValueChange(it) },
            onSearch = { onSubmit() }, expanded = editing,
            onExpandedChange = { if (it) editing = true }, label = placeholder,
            modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
            material = false,
            innerSecondaryButton = {
                IconButton(onClick = onSubmit, modifier = Modifier.size(36.dp)) {
                    Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_search), "搜索")
                }
            }
        )
    }
}

@Composable
internal fun CtCouiHeaderChip(label: String, selected: Boolean, expand: Boolean = false, onClick: () -> Unit) {
    val theme = MaterialTheme.colorScheme
    CtCouiComponentTheme {
        io.github.suqi8.coui.kmp.basic.ChipTab(
            selected = selected, onClick = onClick, label = label,
            minHeight = 40.dp, materialEffect = false, materialType = ChipTabMaterialType.NoBlur,
            colors = ChipTabDefaults.chipTabColors(
                containerColor = theme.surfaceContainer,
                selectedContainerColor = theme.secondaryContainer,
                selectedHighlightColor = Color.Transparent,
                selectedStrokeColor = theme.outlineVariant,
                contentColor = theme.onSurface,
                disabledContentColor = theme.onSurface.copy(alpha = .38f)
            ),
            icon = if (expand) ({
                Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_chevron_down), null, Modifier.size(16.dp))
            }) else null
        )
    }
}
