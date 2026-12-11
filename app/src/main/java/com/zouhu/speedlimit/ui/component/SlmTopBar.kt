package com.zouhu.speedlimit.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmSpace
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.slmPressable

/**
 * Unified 44dp circular back button shared by Settings, Data Services, Accel, and Search pages.
 */
@Composable
fun SlmBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "返回",
) {
    val colors = LocalSlmColors.current
    val iconColor = colors.text
    Box(
        modifier = modifier
            .size(SlmSpace.touchMin)
            .clip(CircleShape)
            .semantics { this.contentDescription = contentDescription }
            .slmPressable(
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Spacer(
            modifier = Modifier
                .size(20.dp)
                .drawWithCache {
                    val path = Path().apply {
                        moveTo(size.width * 0.62f, size.height * 0.20f)
                        lineTo(size.width * 0.34f, size.height * 0.50f)
                        lineTo(size.width * 0.62f, size.height * 0.80f)
                    }
                    val stroke = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )
                    onDrawBehind {
                        drawPath(path = path, color = iconColor, style = stroke)
                    }
                },
        )
    }
}

/**
 * Single unified top bar specification across all subpages:
 * - 16dp horizontal screen padding (`SlmSpace.screenH`)
 * - 44dp back button (`SlmBackButton`)
 * - 17sp SemiBold single-line title (`SlmTypography.titleMedium`)
 * - Optional trailing slot
 */
@Composable
fun SlmTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val colors = LocalSlmColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = SlmSpace.screenH, vertical = SlmSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SlmBackButton(onClick = onBack)
        Text(
            text = title,
            color = colors.text,
            style = SlmTypography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = SlmSpace.xs),
        )
        trailing()
    }
}
