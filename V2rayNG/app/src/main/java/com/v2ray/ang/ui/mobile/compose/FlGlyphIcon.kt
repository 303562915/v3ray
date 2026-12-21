package com.v2ray.ang.ui.mobile.compose

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.min

/**
 * FlClash's glyphs, drawn the way FlClash's GlyphPainter draws them at fill = 1: filled body
 * shapes, details cut out of them, and handle lines stroked on top.
 *
 * Shapes are on FlClash's 24 x 24 grid, so a glyph scales as a whole and keeps its stroke widths.
 */
enum class FlGlyph {
    Dashboard, Proxies, Profiles, Tools,
    Sun, PureBlack, Palette, Layers, Motion, LiquidGlass,
    Rules, AppsList, Filter, Bolt, Paintbrush, Connections, Settings, Logs, Info
}

private const val GLYPH_GRID = 24f
private const val GLYPH_STROKE = 1.8f
private const val GLYPH_LINE_STROKE = 2.2f

private class GlyphVertex(val x: Float, val y: Float, val radius: Float = 0f)

private class GlyphPaths(
    val body: List<Path>,
    val details: List<Path>,
    val lines: List<Path>,
    val solidDetails: List<Path> = emptyList(),
)

private fun svgPath(data: String): Path = PathParser().parsePathString(data).toPath()

private fun arc(
    cx: Float,
    cy: Float,
    radius: Float,
    startRadians: Float,
    sweepRadians: Float,
): Path = Path().apply {
    addArc(
        Rect(cx - radius, cy - radius, cx + radius, cy + radius),
        Math.toDegrees(startRadians.toDouble()).toFloat(),
        Math.toDegrees(sweepRadians.toDouble()).toFloat()
    )
}

private fun roundBox(left: Float, top: Float, right: Float, bottom: Float, radius: Float): Path =
    Path().apply {
        val corner = CornerRadius(radius, radius)
        addRoundRect(
            RoundRect(
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                topLeftCornerRadius = corner,
                topRightCornerRadius = corner,
                bottomRightCornerRadius = corner,
                bottomLeftCornerRadius = corner
            )
        )
    }

private fun circle(cx: Float, cy: Float, radius: Float): Path =
    Path().apply { addOval(Rect(cx - radius, cy - radius, cx + radius, cy + radius)) }

private fun oval(left: Float, top: Float, right: Float, bottom: Float): Path =
    Path().apply { addOval(Rect(left, top, right, bottom)) }

private fun link(from: Offset, to: Offset, radius: Float): Path {
    val dx = to.x - from.x
    val dy = to.y - from.y
    val distance = kotlin.math.hypot(dx, dy)
    if (distance == 0f) return Path()
    val inset = (radius + GLYPH_STROKE) / distance
    return Path().apply {
        moveTo(from.x + dx * inset, from.y + dy * inset)
        lineTo(to.x - dx * inset, to.y - dy * inset)
    }
}

private fun corner(vertices: List<GlyphVertex>, index: Int): Pair<Offset, Offset> {
    val count = vertices.size
    val vertex = Offset(vertices[index].x, vertices[index].y)
    val previousVertex = vertices[(index - 1 + count) % count]
    val nextVertex = vertices[(index + 1) % count]
    val previous = Offset(previousVertex.x, previousVertex.y)
    val next = Offset(nextVertex.x, nextVertex.y)
    val toPrevious = previous - vertex
    val toNext = next - vertex
    val radius = vertices[index].radius
    val enter = vertex + toPrevious / toPrevious.getDistance() *
        min(radius, toPrevious.getDistance() / 2f)
    val exit = vertex + toNext / toNext.getDistance() *
        min(radius, toNext.getDistance() / 2f)
    return enter to exit
}

/** Port of FlClash's GlyphPolyline: each vertex rounds into its neighbours by its own radius. */
private fun polyline(vertices: List<GlyphVertex>, closed: Boolean = false): Path {
    val path = Path()
    val count = vertices.size
    if (count == 0) return path
    val first = if (closed) corner(vertices, 0).second else Offset(vertices[0].x, vertices[0].y)
    path.moveTo(first.x, first.y)
    val last = if (closed) count else count - 1
    for (index in 1..last) {
        val vertex = vertices[index % count]
        if (!closed && index == count - 1) {
            path.lineTo(vertex.x, vertex.y)
            break
        }
        val (enter, exit) = corner(vertices, index % count)
        path.lineTo(enter.x, enter.y)
        path.quadraticTo(vertex.x, vertex.y, exit.x, exit.y)
    }
    if (closed) path.close()
    return path
}

