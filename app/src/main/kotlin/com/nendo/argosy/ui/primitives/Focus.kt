package com.nendo.argosy.ui.primitives

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nendo.argosy.ui.theme.LocalActiveGamePalette
import com.nendo.argosy.ui.theme.LocalArgosyTheme
import com.nendo.argosy.ui.theme.Motion
import kotlinx.coroutines.launch

enum class FocusDirection { Up, Down, Left, Right }

data class FocusIndicators(
    val halo: Boolean = false,
    val lift: Boolean = false,
    val ring: Boolean = false,
    val stripe: Boolean = false,
    val fill: Boolean = false,
) {
    companion object {
        val Tile = FocusIndicators(halo = true, lift = true)
        val NavRow = FocusIndicators(stripe = true, fill = true)
        val TabRow = FocusIndicators(stripe = true, fill = true)
        val ListRow = FocusIndicators(fill = true)
        val Button = FocusIndicators(fill = true)
        val Pill = FocusIndicators(fill = true)
        val Subtle = FocusIndicators(fill = true)
        val Ring = FocusIndicators(ring = true)
        val None = FocusIndicators()
        val Default = ListRow
    }
}

/**
 * Draws the focus visuals [indicators] names. Focus is the only state that fills: [selected] marks
 * the current item with the stripe alone, and draws nothing when [indicators] has no stripe.
 */
@Composable
fun Modifier.argosyFocusIndicators(
    focused: Boolean,
    indicators: FocusIndicators = FocusIndicators.Default,
    selected: Boolean = false,
    tint: Color? = null,
    liftDp: Dp = 6.dp,
    ringColor: Color? = null,
    ringThickness: Dp = 2.dp,
    stripeColor: Color? = null,
    stripeWidth: Dp = 4.dp,
    fillAlpha: Float = 0.18f,
    shape: Shape = RectangleShape,
    alphaSpec: AnimationSpec<Float>? = null,
): Modifier {
    val theme = LocalArgosyTheme.current
    val palette = LocalActiveGamePalette.current
    val effectiveTint = tint ?: palette.firstOrNull() ?: theme.focusAccent
    return this then ArgosyFocusIndicatorsElement(
        focused = focused,
        indicators = indicators,
        selected = selected,
        tint = effectiveTint,
        liftDp = liftDp,
        ringColor = ringColor ?: effectiveTint,
        ringThickness = ringThickness,
        stripeColor = stripeColor ?: effectiveTint,
        stripeWidth = stripeWidth,
        fillAlpha = fillAlpha,
        shape = shape,
        spec = alphaSpec ?: Motion.focusSpring,
    )
}

private data class ArgosyFocusIndicatorsElement(
    val focused: Boolean,
    val indicators: FocusIndicators,
    val selected: Boolean,
    val tint: Color,
    val liftDp: Dp,
    val ringColor: Color,
    val ringThickness: Dp,
    val stripeColor: Color,
    val stripeWidth: Dp,
    val fillAlpha: Float,
    val shape: Shape,
    val spec: AnimationSpec<Float>,
) : ModifierNodeElement<ArgosyFocusIndicatorsNode>() {
    override fun create() = ArgosyFocusIndicatorsNode(
        focused, indicators, selected, tint, liftDp, ringColor, ringThickness,
        stripeColor, stripeWidth, fillAlpha, shape, spec
    )

    override fun update(node: ArgosyFocusIndicatorsNode) = node.update(
        focused, indicators, selected, tint, liftDp, ringColor, ringThickness,
        stripeColor, stripeWidth, fillAlpha, shape, spec
    )
}

/**
 * The focus visuals as a node rather than a composable, so the springs run in the draw phase. A
 * focus change retargets the animatables and invalidates draw; nothing here recomposes, and the
 * modifier chain is built once instead of being rebuilt from the animated values each frame.
 */
