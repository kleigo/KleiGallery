package com.klei.gallery.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PhotoAlbum
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.PhotoAlbum
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.klei.gallery.core.Biometrics
import com.klei.gallery.core.MediaPermissions
import com.klei.gallery.domain.Album
import com.klei.gallery.domain.MediaItem
import com.klei.gallery.ui.albums.AlbumsScreen
import com.klei.gallery.ui.common.NameDialog
import com.klei.gallery.ui.editor.EditorScreen
import com.klei.gallery.ui.menu.LabsScreen
import com.klei.gallery.ui.menu.MenuScreen
import com.klei.gallery.ui.menu.SettingsScreen
import com.klei.gallery.ui.menu.UtilitiesScreen
import com.klei.gallery.ui.search.SearchScreen
import com.klei.gallery.ui.slideshow.SlideshowScreen
import com.klei.gallery.ui.timeline.TimelineScreen
import com.klei.gallery.ui.timeline.TimelineViewModel
import com.klei.gallery.ui.timeline.ZoomLevel
import com.klei.gallery.ui.timeline.rowForIndex
import com.klei.gallery.ui.tools.CollageScreen
import com.klei.gallery.ui.tools.GifScreen
import com.klei.gallery.ui.tools.PdfScreen
import com.klei.gallery.ui.tools.PickEditScreen
import com.klei.gallery.ui.viewer.ViewerScreen
import com.klei.gallery.data.SecureStore
import kotlinx.coroutines.launch

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun KleiRoot(vm: TimelineViewModel = hiltViewModel(), app: AppViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val activity = context as FragmentActivity
    val scope = rememberCoroutineScope()

    val items = vm.media.collectAsLazyPagingItems()
    val sections by vm.sections.collectAsStateWithLifecycle()
    val count by vm.count.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val labs by vm.labs.collectAsStateWithLifecycle()
    val albums by app.systemAlbums.collectAsStateWithLifecycle()
    val groups by app.groups.collectAsStateWithLifecycle()
    val virtual by app.virtualAlbums.collectAsStateWithLifecycle()
    val virtualCounts by app.virtualCounts.collectAsStateWithLifecycle()
    val progress by app.indexProgress.collectAsStateWithLifecycle()
    val virtualList by vm.virtualAlbums.collectAsStateWithLifecycle(emptyList())

    val stack = remember { mutableStateListOf<Screen>() }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var levelOrdinal by rememberSaveable { mutableIntStateOf(ZoomLevel.STANDARD.ordinal) }
    var viewerIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var pendingScroll by remember { mutableStateOf<Int?>(null) }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    var addToAlbumIds by remember { mutableStateOf<List<Long>?>(null) }
    var newAlbumFor by remember { mutableStateOf<List<Long>?>(null) }
    val unlocked = remember { mutableStateListOf<Long>() }
    val gridState = rememberLazyGridState()
    val level = ZoomLevel.entries[levelOrdinal]

    val activeSource: Source = stack.lastOrNull { it is Screen.Browse }?.let { (it as Screen.Browse).source } ?: Source.Pictures
    val activeAlbum = albums.firstOrNull { activeSource is Source.Album && it.bucketId == activeSource.bucketId }
    val activeVirtual = virtual.firstOrNull { activeSource is Source.Virtual && it.albumId == activeSource.albumId }
    val forceGrouped = (activeSource is Source.Album && activeAlbum?.groupByTimeline == true) ||
        (activeSource is Source.Virtual && activeVirtual?.groupByTimeline == true)

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    LaunchedEffect(activeSource) {
        vm.open(activeSource)
        selected = emptySet()
        gridState.scrollToItem(0)
    }
    LaunchedEffect(Unit) { app.startIndexing() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { unlocked.clear() }

    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (!MediaPermissions.hasMediaLocation(context)) locationLauncher.launch(Manifest.permission.ACCESS_MEDIA_LOCATION)
    }

    val senderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { selected = emptySet() }
    fun launchSender(build: (List<MediaItem>) -> android.content.IntentSender, ids: Collection<Long>) {
        scope.launch {
            val list = vm.itemsFor(ids)
            if (list.isNotEmpty()) senderLauncher.launch(IntentSenderRequest.Builder(build(list)).build())
        }
    }

    fun requireUnlock(bucketId: Long, then: () -> Unit) {
        if (bucketId in unlocked) { then(); return }
        Biometrics.authenticate(
            activity, "Unlock album",
            onSuccess = { unlocked.add(bucketId); then() },
            onError = { toast(it) },
        )
    }

    fun setLocked(album: Album, lock: Boolean) {
        if (!Biometrics.isAvailable(context)) { toast("Set up a screen lock or fingerprint first"); return }
        if (lock) {
            app.setLocked(album, true)
        } else {
            Biometrics.authenticate(activity, "Remove album lock", onSuccess = { app.setLocked(album, false) }, onError = { toast(it) })
        }
    }

    fun push(s: Screen) { stack.add(s) }
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }

    BackHandler(enabled = viewerIndex == null && tab != 0 && stack.isEmpty()) { tab = 0 }
    BackHandler(enabled = viewerIndex == null && stack.isNotEmpty()) { pop() }
    BackHandler(enabled = viewerIndex == null && selected.isNotEmpty()) { selected = emptySet() }

    @Composable
    fun Grid(source: Source, bottomPad: Dp, onBack: (() -> Unit)?, shared: SharedTransitionScope, vis: AnimatedVisibilityScope) {
        TimelineScreen(
            title = source.title,
            items = items,
            sections = sections,
            totalCount = count,
            favoriteIds = favoriteIds,
            level = level,
            onLevelChange = { levelOrdinal = it.ordinal },
            forceGrouped = forceGrouped,
            gridState = gridState,
            bottomPadding = bottomPad,
            onOpen = { viewerIndex = it },
            selected = selected,
            onToggleSelect = { item -> selected = if (item.id in selected) selected - item.id else selected + item.id },
            onClearSelection = { selected = emptySet() },
            selectionActions = { SelectionActions(source, selected, vm, ::launchSender, { addToAlbumIds = it }, { selected = emptySet() }, context) },
            onBack = onBack,
            binMode = source == Source.Bin,
            sharedScope = shared,
            visibilityScope = vis,
        )
    }

    SharedTransitionLayout {
        AnimatedContent(
            targetState = viewerIndex,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(220)) },
            label = "viewer",
        ) { index ->
            val vis = this
            if (index != null) {
                ViewerScreen(
                    items = items,
                    startIndex = index,
                    favoriteIds = favoriteIds,
                    onClose = { last -> pendingScroll = last; viewerIndex = null },
                    onSetFavorite = { item, fav -> vm.setFavorite(listOf(item.id), fav) },
                    onTrashRequest = { vm.trashRequest(listOf(it)) },
                    labs = labs,
                    onRecognize = { vm.recognizeText(it) },
                    onLoadExif = { vm.readExif(it) },
                    onCleanShare = { vm.cleanShareUri(it) },
                    onEdit = { item -> viewerIndex = null; push(Screen.Editor(item.uri)) },
                    onSlideshow = { i -> viewerIndex = null; push(Screen.Slideshow(i)) },
                    onAddToAlbum = { addToAlbumIds = listOf(it.id) },
                    sharedScope = this@SharedTransitionLayout,
                    visibilityScope = vis,
                )
            } else {
                val shared = this@SharedTransitionLayout
                LaunchedEffect(pendingScroll, viewerIndex) {
                    val i = pendingScroll
                    if (i != null && viewerIndex == null) {
                        val row = rowForIndex(i, sections, level.grouped || forceGrouped)
                        if (gridState.layoutInfo.visibleItemsInfo.none { it.index == row }) gridState.scrollToItem(row)
                        pendingScroll = null
                    }
                }
                when (val top = stack.lastOrNull()) {
                    null -> Scaffold(
                        contentWindowInsets = WindowInsets(0),
                        bottomBar = {
                            NavigationBar {
                                val tabs = listOf(
                                    Triple("Pictures", Icons.Filled.PhotoLibrary, Icons.Outlined.PhotoLibrary),
                                    Triple("Albums", Icons.Filled.PhotoAlbum, Icons.Outlined.PhotoAlbum),
                                    Triple("Search", Icons.Filled.Search, Icons.Outlined.Search),
                                    Triple("Menu", Icons.Filled.Menu, Icons.Outlined.Menu),
                                )
                                tabs.forEachIndexed { i, (label, filled, outlined) ->
                                    NavigationBarItem(
                                        selected = tab == i,
                                        onClick = { tab = i },
                                        icon = { Icon(if (tab == i) filled else outlined, contentDescription = label) },
                                        label = { Text(label) },
                                    )
                                }
                            }
                        },
                    ) { padding ->
                        val bottom = padding.calculateBottomPadding()
                        when (tab) {
                            0 -> Grid(Source.Pictures, bottom, null, shared, vis)
                            1 -> AlbumsScreen(
                                app = app,
                                albums = albums,
                                groups = groups,
                                virtual = virtual,
                                virtualCounts = virtualCounts,
                                nesting = labs.nesting,
                                bottomPadding = bottom,
                                onOpenAlbum = { a ->
                                    val open = { push(Screen.Browse(Source.Album(a.bucketId, a.name))) }
                                    if (a.locked) requireUnlock(a.bucketId, open) else open()
                                },
                                onOpenVirtual = { v -> push(Screen.Browse(Source.Virtual(v.albumId, v.name))) },
                                onSetLocked = ::setLocked,
                            )
                            2 -> SearchScreen(
                                progress = progress,
                                loadSuggestions = { app.suggestions() },
                                search = { app.search(it) },
                                onResults = { ids, q -> push(Screen.Browse(Source.Ids(ids, "\"$q\""))) },
                                bottomPadding = bottom,
                            )
                            else -> MenuScreen(bottom) { push(it) }
                        }
                    }
                    is Screen.Browse -> {
                        val nav = WindowInsetsBottom()
                        Grid(top.source, nav, { pop() }, shared, vis)
                    }
                    Screen.Utilities -> UtilitiesScreen(onBack = ::pop, onPush = ::push)
                    Screen.Settings -> SettingsScreen(
                        progress = progress,
                        labs = labs,
                        appVersion = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "" }.getOrDefault("") },
                        onReindex = { app.startIndexing() },
                        onUnlockLabs = { app.setLab(SecureStore.UNLOCKED, true) },
                        onOpenLabs = { push(Screen.Labs) },
                        onBack = ::pop,
                    )
                    Screen.Labs -> LabsScreen(labs, { k, v -> app.setLab(k, v) }, ::pop)
                    Screen.Collage -> CollageScreen(app.tools, ::pop)
                    Screen.GifMaker -> GifScreen(app.tools, ::pop)
                    Screen.PdfExport -> PdfScreen(app.tools, ::pop)
                    Screen.PickEdit -> PickEditScreen(onPicked = { uri -> pop(); push(Screen.Editor(uri)) }, onBack = ::pop)
                    is Screen.Editor -> EditorScreen(top.uri, app.tools, ::pop)
                    is Screen.Slideshow -> SlideshowScreen(items, top.startIndex, ::pop)
                }
            }
        }
    }

    addToAlbumIds?.let { ids ->
        AlertDialog(
            onDismissRequest = { addToAlbumIds = null },
            title = { Text("Add to album") },
            text = {
                androidx.compose.foundation.layout.Column {
                    virtualList.forEach { a ->
                        TextButton(onClick = {
                            vm.addToVirtualAlbum(a.albumId, ids)
                            toast("Added to ${a.name}")
                            addToAlbumIds = null
                            selected = emptySet()
                        }) { Text(a.name) }
                    }
                    TextButton(onClick = { newAlbumFor = ids; addToAlbumIds = null }) { Text("New album...") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { addToAlbumIds = null }) { Text("Cancel") } },
        )
    }
    newAlbumFor?.let { ids ->
        NameDialog("New album", "Create and add", { newAlbumFor = null }) { name ->
            scope.launch {
                val id = vm.createVirtualAlbum(name)
                vm.addToVirtualAlbum(id, ids)
                toast("Added to $name")
            }
            newAlbumFor = null
            selected = emptySet()
        }
    }
}

