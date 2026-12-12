package com.ziadzero.hyperedge.xposed.overlay

import android.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath

/**
 * Converts a Compose [ImageVector] into a framework [Path].
 *
 * The indicator is a plain View drawing on a Canvas, so it cannot use Compose painters. The icons
 * already ship in this module (`HyperIcons` via `ActionMetadata`), and an ImageVector is just data,
 * so walking its nodes avoids shipping a second set of drawables or glyph font.
 */
internal object VectorPathConverter {

    /** Builds [out] as the icon drawn inside a [sizePx] square whose top-left is (left, top). */
    fun buildPath(icon: ImageVector, out: Path, left: Float, top: Float, sizePx: Float) {
        out.reset()
        val vw = if (icon.viewportWidth > 0f) icon.viewportWidth else 24f
        val vh = if (icon.viewportHeight > 0f) icon.viewportHeight else 24f
        val scale = sizePx / maxOf(vw, vh)
        walk(icon.root, out, left, top, scale)
    }

    private fun walk(
        group: VectorGroup,
        out: Path,
        left: Float,
        top: Float,
        scale: Float,
    ) {
        for (node in group) {
            when (node) {
                is VectorPath -> appendNodes(out, node.pathData, left, top, scale)
                is VectorGroup -> walk(node, out, left, top, scale)
                else -> Unit
            }
        }
    }

    private fun appendNodes(
        out: Path,
        nodes: List<PathNode>,
        left: Float,
        top: Float,
        scale: Float,
    ) {
        var lastX = 0f
        var lastY = 0f
        fun px(x: Float) = left + x * scale
        fun py(y: Float) = top + y * scale

        for (node in nodes) {
            when (node) {
                is PathNode.MoveTo -> {
                    out.moveTo(px(node.x), py(node.y))
                    lastX = node.x
                    lastY = node.y
                }
                is PathNode.LineTo -> {
                    out.lineTo(px(node.x), py(node.y))
                    lastX = node.x
                    lastY = node.y
                }
                is PathNode.HorizontalTo -> {
                    out.lineTo(px(node.x), py(lastY))
                    lastX = node.x
                }
                is PathNode.VerticalTo -> {
                    out.lineTo(px(lastX), py(node.y))
                    lastY = node.y
                }
                is PathNode.CurveTo -> {
                    out.cubicTo(
                        px(node.x1), py(node.y1),
                        px(node.x2), py(node.y2),
                        px(node.x3), py(node.y3),
                    )
                    lastX = node.x3
                    lastY = node.y3
                }
                is PathNode.ReflectiveCurveTo -> {
                    out.quadTo(px(node.x1), py(node.y1), px(node.x2), py(node.y2))
                    lastX = node.x2
                    lastY = node.y2
                }
                is PathNode.QuadTo -> {
                    out.quadTo(px(node.x1), py(node.y1), px(node.x2), py(node.y2))
                    lastX = node.x2
                    lastY = node.y2
                }
                is PathNode.ReflectiveQuadTo -> {
                    out.quadTo(px(lastX), py(lastY), px(node.x), py(node.y))
                    lastX = node.x
                    lastY = node.y
                }
                // Arc segments are rare in these glyphs; a straight chord keeps the shape readable.
                is PathNode.ArcTo -> {
                    out.lineTo(px(node.horizontalEllipseRadius), py(node.verticalEllipseRadius))
                }
                is PathNode.Close -> out.close()
                else -> Unit
            }
        }
    }
}
