package com.haochat.mobile.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.haochat.mobile.HomeSection

internal enum class HomeTap { CHANGE, NEXT_UNREAD, TOP }

internal fun homeTap(active: HomeSection, destination: HomeSection) = when {
    active != destination -> HomeTap.CHANGE
    active == HomeSection.MESSAGES -> HomeTap.NEXT_UNREAD
    else -> HomeTap.TOP
}

internal data class DirectoryFilter(val query: String, val department: String?, val category: ContactDirectoryCategory)

/** In-memory positions owned by this signed-in UI only. */
internal class HomePositions {
    val inbox = InboxNavigation()
    val workbench = LazyListState()
    val people = LazyListState()
    val departments = LazyListState()
    val profile = LazyListState()
    var organization by mutableStateOf(false)
    var category by mutableStateOf(ContactDirectoryCategory.INTERNAL)
    private var filter: DirectoryFilter? = null

    fun changed(next: DirectoryFilter): Boolean {
        val previous = filter
        filter = next
        return previous != null && previous != next
    }

    fun position(section: HomeSection) = when (section) {
        HomeSection.MESSAGES -> inbox.list
        HomeSection.WORKBENCH -> workbench
        HomeSection.DIRECTORY -> if (organization) departments else people
        HomeSection.PROFILE -> profile
    }
}
