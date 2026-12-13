package pl.local.withingsbridge.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import pl.local.withingsbridge.R

/**
 * Whole-body figure drawn as scalable vector geometry (no bitmap). The figure is a single closed
 * contour, so the fill and glow are uniform: no region is highlighted and no segment is implied.
 *
 * Coordinates are in "figure units": x is measured from the vertical centre line, y from the top,
 * and the figure is 100 units tall (about 7.5 head heights).
 */
internal object BodyFigure {
    /** One cubic segment of the right-hand outline, walked from the neck down to the crotch. */
    data class Cubic(val c1x: Float, val c1y: Float, val c2x: Float, val c2y: Float, val x: Float, val y: Float)

    const val START_X = 2.6f
    const val START_Y = 15.2f
    const val WIDTH_UNITS = 46f

    val rightSide: List<Cubic> = listOf(
        Cubic(5.9f, 16.0f, 10.3f, 16.8f, 14.0f, 18.6f),      // trapezius slope to the shoulder
        Cubic(16.9f, 19.6f, 18.2f, 22.5f, 18.9f, 26.0f),    // deltoid and upper arm
        Cubic(20.0f, 31.0f, 21.2f, 36.0f, 22.4f, 41.0f),    // forearm outwards
        Cubic(23.2f, 44.5f, 24.8f, 47.0f, 25.8f, 50.5f),    // wrist to the back of the hand
        Cubic(26.4f, 52.6f, 26.0f, 54.4f, 24.4f, 54.6f),    // fingers
        Cubic(23.0f, 54.8f, 21.8f, 53.0f, 21.2f, 51.4f),    // inside of the hand
        Cubic(20.4f, 48.8f, 19.0f, 46.0f, 17.8f, 42.8f),    // inner forearm
        Cubic(16.2f, 38.0f, 14.8f, 33.0f, 13.8f, 28.4f),    // inner upper arm to the armpit
        Cubic(11.6f, 26.0f, 10.6f, 24.6f, 10.2f, 23.0f),    // side of the chest
        Cubic(9.6f, 30.0f, 9.0f, 38.0f, 9.4f, 44.0f),       // ribcage to the waist
        Cubic(9.8f, 48.0f, 11.4f, 50.0f, 11.8f, 54.0f),     // waist to the hip
        Cubic(12.2f, 60.0f, 11.0f, 68.0f, 9.8f, 74.0f),     // thigh and knee (outer)
        Cubic(9.2f, 78.0f, 9.6f, 82.0f, 8.4f, 87.0f),       // calf (outer)
        Cubic(7.6f, 90.5f, 7.2f, 94.0f, 7.2f, 96.6f),       // ankle (outer)
        Cubic(7.4f, 98.6f, 8.6f, 99.6f, 8.8f, 100.0f),      // outer edge of the foot
        Cubic(7.4f, 100.2f, 4.2f, 100.2f, 2.8f, 99.8f),     // sole of the foot
        Cubic(2.6f, 98.0f, 2.8f, 96.0f, 3.2f, 94.0f),       // ankle (inner)
        Cubic(3.6f, 88.0f, 3.4f, 83.0f, 3.2f, 78.0f),       // calf (inner)
        Cubic(3.0f, 73.0f, 2.8f, 67.0f, 2.4f, 62.0f),       // knee and thigh (inner)
        Cubic(2.0f, 59.5f, 0.8f, 57.8f, 0.0f, 57.0f),       // crotch on the centre line
    )

    /** Closed outline of the body below the head, centred at [cx], [unit] pixels per figure unit. */
    fun bodyPath(cx: Float, unit: Float): Path {
        val path = Path()
        fun px(x: Float) = cx + x * unit
        fun py(y: Float) = y * unit
        path.moveTo(px(START_X), py(START_Y))
        rightSide.forEach { s -> path.cubicTo(px(s.c1x), py(s.c1y), px(s.c2x), py(s.c2y), px(s.x), py(s.y)) }
        // Walk back up the left side: the same curves reversed and mirrored.
        val knots = buildList {
            add(START_X to START_Y)
            rightSide.forEach { add(it.x to it.y) }
        }
        for (i in rightSide.indices.reversed()) {
            val s = rightSide[i]
            val to = knots[i]
            path.cubicTo(px(-s.c2x), py(s.c2y), px(-s.c1x), py(s.c1y), px(-to.first), py(to.second))
        }
        path.close()
        return path
    }

