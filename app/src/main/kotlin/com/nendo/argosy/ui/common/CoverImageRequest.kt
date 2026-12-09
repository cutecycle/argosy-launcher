package com.nendo.argosy.ui.common

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil.request.ImageRequest

/**
 * The memory cache key a cover decoded to [width]x[height] is stored under.
 *
 * Coil's implicit key already covers the model and the size, but it is built from the request's
 * own fields, so a prefetch and the draw that follows it only share an entry when both describe
 * the same request. Naming the key here is what lets [prefetchCovers] warm the exact entry the
 * cell will read instead of a neighbour of it.
 */
fun coverMemoryCacheKey(path: String, width: Int, height: Int): String = "cover:$path@${width}x$height"

/**
 * The request that draws [path] into a [width]x[height] box, or null when there is nothing to draw
 * or the box has no size yet.
 *
 * The size is pinned rather than left to the measured constraints so the decode is bounded by the
 * cell and the key is known before the draw. [coverMemoryCacheKey] carries it.
 */
fun coverImageRequest(context: Context, path: String?, width: Int, height: Int): ImageRequest? {
    if (path.isNullOrEmpty() || width <= 0 || height <= 0) return null
    return ImageRequest.Builder(context)
        .data(fileImageModel(path))
        .size(width, height)
        .memoryCacheKey(coverMemoryCacheKey(path, width, height))
        .build()
}

/** [coverImageRequest] remembered on the path and the box, so a recomposition reuses one request. */
@Composable
fun rememberCoverImageRequest(path: String?, width: Int, height: Int): ImageRequest? {
    val context = LocalContext.current
    return remember(context, path, width, height) { coverImageRequest(context, path, width, height) }
}
