package com.haochat.mobile.network

import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.GroupAnnouncement
import com.haochat.mobile.model.GroupConversation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Service outages affect their section only. Session loss and cancellation always stop the batch. */
internal suspend fun <T> section(request: suspend () -> T): Result<T> = try {
    Result.success(request())
} catch (failure: Exception) {
    if (failure is CancellationException || failure is ApiException && failure.status == 401) throw failure
    Result.failure(failure)
}

internal data class AnnouncementBatch(val items: List<GroupAnnouncement>, val failed: Int)

internal class AnnouncementLoader(private val latest: suspend (String, String) -> GroupAnnouncement?) {
    private val permits = Semaphore(4)

    suspend fun load(groups: List<GroupConversation>): AnnouncementBatch = coroutineScope {
        val results = groups.distinctBy { it.id }.chunked(16).flatMap { chunk ->
            chunk.map { group -> async { permits.withPermit { section { latest(group.id, group.title) } } } }.awaitAll()
        }
        AnnouncementBatch(results.mapNotNull { it.getOrNull() }.sortedByDescending { it.publishedAt },
            results.count { it.isFailure })
    }
}
