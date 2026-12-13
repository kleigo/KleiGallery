package com.klei.gallery.ui.viewer

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.graphics.Color as AndroidColor
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColor
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Button
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.IntOffset as UiIntOffset
import com.klei.gallery.data.LabFlags
import com.klei.gallery.data.tools.ExifInfo
import com.klei.gallery.data.tools.MediaTools
import com.klei.gallery.data.tools.OcrResult
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.paging.compose.LazyPagingItems
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size as CoilSize
import com.klei.gallery.domain.MediaItem
import com.klei.gallery.ui.theme.IceSecondary
import com.klei.gallery.ui.theme.KleiTokens
import com.klei.gallery.ui.theme.LightboxBlack
import com.klei.gallery.ui.timeline.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val ACTION_BAR_HEIGHT = 64.dp
private val SPEEDS = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
private const val FILMSTRIP_FRAMES = 10

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ViewerScreen(
    items: LazyPagingItems<MediaItem>,
    startIndex: Int,
    favoriteIds: Set<Long>,
    onClose: (Int) -> Unit,
    onSetFavorite: (MediaItem, Boolean) -> Unit,
    onTrashRequest: (MediaItem) -> IntentSender,
    labs: LabFlags,
    onRecognize: suspend (MediaItem) -> OcrResult?,
    onLoadExif: suspend (MediaItem) -> ExifInfo,
    onCleanShare: suspend (MediaItem) -> Uri,
    onEdit: (MediaItem) -> Unit,
    onSlideshow: (Int) -> Unit,
    onAddToAlbum: (MediaItem) -> Unit,
    sharedScope: SharedTransitionScope,
    visibilityScope: AnimatedVisibilityScope,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menuOpen by remember { mutableStateOf(false) }
    var infoFor by remember { mutableStateOf<MediaItem?>(null) }
    val pagerState = rememberPagerState(initialPage = startIndex.coerceAtLeast(0)) { items.itemCount }
    var hudVisible by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }

    // The canvas fades from the blue-tinted app background to pure black so media never gets a colour cast.
    val canvas by with(visibilityScope) {
        transition.animateColor(label = "lightbox") { state ->
            if (state == EnterExitState.Visible) LightboxBlack else MaterialTheme.colorScheme.background
        }
    }

    BackHandler { onClose(pagerState.currentPage) }
    LaunchedEffect(pagerState.currentPage) { zoomed = false }

    // Light status/navigation bar icons would vanish against black, so force them light while the viewer is open.
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val prevStatus = controller?.isAppearanceLightStatusBars
        val prevNav = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            if (controller != null && prevStatus != null) controller.isAppearanceLightStatusBars = prevStatus
            if (controller != null && prevNav != null) controller.isAppearanceLightNavigationBars = prevNav
        }
    }

    val trashLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { }
    val current = if (items.itemCount > 0) {
        items.peek(pagerState.currentPage.coerceAtMost(items.itemCount - 1))
    } else null
    val density = LocalDensity.current
    val bottomInset = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    val controlsBottom = ACTION_BAR_HEIGHT + bottomInset

    Box(Modifier.fillMaxSize().background(canvas)) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = !zoomed,
            beyondViewportPageCount = 1,
            key = { page -> items.peek(page)?.id ?: "p$page" },
        ) { page ->
            val item = items[page]
            if (item == null) {
                Box(Modifier.fillMaxSize())
            } else if (item.isVideo) {
                VideoPage(
                    item = item,
                    isCurrent = pagerState.currentPage == page,
                    hudVisible = hudVisible,
                    controlsBottom = controlsBottom,
                    filmstrip = labs.filmstrip,
                    sharedScope = sharedScope,
                    visibilityScope = visibilityScope,
                    onTap = { hudVisible = !hudVisible },
                )
            } else {
                PhotoPage(
                    item = item,
                    isCurrent = pagerState.currentPage == page,
                    hudVisible = hudVisible,
                    controlsBottom = controlsBottom,
                    onRecognize = onRecognize,
                    sharedScope = sharedScope,
                    visibilityScope = visibilityScope,
                    onZoomed = { zoomed = it },
                    onTap = { hudVisible = !hudVisible },
                )
            }
        }

        AnimatedVisibility(
            visible = hudVisible,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(KleiTokens.extras.hudScrim)
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { onClose(pagerState.currentPage) }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = KleiTokens.extras.onHud)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        current?.let { formatDate(it.dateTaken) } ?: "",
                        color = KleiTokens.extras.onHud,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        current?.displayName ?: "",
                        color = KleiTokens.extras.onHud.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                    )
                }
                Text(
                    "${pagerState.currentPage + 1} / ${items.itemCount}",
                    color = KleiTokens.extras.onHud.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(end = 4.dp),
                )
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = KleiTokens.extras.onHud)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Details") }, onClick = { menuOpen = false; infoFor = current })
                        if (current != null && !current.isVideo) {
                            DropdownMenuItem(text = { Text("Edit") }, onClick = { menuOpen = false; onEdit(current) })
                            DropdownMenuItem(text = { Text("Share without location") }, onClick = {
                                menuOpen = false
                                scope.launch {
                                    runCatching { onCleanShare(current) }.onSuccess { uri ->
                                        val send = Intent(Intent.ACTION_SEND).apply {
                                            type = current.mimeType
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(send, "Share"))
                                    }
                                }
                            })
                        }
                        DropdownMenuItem(text = { Text("Add to album") }, onClick = { menuOpen = false; current?.let(onAddToAlbum) })
                        DropdownMenuItem(text = { Text("Slideshow") }, onClick = { menuOpen = false; onSlideshow(pagerState.currentPage) })
                    }
                }
            }
        }

        if (labs.techOverlay && current != null) {
            val quick by produceState<ExifInfo?>(null, current.id) { value = runCatching { onLoadExif(current) }.getOrNull() }
            Text(
                (listOf("${current.width} x ${current.height}", MediaTools.formatSize(current.size), current.mimeType) +
                    (quick?.rows?.filter { it.first in setOf("Camera", "ISO", "Shutter", "Aperture", "Focal length") }?.map { "${it.first} ${it.second}" } ?: emptyList()))
                    .joinToString("  |  "),
                color = KleiTokens.extras.onHud,
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(top = 64.dp, start = 12.dp, end = 12.dp)
                    .background(KleiTokens.extras.hudScrim, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }

        infoFor?.let { target ->
            DetailsSheet(
                item = target,
                onLoadExif = onLoadExif,
                onCleanShare = onCleanShare,
                onDismiss = { infoFor = null },
            )
        }

        AnimatedVisibility(
            visible = hudVisible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            val isFavorite = current != null && current.id in favoriteIds
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(KleiTokens.extras.hudScrim)
                    .navigationBarsPadding()
                    .height(ACTION_BAR_HEIGHT),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { current?.let { onSetFavorite(it, !isFavorite) } }) {
                    Icon(
                        if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (isFavorite) IceSecondary else KleiTokens.extras.onHud,
                    )
                }
                IconButton(onClick = { current?.let { shareItem(context, it) } }) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share", tint = KleiTokens.extras.onHud)
                }
                IconButton(onClick = {
                    current?.let { trashLauncher.launch(IntentSenderRequest.Builder(onTrashRequest(it)).build()) }
                }) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Move to recycle bin", tint = KleiTokens.extras.onHud)
                }
            }
        }
    }
}

