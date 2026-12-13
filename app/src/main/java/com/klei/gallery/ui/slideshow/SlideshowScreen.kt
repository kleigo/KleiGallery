package com.klei.gallery.ui.slideshow

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.paging.compose.LazyPagingItems
import coil3.compose.AsyncImage
import com.klei.gallery.domain.MediaItem
import com.klei.gallery.ui.theme.KleiTokens
import kotlinx.coroutines.delay

private enum class Effect(val label: String) { FADE("Fade"), SLIDE("Slide"), ZOOM("Zoom") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SlideshowScreen(items: LazyPagingItems<MediaItem>, startIndex: Int, onClose: () -> Unit) {
    val context = LocalContext.current
    var index by remember { mutableIntStateOf(startIndex.coerceAtLeast(0)) }
    var intervalSec by remember { mutableIntStateOf(3) }
    var effect by remember { mutableStateOf(Effect.FADE) }
    var playing by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf(false) }
    var audio by remember { mutableStateOf<Uri?>(null) }

    BackHandler { onClose() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> audio = uri }

    // Keep the screen awake during the show.
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    // Background music loops for as long as the slideshow is open.
    DisposableEffect(audio) {
        val player = audio?.let { uri ->
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(ExoMediaItem.fromUri(uri))
                repeatMode = Player.REPEAT_MODE_ALL
                prepare()
                playWhenReady = true
            }
        }
        onDispose { player?.release() }
    }

    // Advance to the next photo, skipping videos.
    LaunchedEffect(playing, intervalSec, index, items.itemCount) {
        if (!playing || items.itemCount == 0) return@LaunchedEffect
        delay(intervalSec * 1000L)
        var next = (index + 1) % items.itemCount
        var guard = 0
        while (guard < items.itemCount && items.peek(next)?.isVideo == true) {
            next = (next + 1) % items.itemCount
            guard++
        }
        index = next
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(KleiTokens.extras.lightbox)
            .pointerInput(Unit) { detectTapGestures(onTap = { panel = !panel }) },
    ) {
        AnimatedContent(
            targetState = index,
            transitionSpec = {
                val spec = tween<Float>(700)
                when (effect) {
                    Effect.FADE -> ContentTransform(fadeIn(spec), fadeOut(spec))
                    Effect.SLIDE -> slideInHorizontally(tween(600)) { it } + fadeIn(spec) togetherWith slideOutHorizontally(tween(600)) { -it } + fadeOut(spec)
                    Effect.ZOOM -> scaleIn(tween(800), initialScale = 0.85f) + fadeIn(spec) togetherWith scaleOut(tween(800), targetScale = 1.12f) + fadeOut(spec)
                }
            },
            label = "slideshow",
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val item = if (items.itemCount > 0) items[page.coerceIn(0, items.itemCount - 1)] else null
            if (item != null) {
                AsyncImage(model = item.uri, contentDescription = item.displayName, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
        }

        if (panel) {
            androidx.compose.foundation.layout.Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .background(KleiTokens.extras.hudScrim)
                    .navigationBarsPadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Interval", color = KleiTokens.extras.onHud)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2, 3, 5, 8).forEach { s -> FilterChip(selected = intervalSec == s, onClick = { intervalSec = s }, label = { Text("${s}s") }) }
                }
                Text("Transition", color = KleiTokens.extras.onHud)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Effect.entries.forEach { e -> FilterChip(selected = effect == e, onClick = { effect = e }, label = { Text(e.label) }) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { picker.launch(arrayOf("audio/*")) }) { Text(if (audio == null) "Choose music" else "Change music") }
                    if (audio != null) TextButton(onClick = { audio = null }) { Text("Remove music") }
                    TextButton(onClick = { playing = !playing }) { Text(if (playing) "Pause" else "Play") }
                    TextButton(onClick = onClose) { Text("Exit") }
                }
            }
        }
    }
}
