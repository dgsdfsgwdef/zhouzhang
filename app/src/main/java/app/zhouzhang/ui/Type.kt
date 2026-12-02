package app.zhouzhang.ui

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object ZType {
    private const val TNUM = "tnum"

    private fun s(
        size: Int,
        lh: Int,
        weight: FontWeight = FontWeight.Normal,
        tracking: Double = 0.0,
    ) = TextStyle(
        fontSize = size.sp,
        lineHeight = lh.sp,
        fontWeight = weight,
        letterSpacing = tracking.sp,
        fontFeatureSettings = TNUM,
    )

    val display = s(40, 44, FontWeight.SemiBold, -0.02)

    val displaySmall = s(26, 32, FontWeight.SemiBold, -0.01)

    val title = s(17, 24, FontWeight.SemiBold)

    val titleSmall = s(15, 22, FontWeight.Medium)

    val body = s(15, 22)

    val bodySmall = s(14, 21)

    val secondary = s(13, 19)

    val caption = s(12, 17)

    val micro = s(11, 15, FontWeight.Medium, 0.02)
}
