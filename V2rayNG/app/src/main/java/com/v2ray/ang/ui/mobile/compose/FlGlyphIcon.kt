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
import kotlin.math.min

/**
 * The four FlClash dock glyphs, drawn the way FlClash's GlyphPainter draws them at fill = 1:
 * filled body shapes, details cut out of them, and handle lines stroked on top.
 *
 * Shapes are on FlClash's 24 x 24 grid, so a glyph scales as a whole and keeps its stroke widths.
 */
enum class FlGlyph { Dashboard, Proxies, Profiles, Tools }

private const val GLYPH_GRID = 24f
private const val GLYPH_STROKE = 1.8f
private const val GLYPH_LINE_STROKE = 2.2f

private class GlyphVertex(val x: Float, val y: Float, val radius: Float = 0f)

private class GlyphPaths(val body: List<Path>, val details: List<Path>, val lines: List<Path>)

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