    fun headPath(cx: Float, unit: Float): Path = Path().apply {
        addOval(
            androidx.compose.ui.geometry.Rect(
                Offset(cx - 4.7f * unit, 1.0f * unit),
                Size(9.4f * unit, 12.2f * unit),
            ),
        )
    }

    /** Neck joins the head and the shoulder line; drawn as part of the body fill. */
    fun neckPath(cx: Float, unit: Float): Path = Path().apply {
        moveTo(cx - 2.6f * unit, 12.0f * unit)
        lineTo(cx + 2.6f * unit, 12.0f * unit)
        lineTo(cx + START_X * unit, START_Y * unit + 0.4f * unit)
        lineTo(cx - START_X * unit, START_Y * unit + 0.4f * unit)
        close()
    }
}

/**
 * Decorative whole-body figure. The tint follows the selected whole-body metric; the soft scan band
 * only moves vertically and never marks a body part.
 */
@Composable
internal fun BodySilhouette(glowColor: Color, glowAlpha: Float, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.body_silhouette_cd)
    val animated = rememberAnimationsEnabled()
    val tint by animateColorAsState(glowColor, tween(if (animated) 600 else 0), label = "bodyTint")
    val scan = if (animated) {
        val transition = rememberInfiniteTransition(label = "bodyScan")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
            label = "bodyScanPos",
        )
        value
    } else {
        -1f
    }
    Canvas(modifier.semantics { contentDescription = description }) {
        val unit = size.height / 101f
        val cx = size.width / 2f
        val aura = Brush.radialGradient(
            listOf(tint.copy(alpha = glowAlpha * 0.45f), Color.Transparent),
            center = Offset(cx, size.height * 0.5f),
            radius = size.height * 0.62f,
        )
        drawCircle(aura, radius = size.height * 0.62f, center = Offset(cx, size.height * 0.5f))

        val body = BodyFigure.bodyPath(cx, unit)
        val head = BodyFigure.headPath(cx, unit)
        val neck = BodyFigure.neckPath(cx, unit)
        val fill = Brush.verticalGradient(
            0f to tint.copy(alpha = 0.34f),
            0.55f to tint.copy(alpha = 0.16f),
            1f to tint.copy(alpha = 0.05f),
            startY = 0f,
            endY = size.height,
        )
        val glowStroke = Stroke(width = unit * 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val lineStroke = Stroke(width = unit * 0.9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val edge = Brush.verticalGradient(listOf(Color(0xFFE8FFFF), tint, tint.copy(alpha = 0.7f)), startY = 0f, endY = size.height)

        listOf(head, neck, body).forEach { drawPath(it, fill) }
        listOf(head, body).forEach { drawPath(it, tint.copy(alpha = glowAlpha * 0.35f), style = glowStroke) }
        listOf(head, body).forEach { drawPath(it, edge, style = lineStroke) }

        // Faint centre line, a purely decorative cue for symmetry.
        drawLine(
            tint.copy(alpha = 0.22f),
            Offset(cx, 16f * unit),
            Offset(cx, 56f * unit),
            strokeWidth = unit * 0.5f,
            cap = StrokeCap.Round,
        )

        if (scan >= 0f) {
            val y = size.height * scan
            val band = size.height * 0.12f
            clipPath(Path().apply { addPath(body); addPath(head); addPath(neck) }) {
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, tint.copy(alpha = 0.32f), Color.Transparent),
                        startY = y - band,
                        endY = y + band,
                    ),
                    topLeft = Offset(0f, y - band),
                    size = Size(size.width, band * 2),
                )
            }
        }
    }
}
