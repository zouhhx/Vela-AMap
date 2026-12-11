package com.zouhu.speedlimit.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.zouhu.speedlimit.R
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmSpace
import com.zouhu.speedlimit.ui.theme.slmFloatingCard
import com.zouhu.speedlimit.ui.theme.slmPressable

@Composable
fun SettingsButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = SlmSpace.touchMin,
) {
    val colors = LocalSlmColors.current
    Box(
        modifier = modifier
            .size(size)
            .slmFloatingCard(shape = CircleShape, strongBorder = true)
            .slmPressable(
                onClickLabel = "设置",
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_settings),
            contentDescription = "设置",
            tint = colors.text,
            modifier = Modifier.size(size * 0.46f),
        )
    }
}
