package com.nendo.argosy.ui.common

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil.Coil
import coil.ImageLoader

/**
 * Warms the covers a focus move is about to reveal, so the cell that scrolls in draws from the
 * memory cache instead of starting a read and a decode as it appears.
 *
 * A prefetch is only worth anything if it lands on the entry the cell will read, so it goes
 * through [coverImageRequest] at the same size the cell draws at and is skipped where the entry is
 * already there. Nothing is cancelled: the window is a handful of cells and Coil's dispatcher is
 * bounded, so a focus move that outruns its prefetches costs a few small decodes rather than a
 * queue of them.
 */
class CoverPrefetcher(private val imageLoader: ImageLoader) {

    private val enqueued = HashSet<coil.memory.MemoryCache.Key>()

    fun prefetch(context: Context, paths: List<String?>, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        paths.forEach { path ->
            val request = coverImageRequest(context, path, width, height) ?: return@forEach
            val key = request.memoryCacheKey ?: return@forEach
            if (imageLoader.memoryCache?.get(key) != null) return@forEach
            if (!enqueued.add(key)) return@forEach
            imageLoader.enqueue(request)
        }
    }

    /** Drops the record of what has been asked for, for a grid that has scrolled somewhere else. */
    fun forget() = enqueued.clear()
}

@Composable
fun rememberCoverPrefetcher(): CoverPrefetcher {
    val imageLoader = Coil.imageLoader(LocalContext.current)
    return remember(imageLoader) { CoverPrefetcher(imageLoader) }
}

/**
 * The indices around [focusedIndex] worth prefetching: the next [ahead] in the direction of travel
 * and the previous [behind], clamped to [count]. The direction is the sign of the last move, so
 * scrolling back up warms what is above rather than what is below.
 */
fun prefetchWindow(count: Int, focusedIndex: Int, ahead: Int, behind: Int): IntRange {
    if (count <= 0) return IntRange.EMPTY
    val start = (focusedIndex - behind).coerceAtLeast(0)
    val end = (focusedIndex + ahead).coerceAtMost(count - 1)
    return start..end
}

/** Every path in [indices] of [paths], skipping the ones that are not local art. */
fun coverPathsAt(paths: List<String?>, indices: IntRange): List<String> =
    indices.mapNotNull { paths.getOrNull(it) }.filter { it.startsWith("/") }