private fun formatDate(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("EEE, MMM d, yyyy  h:mm a"))

private fun shareItem(context: Context, item: MediaItem) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = item.mimeType.ifEmpty { if (item.isVideo) "video/*" else "image/*" }
        putExtra(Intent.EXTRA_STREAM, item.uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Share"))
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun PhotoPage(
    item: MediaItem,
    isCurrent: Boolean,
    hudVisible: Boolean,
    controlsBottom: Dp,
    onRecognize: suspend (MediaItem) -> OcrResult?,
    sharedScope: SharedTransitionScope,
    visibilityScope: AnimatedVisibilityScope,
    onZoomed: (Boolean) -> Unit,
    onTap: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val request = remember(item.uri) {
        ImageRequest.Builder(context).data(item.uri).size(CoilSize(2400, 2400)).build()
    }
    val ocr by produceState<OcrResult?>(null, item.id, isCurrent) {
        value = if (isCurrent) onRecognize(item) else null
    }
    var textMode by remember(item.id) { mutableStateOf(false) }
    val selectedLines = remember(item.id) { mutableStateListOf<Int>() }

    Box(Modifier.fillMaxSize()) {
        ZoomableBox(onZoomed = onZoomed, onTap = onTap) {
            with(sharedScope) {
                AsyncImage(
                    model = request,
                    contentDescription = item.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .sharedElement(
                            rememberSharedContentState(key = "media-${item.id}"),
                            animatedVisibilityScope = visibilityScope,
                        ),
                )
            }
            val result = ocr
            if (textMode && result != null) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val boxW = maxWidth
                    val boxH = maxHeight
                    val fitW = if (result.aspect > boxW / boxH) boxW else boxH * result.aspect
                    val fitH = if (result.aspect > boxW / boxH) boxW / result.aspect else boxH
                    val left = (boxW - fitW) / 2
                    val top = (boxH - fitH) / 2
                    result.lines.forEachIndexed { index, line ->
                        val picked = index in selectedLines
                        Box(
                            Modifier
                                .offset(left + fitW * line.left, top + fitH * line.top)
                                .size(fitW * (line.right - line.left), fitH * (line.bottom - line.top))
                                .clip(RoundedCornerShape(4.dp))
                                .background(IceSecondary.copy(alpha = if (picked) 0.55f else 0.28f))
                                .border(1.5.dp, IceSecondary, RoundedCornerShape(4.dp))
                                .clickable { if (picked) selectedLines.remove(index) else selectedLines.add(index) },
                        )
                    }
                }
            }
        }

        val result = ocr
        if (isCurrent && result != null) {
            androidx.compose.animation.AnimatedVisibility(
                visible = hudVisible,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = controlsBottom + 12.dp),
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(if (textMode) IceSecondary else KleiTokens.extras.hudScrim)
                            .border(1.5.dp, IceSecondary, RoundedCornerShape(22.dp))
                            .clickable { textMode = !textMode; selectedLines.clear() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("T", color = if (textMode) Color(0xFF0A121A) else IceSecondary, fontSize = 20.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    }
                    if (textMode) {
                        fun chosen(): String =
                            if (selectedLines.isEmpty()) result.fullText
                            else selectedLines.sorted().joinToString("\n") { result.lines[it].text }
                        PillAction("Copy") { clipboard.setText(AnnotatedString(chosen())) }
                        PillAction("Share") {
                            val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, chosen()) }
                            context.startActivity(Intent.createChooser(send, "Share text"))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PillAction(label: String, onClick: () -> Unit) {
    Text(
        label,
        color = Color(0xFF0A121A),
        fontSize = 13.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(IceSecondary)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailsSheet(
    item: MediaItem,
    onLoadExif: suspend (MediaItem) -> ExifInfo,
    onCleanShare: suspend (MediaItem) -> Uri,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val info by produceState<ExifInfo?>(null, item.id) { value = runCatching { onLoadExif(item) }.getOrNull() }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Details", style = MaterialTheme.typography.titleLarge)
            val rows = info?.rows ?: emptyList()
            if (rows.isEmpty()) Text("Reading metadata...", color = MaterialTheme.colorScheme.onSurfaceVariant)
            rows.forEach { (k, v) ->
                Row(Modifier.fillMaxWidth()) {
                    Text(k, Modifier.weight(0.35f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    Text(v, Modifier.weight(0.65f), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (!item.isVideo) {
                Button(
                    onClick = {
                        scope.launch {
                            runCatching { onCleanShare(item) }.onSuccess { uri ->
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = item.mimeType
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(send, "Share"))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Share without location or EXIF") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Pinch to zoom up to 5x, drag to pan while zoomed, double tap to toggle 2.5x. One finger at 1x falls through to the pager. */
@Composable
private fun ZoomableBox(
    onZoomed: (Boolean) -> Unit,
    onTap: () -> Unit,
    content: @Composable () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        if (scale > 1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                        onZoomed(scale > 1f)
                    },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val multiTouch = event.changes.count { it.pressed } >= 2
                        if (multiTouch || scale > 1f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val newScale = (scale * zoom).coerceIn(1f, 5f)
                            val maxX = boxSize.width * (newScale - 1f) / 2f
                            val maxY = boxSize.height * (newScale - 1f) / 2f
                            offset = if (newScale <= 1f) Offset.Zero else Offset(
                                (offset.x + pan.x).coerceIn(-maxX, maxX),
                                (offset.y + pan.y).coerceIn(-maxY, maxY),
                            )
                            scale = newScale
                            onZoomed(scale > 1.01f)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@OptIn(ExperimentalSharedTransitionApi::class, UnstableApi::class)
@Composable
private fun VideoPage(
    item: MediaItem,
    isCurrent: Boolean,
    hudVisible: Boolean,
    controlsBottom: Dp,
    filmstrip: Boolean,
    sharedScope: SharedTransitionScope,
    visibilityScope: AnimatedVisibilityScope,
    onTap: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        with(sharedScope) {
            AsyncImage(
                model = item.uri,
                contentDescription = item.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .sharedElement(
                        rememberSharedContentState(key = "media-${item.id}"),
                        animatedVisibilityScope = visibilityScope,
                    ),
            )
        }
        if (isCurrent) {
            VideoLayer(item, hudVisible, controlsBottom, filmstrip, onTap)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun BoxScope.VideoLayer(
    item: MediaItem,
    hudVisible: Boolean,
    controlsBottom: Dp,
    filmstrip: Boolean,
    onTap: () -> Unit,
) {
    val context = LocalContext.current
    run {
        val player = remember(item.uri) {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(ExoMediaItem.fromUri(item.uri))
                repeatMode = Player.REPEAT_MODE_ONE
                prepare()
                playWhenReady = true
            }
        }
        var ready by remember(item.uri) { mutableStateOf(false) }
        var playing by remember(item.uri) { mutableStateOf(true) }
        var position by remember(item.uri) { mutableLongStateOf(0L) }
        var duration by remember(item.uri) { mutableLongStateOf(item.durationMs) }
        var muted by remember(item.uri) { mutableStateOf(false) }
        var speedIndex by remember(item.uri) { mutableStateOf(2) }

        DisposableEffect(player) {
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    playing = isPlaying
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) {
                        ready = true
                        if (player.duration > 0) duration = player.duration
                    }
                }
            }
            player.addListener(listener)
            onDispose {
                player.removeListener(listener)
                player.release()
            }
        }
        LaunchedEffect(player) {
            while (true) {
                position = player.currentPosition
                delay(100)
            }
        }

        if (ready) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(AndroidColor.TRANSPARENT)
                        this.player = player
                    }
                },
            )
        }

        // Transparent tap layer: tap toggles the HUD, double tap toggles play/pause.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(player) {
                    detectTapGestures(
                        onTap = { onTap() },
                        onDoubleTap = { if (player.isPlaying) player.pause() else player.play() },
                    )
                },
        )

        AnimatedVisibility(
            visible = hudVisible,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = controlsBottom),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(KleiTokens.extras.hudScrim)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (filmstrip) {
                    Filmstrip(
                        uri = item.uri,
                        aspect = if (item.height > 0) item.width.toFloat() / item.height else 1f,
                        durationMs = duration,
                        positionMs = position,
                        onSeek = { target ->
                            position = target
                            player.seekTo(target)
                        },
                    )
                } else {
                    Slider(
                        value = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                        onValueChange = { f ->
                            val target = (f * duration).toLong()
                            position = target
                            player.seekTo(target)
                        },
                        colors = SliderDefaults.colors(thumbColor = IceSecondary, activeTrackColor = IceSecondary),
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                        Icon(
                            if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (playing) "Pause" else "Play",
                            tint = KleiTokens.extras.onHud,
                        )
                    }
                    Text(
                        "${formatDuration(position)} / ${formatDuration(duration)}",
                        color = KleiTokens.extras.onHud,
                        fontSize = 13.sp,
                    )
                    Text(
                        speedLabel(SPEEDS[speedIndex]),
                        color = Color(0xFF0A121A),
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(IceSecondary)
                            .pointerInput(player) {
                                detectTapGestures {
                                    speedIndex = (speedIndex + 1) % SPEEDS.size
                                    player.setPlaybackSpeed(SPEEDS[speedIndex])
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                    IconButton(onClick = {
                        muted = !muted
                        player.volume = if (muted) 0f else 1f
                    }) {
                        Icon(
                            if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = if (muted) "Unmute" else "Mute",
                            tint = KleiTokens.extras.onHud,
                        )
                    }
                }
            }
        }
    }
}

private fun speedLabel(speed: Float): String =
    if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x"

/** Row of evenly spaced video frames. Tap or drag anywhere on it to scrub; the handle follows playback. */
@Composable
private fun Filmstrip(
    uri: Uri,
    aspect: Float,
    durationMs: Long,
    positionMs: Long,
    onSeek: (Long) -> Unit,
) {
    val context = LocalContext.current
    var frames by remember(uri) { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    var widthPx by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(uri, durationMs) {
        if (durationMs > 0 && frames.isEmpty()) {
            frames = withContext(Dispatchers.IO) { extractFrames(context, uri, durationMs, aspect) }
        }
    }
    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    Box(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x33FFFFFF))
            .onSizeChanged { widthPx = it.width.toFloat() }
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    if (size.width > 0) onSeek((offset.x / size.width * durationMs).toLong().coerceIn(0L, durationMs))
                }
            }
            .pointerInput(durationMs) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    if (size.width > 0) onSeek((change.position.x / size.width * durationMs).toLong().coerceIn(0L, durationMs))
                }
            },
    ) {
        Row(Modifier.fillMaxSize()) {
            frames.forEach { frame ->
                Image(
                    bitmap = frame,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
        Box(
            Modifier
                .offset { IntOffset((fraction * widthPx).toInt() - 3.dp.roundToPx(), 0) }
                .width(6.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(3.dp))
                .background(IceSecondary),
        )
    }
}

private fun extractFrames(context: Context, uri: Uri, durationMs: Long, aspect: Float): List<ImageBitmap> {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        val h = 160
        val w = (h * aspect.coerceIn(0.5f, 2f)).toInt().coerceAtLeast(80)
        (0 until FILMSTRIP_FRAMES).mapNotNull { i ->
            val timeUs = durationMs * 1000L * i / FILMSTRIP_FRAMES
            retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, w, h)?.asImageBitmap()
        }
    } catch (e: Exception) {
        emptyList()
    } finally {
        retriever.release()
    }
}
