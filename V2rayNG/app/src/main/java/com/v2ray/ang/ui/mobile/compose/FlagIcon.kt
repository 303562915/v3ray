package com.v2ray.ang.ui.mobile.compose

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource

/** The drawable for a two-letter ISO region code, or null when the flag set has no such region. */
internal fun flagDrawableOf(code: String?): Int? =
    code?.trim()?.lowercase()?.let { flagDrawables[it] }

/** A circular flag drawn from the country-code vector set; draws nothing for an unknown code. */
@Composable
fun FlagIcon(
    code: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val res = remember(code) { flagDrawableOf(code) } ?: return
    Image(
        painter = painterResource(res),
        contentDescription = contentDescription,
        modifier = modifier
    )
}
