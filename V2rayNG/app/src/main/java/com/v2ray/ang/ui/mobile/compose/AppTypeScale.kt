package com.v2ray.ang.ui.mobile.compose

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 关于页用的字号尺度，数值取自 unicanta 的 `FlTypography`（Apple Dynamic Type 的默认档）：
 * 应用名 22sp/W700、小标题 17sp/W600、行标题 15sp、脚注 13sp、动作文字 12sp、说明 11sp。
 *
 * 只搬这一页用到的几级，不改动全局 `MaterialTheme.typography`：设置页等页面仍按 Material 默认，
 * 免得一页的调整改到全 App。
 */
object AppText {
    val title2 = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.W700)
    val headline = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.W600)
    val subheadline = TextStyle(fontSize = 15.sp, lineHeight = 20.sp)
    val footnote = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
    val caption1 = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
    val caption2 = TextStyle(fontSize = 11.sp, lineHeight = 14.sp)
}
