package com.klei.gallery.ui

import android.net.Uri

/** What the media grid and viewer are currently browsing. */
sealed interface Source {
    val title: String

    data object Pictures : Source { override val title = "Pictures" }
    data object Videos : Source { override val title = "Videos" }
    data object Recent : Source { override val title = "Recent" }
    data object Favorites : Source { override val title = "Favorites" }
    data object Bin : Source { override val title = "Recycle Bin" }
    data class Album(val bucketId: Long, override val title: String) : Source
    data class Virtual(val albumId: Long, override val title: String) : Source
    data class Ids(val ids: Set<Long>, override val title: String) : Source
}

/** Full-screen destinations pushed on top of the tabs. */
sealed interface Screen {
    data class Browse(val source: Source) : Screen
    data object Utilities : Screen
    data object Settings : Screen
    data object Labs : Screen
    data object Collage : Screen
    data object GifMaker : Screen
    data object PdfExport : Screen
    data object PickEdit : Screen
    data class Editor(val uri: Uri) : Screen
    data class Slideshow(val startIndex: Int) : Screen
}
