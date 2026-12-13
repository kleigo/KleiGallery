package com.klei.gallery.ui.albums

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.klei.gallery.data.local.AlbumGroupEntity
import com.klei.gallery.data.local.VirtualAlbumEntity
import com.klei.gallery.domain.Album
import com.klei.gallery.ui.AppViewModel
import com.klei.gallery.ui.common.ChoiceDialog
import com.klei.gallery.ui.common.NameDialog

private data class Entry(
    val key: String,
    val name: String,
    val count: Int,
    val cover: Uri?,
    val pinned: Boolean,
    val hidden: Boolean,
    val locked: Boolean,
    val groupId: Long?,
    val groupByTimeline: Boolean,
    val album: Album?,
    val virtual: VirtualAlbumEntity?,
)

private sealed interface Row2 {
    data class Header(val group: AlbumGroupEntity, val count: Int) : Row2
    data class Cards(val entries: List<Entry>, val id: String) : Row2
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumsScreen(
    app: AppViewModel,
    albums: List<Album>,
    groups: List<AlbumGroupEntity>,
    virtual: List<VirtualAlbumEntity>,
    virtualCounts: Map<Long, Int>,
    nesting: Boolean,
    bottomPadding: Dp,
    onOpenAlbum: (Album) -> Unit,
    onOpenVirtual: (VirtualAlbumEntity) -> Unit,
    onSetLocked: (Album, Boolean) -> Unit,
) {
    var showHidden by remember { mutableStateOf(false) }
    var topMenu by remember { mutableStateOf(false) }
    var newAlbum by remember { mutableStateOf(false) }
    var newGroup by remember { mutableStateOf(false) }
    var groupPickFor by remember { mutableStateOf<Entry?>(null) }
    var groupMenuFor by remember { mutableStateOf<AlbumGroupEntity?>(null) }

    val entries = remember(albums, virtual, virtualCounts, showHidden) {
        val system = albums.map {
            Entry("s${it.bucketId}", it.name, it.itemCount, it.coverUri, it.pinned, it.hidden, it.locked, it.groupId, it.groupByTimeline, it, null)
        }
        val virt = virtual.map {
            Entry("v${it.albumId}", it.name, virtualCounts[it.albumId] ?: 0, it.coverUri?.let(Uri::parse), it.pinned, it.hidden, false, it.groupId, it.groupByTimeline, null, it)
        }
        (system + virt).filter { showHidden || !it.hidden }.sortedByDescending { it.pinned }
    }

    val rows = remember(entries, groups, nesting) {
        val out = ArrayList<Row2>()
        if (nesting) {
            groups.forEach { g ->
                val members = entries.filter { it.groupId == g.groupId }
                out += Row2.Header(g, members.size)
                if (!g.collapsed) members.chunked(2).forEachIndexed { i, c -> out += Row2.Cards(c, "g${g.groupId}-$i") }
            }
            val ids = groups.map { it.groupId }.toSet()
            entries.filter { it.groupId == null || it.groupId !in ids }.chunked(2).forEachIndexed { i, c -> out += Row2.Cards(c, "u$i") }
        } else {
            entries.chunked(2).forEachIndexed { i, c -> out += Row2.Cards(c, "f$i") }
        }
        out
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = bottomPadding + 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Albums", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 6.dp))
                Box {
                    IconButton(onClick = { topMenu = true }) { Icon(Icons.Outlined.Add, contentDescription = "Create") }
                    DropdownMenu(expanded = topMenu, onDismissRequest = { topMenu = false }) {
                        DropdownMenuItem(text = { Text("New album") }, onClick = { topMenu = false; newAlbum = true })
                        DropdownMenuItem(text = { Text("New album group") }, onClick = { topMenu = false; newGroup = true })
                        DropdownMenuItem(
                            text = { Text(if (showHidden) "Hide hidden albums" else "Show hidden albums") },
                            onClick = { topMenu = false; showHidden = !showHidden },
                        )
                    }
                }
            }
        }
        items(rows, key = { r -> when (r) { is Row2.Header -> "h${r.group.groupId}"; is Row2.Cards -> r.id } }) { row ->
            when (row) {
                is Row2.Header -> Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .combinedClickable(onClick = { app.toggleGroup(row.group) }, onLongClick = { groupMenuFor = row.group })
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(row.group.name, Modifier.weight(1f).padding(start = 10.dp), fontWeight = FontWeight.SemiBold)
                    Text("${row.count}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Icon(if (row.group.collapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess, contentDescription = null)
                }
                is Row2.Cards -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.entries.forEach { e ->
                        AlbumCard(
                            entry = e,
                            modifier = Modifier.weight(1f),
                            app = app,
                            onOpen = { e.album?.let(onOpenAlbum) ?: e.virtual?.let(onOpenVirtual) },
                            onSetLocked = onSetLocked,
                            onPickGroup = { groupPickFor = e },
                        )
                    }
                    if (row.entries.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }

    if (newAlbum) NameDialog("New album", "Create", { newAlbum = false }) { app.createVirtualAlbum(it); newAlbum = false }
    if (newGroup) NameDialog("New album group", "Create", { newGroup = false }) { app.createGroup(it); newGroup = false }
    groupMenuFor?.let { g ->
        ChoiceDialog(
            g.name,
            listOf("Delete group (albums are kept)" to { app.deleteGroup(g.groupId) }),
            onDismiss = { groupMenuFor = null },
        )
    }
    groupPickFor?.let { e ->
        val options = buildList<Pair<String, () -> Unit>> {
            add("No group" to { e.album?.let { app.setAlbumGroup(it, null) }; e.virtual?.let { app.setVirtualGroup(it, null) } })
            groups.forEach { g ->
                add(g.name to { e.album?.let { app.setAlbumGroup(it, g.groupId) }; e.virtual?.let { app.setVirtualGroup(it, g.groupId) } })
            }
        }
        ChoiceDialog("Move to group", options, onDismiss = { groupPickFor = null })
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumCard(
    entry: Entry,
    modifier: Modifier,
    app: AppViewModel,
    onOpen: () -> Unit,
    onSetLocked: (Album, Boolean) -> Unit,
    onPickGroup: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Column(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .combinedClickable(onClick = onOpen, onLongClick = { menu = true }),
        ) {
            if (entry.locked) {
                Icon(Icons.Filled.Lock, contentDescription = "Locked", modifier = Modifier.align(Alignment.Center).size(36.dp), tint = MaterialTheme.colorScheme.primary)
            } else if (entry.cover != null) {
                AsyncImage(model = entry.cover, contentDescription = entry.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            if (entry.pinned) {
                Icon(Icons.Filled.PushPin, contentDescription = "Pinned", tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.align(Alignment.TopStart).padding(8.dp).size(18.dp))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(if (entry.pinned) "Unpin" else "Pin to top") }, onClick = {
                    menu = false
                    entry.album?.let(app::togglePinned); entry.virtual?.let(app::toggleVirtualPinned)
                })
                DropdownMenuItem(text = { Text(if (entry.hidden) "Unhide" else "Hide") }, onClick = {
                    menu = false
                    entry.album?.let(app::toggleHidden); entry.virtual?.let(app::toggleVirtualHidden)
                })
                DropdownMenuItem(text = { Text("Month grouping: ${if (entry.groupByTimeline) "on" else "off"}") }, onClick = {
                    menu = false
                    entry.album?.let(app::toggleTimelineGrouping); entry.virtual?.let(app::toggleVirtualGrouping)
                })
                DropdownMenuItem(text = { Text("Move to group") }, onClick = { menu = false; onPickGroup() })
                entry.album?.let { a ->
                    DropdownMenuItem(text = { Text(if (a.locked) "Remove lock" else "Lock album") }, onClick = { menu = false; onSetLocked(a, !a.locked) })
                    DropdownMenuItem(text = { Text("Reset cover") }, onClick = { menu = false; app.resetCover(a) })
                }
                entry.virtual?.let { v ->
                    DropdownMenuItem(text = { Text("Delete album") }, onClick = { menu = false; app.deleteVirtualAlbum(v.albumId) })
                }
            }
        }
        Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
        Text("${entry.count}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
    }
}
