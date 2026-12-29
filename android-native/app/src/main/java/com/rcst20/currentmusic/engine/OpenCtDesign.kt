package com.rcst20.currentmusic.engine

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import org.json.JSONObject

internal object CtDimens {
    val Page = 16.dp
    val Section = 24.dp
    val Gap = 12.dp
    val CardRadius = 24.dp
    val PosterRadius = 14.dp
    val HeroRadius = 16.dp
    val PosterWidth = 132.dp
    val EpisodeHeight = 46.dp
}

@Composable
internal fun ctRatingColor(dark: Boolean): Color = CtTheme.colorScheme.tertiary

internal enum class CtStatusTone { OK, WARN, ERROR, NEUTRAL }

@Composable
internal fun CtStatusBadge(label: String, tone: CtStatusTone, modifier: Modifier = Modifier) {
    val colors = CtTheme.colorScheme
    val (bg, fg) = when (tone) {
        CtStatusTone.OK -> colors.secondaryContainer to colors.onSecondaryContainer
        CtStatusTone.WARN -> colors.tertiaryContainer to colors.onTertiaryContainer
        CtStatusTone.ERROR -> colors.errorContainer to colors.onErrorContainer
        CtStatusTone.NEUTRAL -> colors.surfaceContainerHigh to colors.onSurfaceVariant
    }
    Surface(modifier = modifier, shape = CtTheme.shapes.small, color = bg, contentColor = fg) {
        Text(label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = CtTheme.typography.labelMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Material 3 card surfaces. */ 
@Composable
internal fun CtSurfaceCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Shape = CtTheme.shapes.large,
    elevated: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = CardDefaults.cardColors(containerColor = if (elevated) CtTheme.colorScheme.surfaceContainerHigh else CtTheme.colorScheme.surfaceContainerLow)
    if (onClick != null) Card(onClick = onClick, modifier = modifier, shape = shape, colors = colors, content = content)
    else Card(modifier = modifier, shape = shape, colors = colors, content = content)
}

@Composable
internal fun CtEmptyState(
    icon: Int,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    CtSurfaceCard(modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(shape = CircleShape, color = CtTheme.colorScheme.secondaryContainer) {
                Icon(
                    painterResource(icon), null,
                    Modifier.padding(14.dp).size(26.dp),
                    tint = CtTheme.colorScheme.onSecondaryContainer
                )
            }
            Text(title, style = CtTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            if (description.isNotBlank()) {
                Text(
                    description,
                    style = CtTheme.typography.bodySmall,
                    color = CtTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            if (actionLabel != null && onAction != null) {
                FilledTonalButton(onClick = onAction, modifier = Modifier.padding(top = 4.dp), shape = CircleShape) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
internal fun CtSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CtTheme.colorScheme
    CtTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = placeholder,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, Modifier.size(19.dp), tint = colors.onSurfaceVariant) },
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (value.isNotEmpty()) {
                    IconButton(onClick = onClear) {
                        Icon(painterResource(R.drawable.ic_clear), "清空", Modifier.size(18.dp))
                    }
                }
                IconButton(onClick = onSubmit) {
                    Icon(painterResource(R.drawable.ic_search), "搜索", Modifier.size(19.dp), tint = colors.primary)
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() })
    )
}

/** Three posters on a normal phone; larger type automatically receives wider cells. */
@Composable
internal fun ctPosterColumns(width: androidx.compose.ui.unit.Dp): Int {
    val scale = LocalDensity.current.fontScale
    return when {
        width < 340.dp || scale > 1.35f -> if (width >= 600.dp) 3 else 2
        width < 600.dp -> 3
        width < 840.dp -> 4
        else -> 5
    }
}

@Composable
internal fun CtTopBar(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    leading: @Composable RowScope.() -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), "返回") }
        }
        leading()
        Spacer(Modifier.weight(1f))
        actions()
    }
}

