package com.klei.gallery.ui.timeline

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animate
import androidx.paging.compose.LazyPagingItems
import coil3.compose.AsyncImage
import com.klei.gallery.domain.DateSection
import com.klei.gallery.domain.MediaItem
import com.klei.gallery.ui.theme.KleiTokens
import java.util.Arrays

/** Pinch levels, from most zoomed out to most zoomed in. */
enum class ZoomLevel(val columns: Int, val grouped: Boolean, val label: String) {
    MONTHS(5, true, "Months"),
    COMPACT(5, false, "Compact (5 columns)"),
    STANDARD(3, false, "Standard (3 columns)"),
    LARGE(2, false, "Large (2 columns)"),
}

/** Maps a grid row to a media index, or to -(sectionIndex + 1) when the row is a month header. */
internal fun resolveRow(row: Int, startRows: IntArray, grouped: Boolean): Int {
    if (!grouped || startRows.isEmpty()) return row
    val hit = Arrays.binarySearch(startRows, row)
    if (hit >= 0) return -(hit + 1)
    val headersBefore = -hit - 1
    return row - headersBefore
}

/** Inverse of [resolveRow] for a media index. */
internal fun rowForIndex(index: Int, sections: List<DateSection>, grouped: Boolean): Int {
    if (!grouped || sections.isEmpty()) return index
    val starts = IntArray(sections.size) { sections[it].startIndex }
    val hit = Arrays.binarySearch(starts, index)
    val sectionIndex = (if (hit >= 0) hit else -hit - 2).coerceAtLeast(0)
    return index + sectionIndex + 1
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun TimelineScreen(
    title: String,
    items: LazyPagingItems<MediaItem>,
    sections: List<DateSection>,
    totalCount: Int,
    favoriteIds: Set<Long>,
    level: ZoomLevel,
    onLevelChange: (ZoomLevel) -> Unit,
    forceGrouped: Boolean,
    gridState: LazyGridState,
    bottomPadding: Dp,
    onOpen: (Int) -> Unit,
    selected: Set<Long>,
    onToggleSelect: (MediaItem) -> Unit,
    onClearSelection: () -> Unit,
    selectionActions: @Composable RowScope.() -> Unit,
    onBack: (() -> Unit)?,
    binMode: Boolean,
    sharedScope: SharedTransitionScope,
    visibilityScope: AnimatedVisibilityScope,
) {
    val density = LocalDensity.current
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val statusPx = WindowInsets.statusBars.getTop(density).toFloat()
    val collapsedPx = statusPx + with(density) { 56.dp.toPx() }
    val expandedPx = maxOf(screenHeightPx * 0.30f, collapsedPx + with(density) { 96.dp.toPx() })
    var headerPx by remember { mutableFloatStateOf(expandedPx) }
    val header = headerPx.coerceIn(collapsedPx, expandedPx)

    // One UI reachability: scrolling up collapses the header, pulling down at the top re-expands it.
    val connection = remember(expandedPx, collapsedPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0f && headerPx > collapsedPx) {
                    val next = (headerPx + available.y).coerceAtLeast(collapsedPx)
                    val used = next - headerPx
                    headerPx = next
                    return Offset(0f, used)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f && headerPx < expandedPx) {
                    val next = (headerPx + available.y).coerceAtMost(expandedPx)
                    val used = next - headerPx
                    headerPx = next
                    return Offset(0f, used)
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val target = if (headerPx > (expandedPx + collapsedPx) / 2f) expandedPx else collapsedPx
                animate(headerPx, target) { value, _ -> headerPx = value }
                return Velocity.Zero
            }
        }
    }

    val grouped = level.grouped || forceGrouped
    val startRows = remember(sections) { IntArray(sections.size) { sections[it].startIndex + it } }
    val rowCount = items.itemCount + if (grouped) sections.size else 0
    val currentOnLevel by rememberUpdatedState(onLevelChange)
    val currentLevel by rememberUpdatedState(level)

    Column(Modifier.fillMaxSize().nestedScroll(connection)) {
        TimelineHeader(
            heightPx = header,
            collapsedPx = collapsedPx,
            expandedPx = expandedPx,
            title = title,
            totalCount = totalCount,
            level = level,
            onLevelChange = onLevelChange,
            selectedCount = selected.size,
            onClearSelection = onClearSelection,
            selectionActions = selectionActions,
            onBack = onBack,
        )
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(level.columns),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pinchToChangeLevel { step ->
                    val all = ZoomLevel.entries
                    val next = (currentLevel.ordinal + step).coerceIn(0, all.lastIndex)
                    currentOnLevel(all[next])
                },
            contentPadding = PaddingValues(start = 2.dp, end = 2.dp, bottom = bottomPadding),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(
                count = rowCount,
                key = { row ->
                    val r = resolveRow(row, startRows, grouped)
                    if (r < 0) "h${-r - 1}"
                    else if (r < items.itemCount) (items.peek(r)?.id ?: "p$r")
                    else "x$row"
                },
                span = { row ->
                    if (resolveRow(row, startRows, grouped) < 0) GridItemSpan(maxLineSpan) else GridItemSpan(1)
                },
                contentType = { row -> if (resolveRow(row, startRows, grouped) < 0) "header" else "media" },
            ) { row ->
                val r = resolveRow(row, startRows, grouped)
                if (r < 0) {
                    val section = sections.getOrNull(-r - 1)
                    if (section != null) MonthHeader(section)
                } else if (r < items.itemCount) {
                    val item = items[r]
                    Thumb(
                        item = item,
                        favorite = item != null && item.id in favoriteIds,
                        selecting = selected.isNotEmpty(),
                        isSelected = item != null && item.id in selected,
                        binMode = binMode,
                        onClick = { if (selected.isNotEmpty() && item != null) onToggleSelect(item) else onOpen(r) },
                        onLongClick = { if (item != null) onToggleSelect(item) },
                        sharedScope = sharedScope,
                        visibilityScope = visibilityScope,
                        modifier = Modifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineHeader(
    heightPx: Float,
    collapsedPx: Float,
    expandedPx: Float,
    title: String,
    totalCount: Int,
    level: ZoomLevel,
    onLevelChange: (ZoomLevel) -> Unit,
    selectedCount: Int,
    onClearSelection: () -> Unit,
    selectionActions: @Composable RowScope.() -> Unit,
    onBack: (() -> Unit)?,
) {
    val density = LocalDensity.current
    val fraction = ((heightPx - collapsedPx) / (expandedPx - collapsedPx)).coerceIn(0f, 1f)
    var menuOpen by remember { mutableStateOf(false) }
    val base = MaterialTheme.colorScheme.background
    Box(
        Modifier
            .fillMaxWidth()
            .height(with(density) { heightPx.toDp() })
            .background(KleiTokens.extras.headerScrim.compositeOver(base)),
    ) {
        if (selectedCount > 0) {
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(56.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClearSelection) { Icon(Icons.Filled.Close, contentDescription = "Clear selection") }
                Text("$selectedCount selected", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                selectionActions()
            }
        } else if (onBack != null) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(start = 4.dp),
            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        }
        Row(
            Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .height(56.dp)
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectedCount == 0) Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Outlined.GridView, contentDescription = "Zoom level")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    ZoomLevel.entries.reversed().forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            onClick = {
                                onLevelChange(option)
                                menuOpen = false
                            },
                            trailingIcon = if (option == level) {
                                { Icon(Icons.Filled.Check, contentDescription = null) }
                            } else null,
                        )
                    }
                }
            }
        }
        if (selectedCount == 0) Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = if (onBack != null && fraction < 0.5f) 56.dp else 20.dp, bottom = lerp(14.dp, 18.dp, fraction)),
        ) {
            Text(
                title,
                fontSize = lerp(22.sp, 40.sp, fraction),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                "${"%,d".format(totalCount)} items",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .height(lerp(0.dp, 22.dp, fraction))
                    .alpha(fraction),
            )
        }
    }
}