private class ArgosyFocusIndicatorsNode(
    private var focused: Boolean,
    private var indicators: FocusIndicators,
    private var selected: Boolean,
    private var tint: Color,
    private var liftDp: Dp,
    private var ringColor: Color,
    private var ringThickness: Dp,
    private var stripeColor: Color,
    private var stripeWidth: Dp,
    private var fillAlpha: Float,
    private var shape: Shape,
    private var spec: AnimationSpec<Float>,
) : Modifier.Node(), DrawModifierNode {

    private val lift = Animatable(0f)
    private val scale = Animatable(1f)
    private val halo = Animatable(0f)
    private val ring = Animatable(0f)
    private val fill = Animatable(0f)
    private val stripe = Animatable(0f)

    private var targetLift = 0f
    private var targetScale = 1f
    private var targetHalo = 0f
    private var targetRing = 0f
    private var targetFill = 0f
    private var targetStripe = 0f

    override fun onAttach() {
        retarget(animate = false)
    }

    fun update(
        focused: Boolean,
        indicators: FocusIndicators,
        selected: Boolean,
        tint: Color,
        liftDp: Dp,
        ringColor: Color,
        ringThickness: Dp,
        stripeColor: Color,
        stripeWidth: Dp,
        fillAlpha: Float,
        shape: Shape,
        spec: AnimationSpec<Float>,
    ) {
        this.focused = focused
        this.indicators = indicators
        this.selected = selected
        this.tint = tint
        this.liftDp = liftDp
        this.ringColor = ringColor
        this.ringThickness = ringThickness
        this.stripeColor = stripeColor
        this.stripeWidth = stripeWidth
        this.fillAlpha = fillAlpha
        this.shape = shape
        this.spec = spec
        retarget(animate = true)
    }

    private fun retarget(animate: Boolean) {
        val liftTarget = if (focused && indicators.lift) -liftDp.value else 0f
        val scaleTarget = if (focused && indicators.lift) 1.04f else 1f
        val haloTarget = if (focused && indicators.halo) 1f else 0f
        val ringTarget = if (focused && indicators.ring) 1f else 0f
        val fillTarget = if (focused && indicators.fill) fillAlpha else 0f
        val stripeTarget = if ((focused || selected) && indicators.stripe) 1f else 0f

        if (liftTarget != targetLift) {
            targetLift = liftTarget
            drive(lift, liftTarget, animate)
        }
        if (scaleTarget != targetScale) {
            targetScale = scaleTarget
            drive(scale, scaleTarget, animate)
        }
        if (haloTarget != targetHalo) {
            targetHalo = haloTarget
            drive(halo, haloTarget, animate)
        }
        if (ringTarget != targetRing) {
            targetRing = ringTarget
            drive(ring, ringTarget, animate)
        }
        if (fillTarget != targetFill) {
            targetFill = fillTarget
            drive(fill, fillTarget, animate)
        }
        if (stripeTarget != targetStripe) {
            targetStripe = stripeTarget
            drive(stripe, stripeTarget, animate)
        }
    }

    private fun drive(animatable: Animatable<Float, *>, target: Float, animate: Boolean) {
        if (!animate) {
            coroutineScope.launch { animatable.snapTo(target) }
            return
        }
        coroutineScope.launch { animatable.animateTo(target, spec) }
    }

    override fun ContentDrawScope.draw() {
        val liftPx = lift.value.dp.toPx()
        val scaleValue = scale.value
        val haloAlpha = halo.value
        val ringAlpha = ring.value
        val fillAlphaValue = fill.value
        val stripeAlpha = stripe.value
        val pivot = center

        withTransform({
            translate(0f, liftPx)
            scale(scaleValue, scaleValue, pivot)
        }) {
            if (indicators.halo && haloAlpha > 0f) {
                val maxRadius = maxOf(size.width, size.height) * 0.9f
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to tint.copy(alpha = 0.55f * haloAlpha),
                            0.45f to tint.copy(alpha = 0.14f * haloAlpha),
                            0.85f to Color.Transparent,
                        ),
                        center = pivot,
                        radius = maxRadius,
                    ),
                    radius = maxRadius,
                    center = pivot,
                )
            }
            if (indicators.fill && fillAlphaValue > 0f) {
                drawFocusOutline(
                    shape.createOutline(size, layoutDirection, this),
                    tint.copy(alpha = fillAlphaValue)
                )
            }
            if (indicators.ring && ringAlpha > 0f) {
                drawFocusRing(
                    shape.createOutline(size, layoutDirection, this),
                    ringColor.copy(alpha = ringAlpha),
                    ringThickness.toPx()
                )
            }
            if (indicators.stripe && stripeAlpha > 0f) {
                val w = stripeWidth.toPx()
                drawRoundRect(
                    color = stripeColor.copy(alpha = stripeAlpha),
                    topLeft = Offset(0f, size.height * 0.18f),
                    size = Size(w, size.height * 0.64f),
                    cornerRadius = CornerRadius(w / 2f, w / 2f),
                )
            }
            this@draw.drawContent()
        }
    }
}

/**
 * The underline that marks the current tab of a tab row: a [thickness] bar along the bottom edge,
 * inset by [inset] on each side and by no more than a quarter of the width.
 */
fun Modifier.currentTabUnderline(visible: Boolean, color: Color, thickness: Dp, inset: Dp): Modifier {
    if (!visible) return this
    return drawBehind {
        val h = thickness.toPx()
        val side = inset.toPx().coerceAtMost(size.width / 4f)
        drawRoundRect(
            color = color,
            topLeft = Offset(side, size.height - h),
            size = Size(size.width - side * 2f, h),
            cornerRadius = CornerRadius(h / 2f, h / 2f),
        )
    }
}

private fun DrawScope.drawFocusRing(outline: Outline, color: Color, widthPx: Float) {
    val half = widthPx / 2f
    val stroke = Stroke(width = widthPx)
    when (outline) {
        is Outline.Rectangle -> drawRect(
            color = color,
            topLeft = Offset(outline.rect.left + half, outline.rect.top + half),
            size = Size(
                (outline.rect.width - widthPx).coerceAtLeast(0f),
                (outline.rect.height - widthPx).coerceAtLeast(0f)
            ),
            style = stroke,
        )
        is Outline.Rounded -> drawRoundRect(
            color = color,
            topLeft = Offset(outline.roundRect.left + half, outline.roundRect.top + half),
            size = Size(
                (outline.roundRect.width - widthPx).coerceAtLeast(0f),
                (outline.roundRect.height - widthPx).coerceAtLeast(0f)
            ),
            cornerRadius = CornerRadius(
                (outline.roundRect.topLeftCornerRadius.x - half).coerceAtLeast(0f),
                (outline.roundRect.topLeftCornerRadius.y - half).coerceAtLeast(0f)
            ),
            style = stroke,
        )
        is Outline.Generic -> drawPath(path = outline.path, color = color, style = stroke)
    }
}

private fun DrawScope.drawFocusOutline(outline: Outline, color: Color) {
    when (outline) {
        is Outline.Rectangle -> drawRect(
            color = color,
            topLeft = Offset(outline.rect.left, outline.rect.top),
            size = Size(outline.rect.width, outline.rect.height),
        )
        is Outline.Rounded -> drawRoundRect(
            color = color,
            topLeft = Offset(outline.roundRect.left, outline.roundRect.top),
            size = Size(outline.roundRect.width, outline.roundRect.height),
            cornerRadius = CornerRadius(outline.roundRect.topLeftCornerRadius.x, outline.roundRect.topLeftCornerRadius.y),
        )
        is Outline.Generic -> drawPath(path = outline.path, color = color)
    }
}