@Composable
internal fun CtSectionHeader(title: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = CtTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
internal fun CtExpandableText(text: String, collapsedLines: Int = 4) {
    val reduced = LocalReducedMotion.current
    var expanded by remember(text) { mutableStateOf(false) }
    var canExpand by remember(text) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().animateContentSize(animationSpec = EngineMotion.microSpring(reduced))) {
        Text(
            text,
            style = CtTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 25.sp),
            color = CtTheme.colorScheme.onSurfaceVariant,
            maxLines = if (expanded) Int.MAX_VALUE else collapsedLines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) canExpand = it.hasVisualOverflow }
        )
        if (canExpand || expanded) {
            TextButton(
                onClick = { expanded = !expanded },
                modifier = Modifier.engineFocusRing(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
            ) {
                Text(if (expanded) "收起" else "展开", style = CtTheme.typography.labelLarge)
            }
        }
    }
}

/** Material 3 film poster card with progress and metadata. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CtPosterCard(
    video: CtVideo,
    click: () -> Unit,
    modifier: Modifier = Modifier,
    progress: JSONObject? = null,
    showSource: Boolean = true,
    rank: Int? = null,
    sourceCount: Int? = null,
    showQualities: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    topEndOverlay: (@Composable BoxScope.() -> Unit)? = null
) {
    val meta = if (showSource && video.sourceName.isNotBlank()) ctSourceLabel(video.sourceName)
    else video.meta.replace(Regex("评分[ ]*[0-9]+(?:[.][0-9]+)?"), "").trim(' ', '·')
    val interaction = remember { MutableInteractionSource() }
    val clickModifier = if (onLongClick != null) {
        Modifier.combinedClickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), onClick = click, onLongClick = onLongClick)
    } else Modifier.clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), onClick = click)
    val posterShape = androidx.compose.foundation.shape.RoundedCornerShape(CtDimens.PosterRadius)
    Card(
        modifier = modifier.engineFocusRing(posterShape).clip(posterShape).then(clickModifier),
        shape = CtTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = CtTheme.colorScheme.surfaceContainerLow)
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                
                .clip(posterShape)
                .background(CtTheme.colorScheme.surfaceContainerLow)

        ) {
            Icon(
                painterResource(R.drawable.ic_tv), null,
                Modifier.align(Alignment.Center).size(28.dp),
                tint = CtTheme.colorScheme.onSurfaceVariant.copy(alpha = .36f)
            )
            AsyncImage(OpenCtApi.image(video.cover), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            val badge = rank?.let { "#$it" } ?: progress?.let { "第 ${it.optInt("index") + 1} 集" }
            badge?.let {
                val scheme = CtTheme.colorScheme
                val (badgeBg, badgeFg) = if (rank == 1) scheme.tertiaryContainer to scheme.onTertiaryContainer
                    else scheme.secondaryContainer to scheme.onSecondaryContainer
                Surface(
                    color = badgeBg, contentColor = badgeFg, shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(3.dp)
                ) {
                    Text(
                        it,
                        style = CtTheme.typography.labelSmall,
                        fontWeight = if (rank != null && rank <= 3) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 3.dp, vertical = 3.dp)
                            .then(if (LocalReducedMotion.current) Modifier else Modifier.basicMarquee(iterations = Int.MAX_VALUE)),
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            topEndOverlay?.invoke(this)
            if (progress != null && progress.optLong("duration") > 0) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(20.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .62f))))
                )
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { (progress.optDouble("position") / progress.optDouble("duration")).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                    color = CtTheme.colorScheme.primary, trackColor = Color.White.copy(alpha = .22f)
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                video.title,
                style = CtTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth().then(if (LocalReducedMotion.current) Modifier else Modifier.basicMarquee(iterations = Int.MAX_VALUE)),
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis
            )
            if (sourceCount != null) Text(
                if (sourceCount > 1) "$sourceCount 个来源" else ctSourceLabel(video.sourceName),
                style = CtTheme.typography.labelSmall, color = CtTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth().then(if (LocalReducedMotion.current) Modifier else Modifier.basicMarquee(iterations = Int.MAX_VALUE)),
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis
            )
            CtRatingBadge(video, compact = true)
            if (showQualities) CtMediaBadges(video.videoQuality, video.audioQuality, compact = true)
            if (meta.isNotBlank()) Text(
                meta,
                style = CtTheme.typography.labelSmall,
                color = CtTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().then(if (LocalReducedMotion.current) Modifier else Modifier.basicMarquee(iterations = Int.MAX_VALUE)),
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Ratings retain their provenance; a generic source score is never renamed to Douban. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CtRatingBadge(video: CtVideo, compact: Boolean = false) {
    if (ctRatingValue(video.rating).isBlank()) return
    val dark = CtTheme.colorScheme.background.luminance() < .5f
    Text(
        "★ ${video.ratingSource} ${video.rating}",
        style = CtTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = ctRatingColor(dark),
        modifier = if (compact) Modifier.fillMaxWidth().then(if (LocalReducedMotion.current) Modifier else Modifier.basicMarquee(iterations = Int.MAX_VALUE)) else Modifier,
        maxLines = if (compact) 1 else Int.MAX_VALUE, softWrap = !compact, overflow = TextOverflow.Ellipsis
    )
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun CtMediaBadges(video: String, audio: String, actual: Boolean = false, compact: Boolean = false) {
    val labels = listOfNotNull(
        ctKnownLabel(video).takeIf(String::isNotBlank)?.let { "${if (actual) "画质" else "片源画质"} $it" },
        ctKnownLabel(audio).takeIf(String::isNotBlank)?.let { "音频 $it" }
    )
    if (labels.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEach { label ->
            Surface(
                color = CtTheme.colorScheme.surfaceContainerHigh,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
            ) {
                Text(
                    label, style = CtTheme.typography.labelSmall, maxLines = if (compact) 1 else 2,
                    softWrap = !compact, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = if (compact) 3.dp else 8.dp, vertical = 4.dp)
                        .then(if (compact && !LocalReducedMotion.current) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier)
                )
            }
        }
    }
}

@Composable
internal fun CtPosterSkeleton(modifier: Modifier = Modifier) {
    // Calm tonal placeholder keeps the viewport free of multi-card shimmer flicker.
    val fill = CtTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f)
    Column(modifier) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(CtDimens.PosterRadius))
                .background(fill)
        )
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth(.82f).height(12.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).background(fill))
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth(.55f).height(10.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(5.dp)).background(fill))
    }
}

@Composable
internal fun CtEpisodeCell(
    index: Int, count: Int, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier
) {
    FilterChip(
        selected = selected, onClick = onClick, modifier = modifier.heightIn(min = 48.dp).semantics {
            contentDescription = if (count == 1) "播放正片" else "播放第 ${index + 1} 集"
        },
        label = { Text(if (count == 1) "正片" else (index + 1).toString().padStart(2, '0'), maxLines = 1) },
        leadingIcon = if (selected) ({ Icon(painterResource(R.drawable.ic_play), null, Modifier.size(FilterChipDefaults.IconSize)) }) else null
    )
}

@Composable
internal fun CtEpisodeGrid(count: Int, selected: Int, columns: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (0 until count).chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { index ->
                    CtEpisodeCell(index, count, index == selected, { onSelect(index) }, Modifier.weight(1f))
                }
                repeat((columns - row.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
internal fun CtEpisodeSheet(
    title: String, count: Int, selected: Int, onSelect: (Int) -> Unit, onDismiss: () -> Unit
) {
    CtModalSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = CtTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("共 $count 集", style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(14.dp))
            val grid = rememberLazyGridState(initialFirstVisibleItemIndex = selected.coerceIn(0, (count - 1).coerceAtLeast(0)))
            LazyVerticalGrid(
                columns = GridCells.Adaptive(76.dp), state = grid,
                modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(count, key = { it }) { index ->
                    CtEpisodeCell(index, count, index == selected, { onSelect(index) }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** A single-row, horizontally scrolling filter strip that never stacks multiple chip rows. */
@Composable
internal fun CtChipStrip(
    options: Map<String, String>, value: String, change: (String) -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    if (trailing == null) {
        CtCouiChipTabs(options, value, change)
    } else {
        // 下拉筛选保留原 Material 3 菜单；窄屏让菜单独占一行，不遮挡分类胶囊。
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 360.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) {
                Column {
                    CtCouiChipTabs(options, value, change)
                    Box(Modifier.padding(horizontal = CtDimens.Page)) { trailing() }
                }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CtCouiChipTabs(options, value, change, Modifier.weight(1f))
                    Box(Modifier.widthIn(max = 160.dp).padding(end = CtDimens.Page)) { trailing() }
                }
            }
        }
    }
}