@Composable
private fun WindowInsetsBottom(): Dp {
    val density = androidx.compose.ui.platform.LocalDensity.current
    return with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
}

@Composable
private fun RowScope.SelectionActions(
    source: Source,
    selected: Set<Long>,
    vm: TimelineViewModel,
    launch: ((List<MediaItem>) -> android.content.IntentSender, Collection<Long>) -> Unit,
    onAddToAlbum: (List<Long>) -> Unit,
    onDone: () -> Unit,
    context: android.content.Context,
) {
    val ids = selected.toList()
    val scope = rememberCoroutineScope()
    if (source == Source.Bin) {
        IconButton(onClick = { launch(vm::restoreRequest, ids) }) { Icon(Icons.Outlined.RestoreFromTrash, contentDescription = "Restore") }
        IconButton(onClick = { launch(vm::deleteRequest, ids) }) { Icon(Icons.Outlined.DeleteForever, contentDescription = "Delete forever") }
        return
    }
    if (ids.size == 1 && (source is Source.Album || source is Source.Virtual)) {
        IconButton(onClick = {
            scope.launch {
                vm.itemsFor(listOf(ids[0])).firstOrNull()?.let { vm.setCover(source, it.uri.toString()) }
                Toast.makeText(context, "Cover updated", Toast.LENGTH_SHORT).show()
            }
            onDone()
        }) { Icon(Icons.Outlined.Image, contentDescription = "Set as album cover") }
    }
    if (source is Source.Virtual) {
        IconButton(onClick = { vm.removeFromVirtualAlbum(source.albumId, ids); onDone() }) {
            Icon(Icons.Outlined.RemoveCircleOutline, contentDescription = "Remove from album")
        }
    }
    IconButton(onClick = { vm.setFavorite(ids, true); onDone() }) { Icon(Icons.Outlined.FavoriteBorder, contentDescription = "Favorite") }
    IconButton(onClick = { onAddToAlbum(ids) }) { Icon(Icons.Outlined.CreateNewFolder, contentDescription = "Add to album") }
    IconButton(onClick = {
        scope.launch {
            val list = vm.itemsFor(ids)
            val uris = ArrayList<Uri>(list.map { it.uri })
            val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "Share"))
        }
    }) { Icon(Icons.Outlined.Share, contentDescription = "Share") }
    IconButton(onClick = { launch(vm::trashRequest, ids) }) { Icon(Icons.Outlined.Delete, contentDescription = "Move to recycle bin") }
}
