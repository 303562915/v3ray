package com.v2ray.ang.ui.mobile.dashboard

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.v2ray.ang.dto.DefaultProxyAppTraffic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ln

@Composable
internal fun DefaultProxyAppCluster(apps: List<DefaultProxyAppTraffic>, width: Dp) {
    val cell = 23.dp
    val columns = (width.value / cell.value).toInt().coerceIn(1, 4)
    val capacity = columns * 2
    val byPackage = remember(apps) { apps.associateBy { it.packageName } }
    var previousSlots by remember(capacity) { mutableStateOf(emptyList<String>()) }
    val currentSlots = remember(apps, previousSlots, capacity) {
        val retained = previousSlots.filter { byPackage[it]?.connected == true }.toSet()
        val ranked = apps.sortedWith(compareByDescending<DefaultProxyAppTraffic> { it.rateBps > 0L }
            .thenByDescending { it.connected }.thenByDescending { it.rateBps })
        val wanted = (retained + ranked.map { it.packageName }).take(capacity)
        previousSlots.filter { it in wanted } + wanted.filter { it !in previousSlots }
    }
    LaunchedEffect(currentSlots) { previousSlots = currentSlots }
    val visible = currentSlots.mapNotNull(byPackage::get)
    val color = MaterialTheme.colorScheme.primary
    val context = LocalContext.current
    val px = with(LocalDensity.current) { cell.roundToPx() }.coerceAtMost(96)
    // Keep one bitmap per visible package, not per position: traffic-driven reordering never reloads it.
    val packages = remember(visible) { visible.map { it.packageName }.toSet() }
    val icons = remember(context, px) { mutableStateMapOf<String, ImageBitmap?>() }
    LaunchedEffect(context, px, packages) {
        icons.keys.filter { it !in packages }.forEach { icons.remove(it) }
        for (pkg in packages) {
            if (icons.containsKey(pkg)) continue
            icons[pkg] = withContext(Dispatchers.IO) {
                try {
                    context.packageManager.getApplicationIcon(pkg).toBitmap(px, px).asImageBitmap()
                } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                    null
                }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        repeat(2) { row ->
            Row(horizontalArrangement = Arrangement.Center) {
                repeat(columns) { column ->
                    val app = visible.getOrNull(row * columns + column)
                    Box(Modifier.size(cell), contentAlignment = Alignment.Center) {
                        if (app != null) key(app.packageName) {
                            val icon = icons[app.packageName]
                            val heat by animateFloatAsState(
                                targetValue = (ln(1f + app.rateBps / 4096f) / ln(257f)).coerceIn(0f, 1f),
                                animationSpec = tween(450), label = "defaultProxyAppHeat"
                            )
                            icon?.let { bitmap ->
                                val presence by animateFloatAsState(
                                    targetValue = if (app.rateBps > 0L) 1f else 0.72f,
                                    animationSpec = tween(450), label = "defaultProxyAppVisibility"
                                )
                                Box(Modifier.size(cell).drawBehind {
                                    if (heat > 0f) drawCircle(Brush.radialGradient(
                                        listOf(color.copy(alpha = heat * 0.48f), Color.Transparent),
                                        center = center, radius = size.minDimension / 2f
                                    ))
                                }, contentAlignment = Alignment.Center) {
                                    Image(bitmap, contentDescription = app.packageName,
                                        modifier = Modifier.size(20.dp).graphicsLayer {
                                            alpha = presence
                                            scaleX = 0.82f + 0.18f * heat
                                            scaleY = scaleX
                                        })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
