package com.klei.gallery.ui.menu

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.klei.gallery.data.LabFlags
import com.klei.gallery.data.SecureStore
import com.klei.gallery.data.tools.IndexProgress
import com.klei.gallery.ui.Screen
import com.klei.gallery.ui.Source
import com.klei.gallery.ui.common.SubScreen

@Composable
private fun Row3(title: String, subtitle: String? = null, icon: ImageVector, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
fun MenuScreen(bottomPadding: Dp, onPush: (Screen) -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = bottomPadding)) {
        Text("Menu", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 12.dp))
        Row3("Favorites", icon = Icons.Filled.Favorite) { onPush(Screen.Browse(Source.Favorites)) }
        Row3("Videos", icon = Icons.Filled.VideoLibrary) { onPush(Screen.Browse(Source.Videos)) }
        Row3("Recent", "Added in the last 30 days", Icons.Filled.History) { onPush(Screen.Browse(Source.Recent)) }
        Row3("Recycle Bin", "Items are removed after 30 days", Icons.Outlined.Delete) { onPush(Screen.Browse(Source.Bin)) }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Row3("Utilities", "Collage, GIF, PDF, editor, slideshow", Icons.Outlined.Build) { onPush(Screen.Utilities) }
        Row3("Settings", icon = Icons.Filled.Settings) { onPush(Screen.Settings) }
    }
}

@Composable
fun UtilitiesScreen(onBack: () -> Unit, onPush: (Screen) -> Unit) {
    SubScreen("Utilities", onBack) {
        Row3("Collage maker", "Combine up to 9 photos with adjustable layout, spacing and corners", Icons.Outlined.Build) { onPush(Screen.Collage) }
        Row3("GIF maker", "From burst photos or a short video clip", Icons.Outlined.Build) { onPush(Screen.GifMaker) }
        Row3("Images to PDF", "Export photos as a multi-page PDF", Icons.Outlined.Build) { onPush(Screen.PdfExport) }
        Row3("Photo editor", "Crop, filters, adjust, markup and object eraser", Icons.Outlined.Build) { onPush(Screen.PickEdit) }
        Row3("Slideshow", "Play your pictures with effects and music", Icons.Outlined.Search) { onPush(Screen.Slideshow(0)) }
    }
}

@Composable
fun SettingsScreen(
    progress: IndexProgress,
    labs: LabFlags,
    appVersion: String,
    onReindex: () -> Unit,
    onUnlockLabs: () -> Unit,
    onOpenLabs: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var taps by remember { mutableIntStateOf(0) }
    SubScreen("Settings", onBack) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            ListItem(
                headlineContent = { Text("Smart search index") },
                supportingContent = { Text("${progress.done} of ${progress.total} photos analysed on this device" + if (progress.running) " (running)" else "") },
            )
            OutlinedButton(onClick = onReindex, enabled = !progress.running, modifier = Modifier.padding(horizontal = 16.dp)) { Text("Scan for new photos") }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            ListItem(
                headlineContent = { Text("Locked albums") },
                supportingContent = { Text("Long-press an album and choose Lock album. Locked photos leave the timeline and search, and opening them asks for your fingerprint, face or PIN.") },
            )
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            Text("About Klei Gallery", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 16.dp, bottom = 4.dp))
            ListItem(
                headlineContent = { Text("Version") },
                supportingContent = { Text(appVersion) },
                leadingContent = { Icon(Icons.Outlined.Info, contentDescription = null) },
                modifier = Modifier.clickable {
                    if (labs.unlocked) {
                        Toast.makeText(context, "Gallery Labs is already unlocked", Toast.LENGTH_SHORT).show()
                    } else {
                        taps++
                        val left = 7 - taps
                        if (left <= 0) {
                            onUnlockLabs()
                            Toast.makeText(context, "Gallery Labs unlocked", Toast.LENGTH_SHORT).show()
                        } else if (taps >= 3) {
                            Toast.makeText(context, "$left more taps to unlock Gallery Labs", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
            )
            if (labs.unlocked) Row3("Gallery Labs", "Experimental features", Icons.Filled.Science, onOpenLabs)
        }
    }
}

@Composable
fun LabsScreen(labs: LabFlags, onSet: (String, Boolean) -> Unit, onBack: () -> Unit) {
    SubScreen("Gallery Labs", onBack) {
        LabSwitch("Filmstrip scrubber", "Off uses the classic seekbar in the video player", labs.filmstrip) { onSet(SecureStore.FILMSTRIP, it) }
        LabSwitch("Album group nesting", "Off shows every album in one flat list", labs.nesting) { onSet(SecureStore.NESTING, it) }
        LabSwitch("Technical EXIF overlay", "Resolution, size and camera settings on top of the viewer", labs.techOverlay) { onSet(SecureStore.TECH, it) }
    }
}

@Composable
private fun LabSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
    )
}
