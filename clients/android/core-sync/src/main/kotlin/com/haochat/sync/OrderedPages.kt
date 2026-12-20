package com.haochat.sync

/** Normalize just the new batch. Typical network pages are already strictly ordered. */
internal fun <T> orderedPage(incoming: Iterable<SequencedItem<T>>): List<SequencedItem<T>> {
    val page = ArrayList<SequencedItem<T>>()
    var sorted = true
    for (item in incoming) {
        if (item.sequence <= 0L) continue
        if (page.isNotEmpty() && page.last().sequence >= item.sequence) sorted = false
        page.add(item)
    }
    return if (sorted) page else page.associateBy { it.sequence }.values.sortedBy { it.sequence }
}

/** Both inputs are unique by sequence. Do not mutate a list held by a previous UI snapshot. */
internal fun <T> mergeOrdered(
    history: List<SequencedItem<T>>,
    page: List<SequencedItem<T>>,
): List<SequencedItem<T>> {
    if (history.isEmpty()) return page
    if (page.isEmpty()) return history
    if (history.last().sequence < page.first().sequence) return history + page
    if (page.last().sequence < history.first().sequence) return page + history

    val merged = ArrayList<SequencedItem<T>>(history.size + page.size)
    var previous = 0
    var next = 0
    while (previous < history.size && next < page.size) {
        val left = history[previous]
        val right = page[next]
        when {
            left.sequence < right.sequence -> merged.add(history[previous++])
            else -> {
                if (left.sequence == right.sequence) previous++
                merged.add(page[next++])
            }
        }
    }
    while (previous < history.size) merged.add(history[previous++])
    while (next < page.size) merged.add(page[next++])
    return merged
}
