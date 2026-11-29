package com.quackify.compose.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.quackify.compose.theme.EncoreColors

enum class SystemBarsMode(val raw: Int) {
    BOTH(0),
    STATUS_BAR_ONLY(1),
    NAV_BAR_ONLY(2),
    NONE(3);

    fun next(): SystemBarsMode = when (this) {
        BOTH -> STATUS_BAR_ONLY
        STATUS_BAR_ONLY -> NAV_BAR_ONLY
        NAV_BAR_ONLY -> NONE
        NONE -> BOTH
    }

    companion object {
        fun fromRaw(raw: Int): SystemBarsMode = entries.firstOrNull { it.raw == raw } ?: BOTH
    }
}

@Composable
fun SystemBarsIcon(
    mode: SystemBarsMode,
    modifier: Modifier = Modifier,
    color: Color = EncoreColors.TextPrimary
) {
    Canvas(
        modifier = modifier.size(width = 20.dp, height = 30.dp)
    ) {
        val strokeWidth = 1.5.dp.toPx()
        val cornerRadius = 3.5.dp.toPx()

        // Outer phone frame
        drawRoundRect(
            color = color,
            topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f),
            size = Size(size.width - strokeWidth, size.height - strokeWidth),
            cornerRadius = CornerRadius(cornerRadius, cornerRadius),
            style = Stroke(width = strokeWidth)
        )

        // Top bar (Status bar)
        if (mode == SystemBarsMode.BOTH || mode == SystemBarsMode.STATUS_BAR_ONLY) {
            val barHeight = 2.dp.toPx()
            val barMarginX = 3.dp.toPx()
            val barTop = 3.5.dp.toPx()
            drawRoundRect(
                color = color,
                topLeft = Offset(barMarginX, barTop),
                size = Size(size.width - (barMarginX * 2), barHeight),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                style = Fill
            )
        }

        // Bottom bar (Navigation bar)
        if (mode == SystemBarsMode.BOTH || mode == SystemBarsMode.NAV_BAR_ONLY) {
            val barHeight = 2.dp.toPx()
            val barMarginX = 4.5.dp.toPx()
            val barTop = size.height - 5.5.dp.toPx()
            drawRoundRect(
                color = color,
                topLeft = Offset(barMarginX, barTop),
                size = Size(size.width - (barMarginX * 2), barHeight),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                style = Fill
            )
        }
    }
}