private val glyphPaths: Map<FlGlyph, GlyphPaths> = mapOf(
    FlGlyph.Dashboard to GlyphPaths(
        body = listOf(
            roundBox(3.5f, 3.5f, 10.5f, 11.5f, 2f),
            roundBox(13.5f, 3.5f, 20.5f, 9.5f, 2f),
            roundBox(3.5f, 14.5f, 10.5f, 20.5f, 2f),
            roundBox(13.5f, 12.5f, 20.5f, 20.5f, 2f),
        ),
        details = emptyList(),
        lines = emptyList(),
    ),
    FlGlyph.Proxies to GlyphPaths(
        body = listOf(circle(12f, 12f, 8.8f)),
        details = listOf(
            oval(8.2f, 3.2f, 15.8f, 20.8f),
            polyline(listOf(GlyphVertex(3.2f, 12f), GlyphVertex(20.8f, 12f))),
        ),
        lines = emptyList(),
    ),
    FlGlyph.Profiles to GlyphPaths(
        body = listOf(
            polyline(
                listOf(
                    GlyphVertex(5f, 3f, 2.5f),
                    GlyphVertex(13.5f, 3f, 1f),
                    GlyphVertex(19f, 8.5f, 1f),
                    GlyphVertex(19f, 21f, 2.5f),
                    GlyphVertex(5f, 21f, 2.5f),
                ),
                closed = true,
            )
        ),
        details = listOf(
            polyline(
                listOf(
                    GlyphVertex(13.5f, 3.2f),
                    GlyphVertex(13.5f, 8.5f, 1.5f),
                    GlyphVertex(18.8f, 8.5f),
                )
            ),
            polyline(listOf(GlyphVertex(8.5f, 12.5f), GlyphVertex(15.5f, 12.5f))),
            polyline(listOf(GlyphVertex(8.5f, 16f), GlyphVertex(13f, 16f))),
        ),
        lines = emptyList(),
    ),
    FlGlyph.Tools to GlyphPaths(
        body = listOf(roundBox(3f, 7f, 21f, 20f, 2.8f)),
        details = listOf(
            polyline(listOf(GlyphVertex(3.2f, 12.6f), GlyphVertex(9.6f, 12.6f))),
            polyline(listOf(GlyphVertex(14.4f, 12.6f), GlyphVertex(20.8f, 12.6f))),
            roundBox(10.4f, 11f, 13.6f, 14.4f, 1f),
        ),
        lines = listOf(
            polyline(
                listOf(
                    GlyphVertex(9f, 7f),
                    GlyphVertex(9f, 4.6f, 1.4f),
                    GlyphVertex(15f, 4.6f, 1.4f),
                    GlyphVertex(15f, 7f),
                )
            )
        ),
    ),
    FlGlyph.Sun to GlyphPaths(
        body = listOf(circle(12f, 12f, 4f)),
        details = emptyList(),
        lines = listOf(
            polyline(listOf(GlyphVertex(12f, 2.9f), GlyphVertex(12f, 4.4f))),
            polyline(listOf(GlyphVertex(12f, 19.6f), GlyphVertex(12f, 21.1f))),
            polyline(listOf(GlyphVertex(2.9f, 12f), GlyphVertex(4.4f, 12f))),
            polyline(listOf(GlyphVertex(19.6f, 12f), GlyphVertex(21.1f, 12f))),
            polyline(listOf(GlyphVertex(5.57f, 5.57f), GlyphVertex(6.63f, 6.63f))),
            polyline(listOf(GlyphVertex(18.43f, 5.57f), GlyphVertex(17.37f, 6.63f))),
            polyline(listOf(GlyphVertex(5.57f, 18.43f), GlyphVertex(6.63f, 17.37f))),
            polyline(listOf(GlyphVertex(18.43f, 18.43f), GlyphVertex(17.37f, 17.37f))),
        ),
    ),
    FlGlyph.PureBlack to GlyphPaths(
        body = listOf(roundBox(3f, 3.5f, 21f, 16.5f, 2.5f)),
        details = emptyList(),
        lines = listOf(
            polyline(listOf(GlyphVertex(12f, 16.5f), GlyphVertex(12f, 20.4f))),
            polyline(listOf(GlyphVertex(8f, 20.4f), GlyphVertex(16f, 20.4f))),
        ),
        solidDetails = listOf(
            svgPath(
                "M7 6H17A1.5 1.5 0 0 1 18.5 7.5V12.5A1.5 1.5 0 0 1 17 14H7" +
                    "A1.5 1.5 0 0 1 5.5 12.5V7.5A1.5 1.5 0 0 1 7 6Z"
            )
        ),
    ),
    FlGlyph.Palette to GlyphPaths(
        body = listOf(
            svgPath(
                "M20.59 13.9A8.8 8.8 0 1 0 13.9 20.59A1.2 1.2 0 0 0 14.83 19.28" +
                    "A4 4 0 0 1 19.28 14.83A1.2 1.2 0 0 0 20.59 13.9Z"
            )
        ),
        details = emptyList(),
        lines = emptyList(),
        solidDetails = listOf(
            circle(7.54f, 13.89f, 1.4f),
            circle(7.96f, 9.32f, 1.4f),
            circle(12f, 7.15f, 1.4f),
            circle(16.04f, 9.32f, 1.4f),
        ),
    ),
    FlGlyph.Layers to GlyphPaths(
        body = listOf(
            polyline(
                listOf(
                    GlyphVertex(12f, 3f, 1.5f),
                    GlyphVertex(20.8f, 7.6f, 1.2f),
                    GlyphVertex(12f, 12.2f, 1.5f),
                    GlyphVertex(3.2f, 7.6f, 1.2f),
                ),
                closed = true,
            )
        ),
        details = emptyList(),
        lines = listOf(
            polyline(
                listOf(
                    GlyphVertex(3.2f, 12f),
                    GlyphVertex(12f, 16.6f, 1.5f),
                    GlyphVertex(20.8f, 12f),
                )
            ),
            polyline(
                listOf(
                    GlyphVertex(3.2f, 16.4f),
                    GlyphVertex(12f, 21f, 1.5f),
                    GlyphVertex(20.8f, 16.4f),
                )
            ),
        ),
    ),
    FlGlyph.Motion to GlyphPaths(
        body = listOf(circle(15.6f, 12f, 5.3f)),
        details = emptyList(),
        lines = listOf(
            polyline(listOf(GlyphVertex(4.4f, 8f), GlyphVertex(7.6f, 8f))),
            polyline(listOf(GlyphVertex(2.9f, 12f), GlyphVertex(6.5f, 12f))),
            polyline(listOf(GlyphVertex(4.4f, 16f), GlyphVertex(7.6f, 16f))),
        ),
    ),
    FlGlyph.LiquidGlass to GlyphPaths(
        body = listOf(
            svgPath(
                "M12 3.4C14.6 6.2 18.4 10.2 18.4 14.4A6.4 6.4 0 0 1 5.6 14.4" +
                    "C5.6 10.2 9.4 6.2 12 3.4Z"
            )
        ),
        details = listOf(
            arc(12f, 14.4f, 3.4f, (Math.PI * 0.6).toFloat(), (Math.PI * 0.36).toFloat())
        ),
        lines = emptyList(),
    ),
    FlGlyph.Rules to GlyphPaths(
        body = listOf(roundBox(3f, 4f, 21f, 20f, 3f)),
        details = listOf(
            polyline(listOf(GlyphVertex(10.8f, 8f), GlyphVertex(17.2f, 8f))),
            polyline(listOf(GlyphVertex(10.8f, 12f), GlyphVertex(17.2f, 12f))),
            polyline(listOf(GlyphVertex(10.8f, 16f), GlyphVertex(17.2f, 16f))),
        ),
        lines = emptyList(),
        solidDetails = listOf(
            circle(7f, 8f, 1.1f),
            circle(7f, 12f, 1.1f),
            circle(7f, 16f, 1.1f),
        ),
    ),
    FlGlyph.AppsList to GlyphPaths(
        body = listOf(
            roundBox(3.5f, 3.3f, 6.9f, 6.7f, 1f),
            roundBox(3.5f, 10.3f, 6.9f, 13.7f, 1f),
            roundBox(3.5f, 17.3f, 6.9f, 20.7f, 1f),
        ),
        details = emptyList(),
        lines = listOf(
            polyline(listOf(GlyphVertex(10.5f, 5f), GlyphVertex(20.5f, 5f))),
            polyline(listOf(GlyphVertex(10.5f, 12f), GlyphVertex(20.5f, 12f))),
            polyline(listOf(GlyphVertex(10.5f, 19f), GlyphVertex(20.5f, 19f))),
        ),
    ),
    FlGlyph.Filter to GlyphPaths(
        body = emptyList(),
        details = emptyList(),
        lines = listOf(
            polyline(listOf(GlyphVertex(4f, 7f), GlyphVertex(20f, 7f))),
            polyline(listOf(GlyphVertex(7f, 12f), GlyphVertex(17f, 12f))),
            polyline(listOf(GlyphVertex(10f, 17f), GlyphVertex(14f, 17f))),
        ),
    ),
    FlGlyph.Bolt to GlyphPaths(
        body = listOf(
            polyline(
                listOf(
                    GlyphVertex(8.4f, 2.8f, 2f),
                    GlyphVertex(16.8f, 2.8f, 2f),
                    GlyphVertex(13.8f, 9.4f, 1.2f),
                    GlyphVertex(19.2f, 9.4f, 2.2f),
                    GlyphVertex(9.4f, 21.2f, 4.2f),
                    GlyphVertex(11f, 13.6f, 1.2f),
                    GlyphVertex(5.2f, 13.6f, 2.2f),
                ),
                closed = true,
            )
        ),
        details = emptyList(),
        lines = emptyList(),
    ),
    FlGlyph.Paintbrush to GlyphPaths(
        body = listOf(
            polyline(
                listOf(
                    GlyphVertex(9.1f, 10.51f, 1.2f),
                    GlyphVertex(13.49f, 14.9f, 1.2f),
                    GlyphVertex(9.95f, 18.43f, 3.6f),
                    GlyphVertex(4.08f, 20.2f, 1f),
                    GlyphVertex(5.57f, 14.05f, 3.6f),
                ),
                closed = true,
            ),
            polyline(
                listOf(
                    GlyphVertex(12.64f, 8.96f, 0.6f),
                    GlyphVertex(15.04f, 11.36f, 0.6f),
                    GlyphVertex(21.4f, 5f, 1.7f),
                    GlyphVertex(19f, 2.6f, 1.7f),
                ),
                closed = true,
            ),
        ),
        details = emptyList(),
        lines = emptyList(),
    ),
    FlGlyph.Connections to GlyphPaths(
        body = listOf(
            circle(12f, 5.2f, 2.4f),
            circle(5.2f, 17.6f, 2.4f),
            circle(18.8f, 17.6f, 2.4f),
        ),
        details = emptyList(),
        lines = listOf(
            link(Offset(12f, 5.2f), Offset(5.2f, 17.6f), 2.4f),
            link(Offset(12f, 5.2f), Offset(18.8f, 17.6f), 2.4f),
            link(Offset(5.2f, 17.6f), Offset(18.8f, 17.6f), 2.4f),
        ),
    ),
    FlGlyph.Settings to GlyphPaths(
        body = listOf(
            polyline(
                listOf(
                    GlyphVertex(9.87f, 5.44f, 0.6f),
                    GlyphVertex(10.09f, 3f, 0.9f),
                    GlyphVertex(13.91f, 3f, 0.9f),
                    GlyphVertex(14.13f, 5.44f, 0.6f),
                    GlyphVertex(16.62f, 6.87f, 0.6f),
                    GlyphVertex(18.84f, 5.84f, 0.9f),
                    GlyphVertex(20.75f, 9.16f, 0.9f),
                    GlyphVertex(18.75f, 10.57f, 0.6f),
                    GlyphVertex(18.75f, 13.43f, 0.6f),
                    GlyphVertex(20.75f, 14.84f, 0.9f),
                    GlyphVertex(18.84f, 18.16f, 0.9f),
                    GlyphVertex(16.62f, 17.13f, 0.6f),
                    GlyphVertex(14.13f, 18.56f, 0.6f),
                    GlyphVertex(13.91f, 21f, 0.9f),
                    GlyphVertex(10.09f, 21f, 0.9f),
                    GlyphVertex(9.87f, 18.56f, 0.6f),
                    GlyphVertex(7.38f, 17.13f, 0.6f),
                    GlyphVertex(5.16f, 18.16f, 0.9f),
                    GlyphVertex(3.25f, 14.84f, 0.9f),
                    GlyphVertex(5.25f, 13.43f, 0.6f),
                    GlyphVertex(5.25f, 10.57f, 0.6f),
                    GlyphVertex(3.25f, 9.16f, 0.9f),
                    GlyphVertex(5.16f, 5.84f, 0.9f),
                    GlyphVertex(7.38f, 6.87f, 0.6f),
                ),
                closed = true,
            )
        ),
        details = listOf(circle(12f, 12f, 3f)),
        lines = emptyList(),
    ),
    FlGlyph.Logs to GlyphPaths(
        body = listOf(
            roundBox(3f, 4.5f, 21f, 19.5f, 3.5f),
            polyline(
                listOf(
                    GlyphVertex(7.3f, 9.3f),
                    GlyphVertex(9.9f, 11.9f, 0.4f),
                    GlyphVertex(7.3f, 14.5f),
                )
            ),
            polyline(listOf(GlyphVertex(12.2f, 14.5f), GlyphVertex(16.2f, 14.5f))),
        ),
        details = emptyList(),
        lines = emptyList(),
    ),
    FlGlyph.Info to GlyphPaths(
        body = listOf(circle(12f, 12f, 8.8f)),
        details = listOf(
            polyline(listOf(GlyphVertex(12f, 11.8f), GlyphVertex(12f, 16.7f)))
        ),
        lines = emptyList(),
        solidDetails = listOf(circle(12f, 7.5f, 1.4f)),
    ),
)

