package com.nendo.argosy.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nendo.argosy.ui.theme.Dimens
import com.nendo.argosy.ui.theme.LocalLauncherTheme

/** The width a backdrop is decoded at before it is stretched over the screen. */
private const val BACKDROP_DECODE_WIDTH = 640
private const val BACKDROP_DECODE_HEIGHT = 360

/**
 * A game's art blurred behind a screen, under a scrim that keeps the screen's text readable.
 * Draws the scrim alone when [imagePath] is null.
 *
 * The blur is baked into the request by [backdropBlur] rather than applied with `Modifier.blur`,
 * which would re-run at full screen size on every draw.
 */
@Composable
fun GameArtBackdrop(imagePath: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val screenWidth = LocalConfiguration.current.screenWidthDp
    val radius = with(density) {
        backdropBlurRadius(
            radiusPxOnScreen = Dimens.gameArtBackdropBlur.toPx(),
            decodedWidth = BACKDROP_DECODE_WIDTH,
            screenWidth = screenWidth
        )
    }
    val request = remember(imagePath, radius) {
        imagePath?.let {
            ImageRequest.Builder(context)
                .data(fileImageModel(it))
                .size(BACKDROP_DECODE_WIDTH, BACKDROP_DECODE_HEIGHT)
                .backdropBlur(radius)
                .build()
        }
    }
    BlurredBackdrop(model = request, modifier = modifier, strength = 1f, liveBlur = false)
}

/**
 * Any image [model] Coil can load, blurred under the same scrim as [GameArtBackdrop]; the scrim
 * alone when [model] is null. [strength] scales the blur and the scrim together, from the image as
 * it is at 0 to the full backdrop at 1.
 *
 * [liveBlur] applies the blur with `Modifier.blur` instead of expecting the caller to have baked
 * it, for a model that is not a request this file can decorate.
 */
@Composable
fun BlurredBackdrop(
    model: Any?,
    modifier: Modifier = Modifier,
    strength: Float = 1f,
    liveBlur: Boolean = true
) {
    Box(modifier = modifier.fillMaxSize()) {
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .let { if (liveBlur) it.blur(Dimens.gameArtBackdropBlur * strength) else it }
            )
        }
        BackdropScrim(strength)
    }
}

@Composable
private fun BackdropScrim(strength: Float) {
    val isDark = LocalLauncherTheme.current.isDarkTheme
    val scrim = if (isDark) Color.Black else Color.White
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        scrim.copy(alpha = (if (isDark) BACKDROP_TOP_DARK else BACKDROP_TOP_LIGHT) * strength),
                        scrim.copy(alpha = (if (isDark) BACKDROP_BOTTOM_DARK else BACKDROP_BOTTOM_LIGHT) * strength)
                    )
                )
            )
    )
}

private const val BACKDROP_TOP_DARK = 0.55f
private const val BACKDROP_BOTTOM_DARK = 0.85f
private const val BACKDROP_TOP_LIGHT = 0.35f
private const val BACKDROP_BOTTOM_LIGHT = 0.7f
