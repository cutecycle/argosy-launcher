package com.nendo.argosy.ui.common

import android.graphics.Bitmap
import coil.request.ImageRequest
import coil.size.Size
import coil.transform.Transformation

/**
 * Blurs a backdrop as a Coil transformation rather than with `Modifier.blur`.
 *
 * `Modifier.blur` re-runs on every draw, at the size of the composable, so a full-screen backdrop
 * pays a screen-sized blur per frame for as long as it is on screen. A transformation runs once on
 * a background dispatcher and the result is cached under [cacheKey], so the blur is paid once per
 * image and the draw is a plain bitmap blit.
 *
 * [radius] is in source pixels; see [backdropBlurRadius] for turning a dp value into one.
 */
class BackdropBlurTransformation(private val radius: Int) : Transformation {

    override val cacheKey: String = "backdrop-blur:$radius"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap = boxBlur(input, radius)
}

/**
 * Adds a baked backdrop blur of [radiusPx] source pixels, or nothing when it is not positive.
 */
fun ImageRequest.Builder.backdropBlur(radiusPx: Int): ImageRequest.Builder =
    if (radiusPx <= 0) this else transformations(BackdropBlurTransformation(radiusPx))

/**
 * A dp blur radius as a radius in the pixels of a backdrop decoded at [decodedWidth].
 *
 * The backdrop is decoded small and stretched, so a radius measured on screen would be far too
 * large for the bitmap it is applied to; scaling by the decode width keeps the visible softness the
 * same whatever the screen size.
 */
fun backdropBlurRadius(radiusPxOnScreen: Float, decodedWidth: Int, screenWidth: Int): Int {
    if (radiusPxOnScreen <= 0f || decodedWidth <= 0 || screenWidth <= 0) return 0
    return (radiusPxOnScreen * decodedWidth / screenWidth).toInt().coerceIn(1, MAX_BLUR_RADIUS)
}

/**
 * Three box passes over the pixel array, which is the usual cheap approximation of a gaussian and
 * is more than good enough under an upscale and a scrim.
 */
private fun boxBlur(source: Bitmap, radius: Int): Bitmap {
    val width = source.width
    val height = source.height
    val pixels = IntArray(width * height)
    source.getPixels(pixels, 0, width, 0, 0, width, height)
    val scratch = IntArray(pixels.size)
    repeat(BLUR_PASSES) {
        blurPass(pixels, scratch, width, height, radius, horizontal = true)
        blurPass(scratch, pixels, width, height, radius, horizontal = false)
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}

private fun blurPass(
    from: IntArray,
    to: IntArray,
    width: Int,
    height: Int,
    radius: Int,
    horizontal: Boolean
) {
    val outer = if (horizontal) height else width
    val inner = if (horizontal) width else height
    val stride = if (horizontal) 1 else width
    val lineStride = if (horizontal) width else 1
    val window = 2 * radius + 1
    for (line in 0 until outer) {
        val base = line * lineStride
        var red = 0
        var green = 0
        var blue = 0
        for (offset in -radius..radius) {
            val pixel = from[base + offset.coerceIn(0, inner - 1) * stride]
            red += pixel shr 16 and 0xFF
            green += pixel shr 8 and 0xFF
            blue += pixel and 0xFF
        }
        for (position in 0 until inner) {
            to[base + position * stride] = (0xFF shl 24) or
                ((red / window) shl 16) or ((green / window) shl 8) or (blue / window)
            val leaving = from[base + (position - radius).coerceIn(0, inner - 1) * stride]
            val entering = from[base + (position + radius + 1).coerceIn(0, inner - 1) * stride]
            red += (entering shr 16 and 0xFF) - (leaving shr 16 and 0xFF)
            green += (entering shr 8 and 0xFF) - (leaving shr 8 and 0xFF)
            blue += (entering and 0xFF) - (leaving and 0xFF)
        }
    }
}

private const val BLUR_PASSES = 3
private const val MAX_BLUR_RADIUS = 96