@Composable
private fun MonthHeader(section: DateSection) {
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 18.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            section.label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f, fill = true),
        )
        Text(
            "${section.count}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalFoundationApi::class)
@Composable
private fun Thumb(
    item: MediaItem?,
    favorite: Boolean,
    selecting: Boolean,
    isSelected: Boolean,
    binMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    sharedScope: SharedTransitionScope,
    visibilityScope: AnimatedVisibilityScope,
    modifier: Modifier,
) {
    Box(
        modifier
            .aspectRatio(1f)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (item != null) Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick) else Modifier),
    ) {
        if (item != null) {
            with(sharedScope) {
                AsyncImage(
                    model = item.uri,
                    contentDescription = item.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .sharedElement(
                            rememberSharedContentState(key = "media-${item.id}"),
                            animatedVisibilityScope = visibilityScope,
                        ),
                )
            }
            if (item.isVideo) {
                Row(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .background(Color(0x99000000), RoundedCornerShape(8.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                    Text(formatDuration(item.durationMs), color = Color.White, fontSize = 11.sp)
                }
            }
            if (binMode && item.isTrashed) {
                Text(
                    "${item.daysUntilPurge()}d",
                    color = Color.White,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(4.dp)
                        .background(Color(0xB3F2545B), RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (isSelected) {
                Box(Modifier.fillMaxSize().background(Color(0x553B6E8C)).border(3.dp, MaterialTheme.colorScheme.primary))
            }
            if (selecting) {
                Icon(
                    if (isSelected) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (isSelected) MaterialTheme.colorScheme.primary else Color.White,
                    modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp),
                )
            }
            if (favorite && !selecting) {
                Icon(
                    Icons.Filled.Favorite,
                    contentDescription = "Favorite",
                    tint = Color.White,
                    modifier = Modifier.align(Alignment.TopStart).padding(5.dp).size(14.dp),
                )
            }
        }
    }
}

internal fun formatDuration(ms: Long): String {
    val total = ms / 1000
    return "%d:%02d".format(total / 60, total % 60)
}

/**
 * Two-finger pinch changes the timeline level. Runs in the Initial pass and consumes only
 * multi-touch events, so one-finger scrolling still reaches the grid untouched.
 */
private fun Modifier.pinchToChangeLevel(onStep: (Int) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var accumulated = 1f
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } >= 2) {
                accumulated *= event.calculateZoom()
                if (accumulated > 1.25f) {
                    onStep(+1)
                    accumulated = 1f
                } else if (accumulated < 0.8f) {
                    onStep(-1)
                    accumulated = 1f
                }
                event.changes.forEach { it.consume() }
            }
        } while (event.changes.any { it.pressed })
    }
}
