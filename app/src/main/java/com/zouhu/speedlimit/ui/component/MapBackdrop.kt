package com.zouhu.speedlimit.ui.component

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import com.zouhu.speedlimit.ui.theme.LocalSlmColors

/**
 * 风格化矢量地图底纹（无真实瓦片时的纯几何降级背景）。
 * 仅绘制抽象路网、路线与定位点，不绘制任何虚构限速牌或电子眼，避免行车误导。
 */
@Composable
fun MapBackdrop(modifier: Modifier = Modifier) {
    val colors = LocalSlmColors.current
    Spacer(
        modifier = modifier.drawWithCache {
            val isLandscape = size.width > size.height
            // Portrait fills tightly along the 400x800 canvas; landscape bounds scale by height
            // so strokes do not blow up 2x and the focal location dot remains visible.
            val s = if (isLandscape) {
                minOf(size.height / 540f, size.width / 460f)
            } else {
                maxOf(size.width / 400f, size.height / 800f)
            }
            val ox = if (isLandscape) {
                size.width * 0.62f - 305f * s
            } else {
                (size.width - 400f * s) / 2f
            }
            val oy = if (isLandscape) {
                size.height * 0.66f - 620f * s
            } else {
                (size.height - 800f * s) / 2f
            }
            fun pt(x: Int, y: Int) = Offset(ox + x * s, oy + y * s)
            fun w(v: Number) = v.toFloat() * s

            val park = Path().apply {
                moveTo(pt(-20, 120).x, pt(-20, 120).y)
                quadraticTo(pt(140, 80).x, pt(140, 80).y, pt(240, 150).x, pt(240, 150).y)
                quadraticTo(pt(340, 220).x, pt(340, 220).y, pt(420, 120).x, pt(420, 120).y)
            }
            val roadMain1 = polyline(listOf(pt(300, -20), pt(285, 200), pt(330, 420), pt(300, 820)))
            val roadMain2 = polyline(listOf(pt(-20, 300), pt(180, 320), pt(320, 280), pt(420, 320)))
            val roadSub1 = polyline(listOf(pt(80, -20), pt(120, 260), pt(90, 500), pt(160, 820)))
            val roadSub2 = polyline(listOf(pt(-20, 580), pt(160, 560), pt(300, 600), pt(420, 560)))
            val route = polyline(listOf(pt(305, 820), pt(305, 440), pt(290, 280), pt(285, 200), pt(300, 60)))

            val parkStroke = Stroke(w(54), cap = StrokeCap.Round)
            val road1Stroke = Stroke(w(24), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val road2Stroke = Stroke(w(16), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val sub1Stroke = Stroke(w(13), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val sub2Stroke = Stroke(w(12), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val routeGlowStroke = Stroke(w(16), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val routeStroke = Stroke(w(7), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val dotRingStroke = Stroke(w(3))
            val dotCenter = pt(305, 620)
            val dotGlowR = w(26)
            val dotR = w(11)

            onDrawBehind {
                clipRect {
                    drawRect(colors.mapBg)
                    drawPath(park, colors.mapPark.copy(alpha = 0.65f), style = parkStroke)
                    drawPath(roadMain1, colors.mapRoad, style = road1Stroke)
                    drawPath(roadMain2, colors.mapRoad, style = road2Stroke)
                    drawPath(roadSub1, colors.mapRoad2, style = sub1Stroke)
                    drawPath(roadSub2, colors.mapRoad2, style = sub2Stroke)
                    drawPath(route, colors.accent.copy(alpha = 0.14f), style = routeGlowStroke)
                    drawPath(route, colors.accent.copy(alpha = 0.95f), style = routeStroke)
                    drawCircle(colors.accent.copy(alpha = 0.18f), radius = dotGlowR, center = dotCenter)
                    drawCircle(colors.accent, radius = dotR, center = dotCenter)
                    drawCircle(colors.mapBg, radius = dotR, center = dotCenter, style = dotRingStroke)
                }
            }
        },
    )
}

private fun polyline(points: List<Offset>): Path = Path().apply {
    points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
}