@Composable
fun FlGlyphIcon(
    glyph: FlGlyph,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) { drawFlGlyph(glyph, tint) }
}

private fun DrawScope.drawFlGlyph(glyph: FlGlyph, tint: Color) {
    val paths = glyphPaths.getValue(glyph)
    val scale = size.minDimension / GLYPH_GRID
    if (scale <= 0f) return
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(0f, 0f, size.width, size.height), Paint())
        canvas.scale(scale, scale)
        val fill = Paint().apply {
            color = tint
            style = PaintingStyle.Fill
            isAntiAlias = true
        }
        paths.body.forEach { canvas.drawPath(it, fill) }
        val solidCut = Paint().apply {
            color = tint
            style = PaintingStyle.Fill
            blendMode = BlendMode.Clear
            isAntiAlias = true
        }
        paths.solidDetails.forEach { canvas.drawPath(it, solidCut) }
        val cut = Paint().apply {
            color = tint
            style = PaintingStyle.Stroke
            strokeWidth = GLYPH_STROKE
            strokeCap = StrokeCap.Round
            strokeJoin = StrokeJoin.Round
            blendMode = BlendMode.Clear
            isAntiAlias = true
        }
        paths.details.forEach { canvas.drawPath(it, cut) }
        val bodyStroke = Paint().apply {
            color = tint
            style = PaintingStyle.Stroke
            strokeWidth = GLYPH_STROKE
            strokeCap = StrokeCap.Round
            strokeJoin = StrokeJoin.Round
            isAntiAlias = true
        }
        paths.body.forEach { canvas.drawPath(it, bodyStroke) }
        val line = Paint().apply {
            color = tint
            style = PaintingStyle.Stroke
            strokeWidth = GLYPH_LINE_STROKE
            strokeCap = StrokeCap.Round
            strokeJoin = StrokeJoin.Round
            isAntiAlias = true
        }
        paths.lines.forEach { canvas.drawPath(it, line) }
        canvas.restore()
    }
}
