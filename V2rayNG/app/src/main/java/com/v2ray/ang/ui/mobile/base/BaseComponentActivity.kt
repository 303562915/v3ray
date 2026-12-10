package com.v2ray.ang.ui.mobile.base

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.v2ray.ang.AppConfig
import com.v2ray.ang.handler.AppLocaleManager
import com.v2ray.ang.handler.MmkvManager.rememberMmkvBool
import com.v2ray.ang.ui.mobile.compose.AppTheme

abstract class BaseComponentActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLocaleManager.onActivityCreated(this)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                PredictiveBackGate(onBack = { finish() }) {
                    ScreenContent()
                }
            }
        }
    }

    @Composable
    protected abstract fun ScreenContent()
}

/**
 * The predictive-back gesture is opted into at the manifest level so Android 13/14 see it. Turning
 * the setting off re-takes the back event here with the same `finish()` the system would otherwise
 * run, minus its predictive animation. A [BackHandler] is used instead of a raw
 * OnBackInvokedCallback so the switch applies the moment it is toggled, and a deeper BackHandler
 * still wins because it composes later.
 */
@Composable
private fun PredictiveBackGate(
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    var predictiveBack by rememberMmkvBool(AppConfig.PREF_PREDICTIVE_BACK, true)
    BackHandler(enabled = !predictiveBack, onBack = onBack)
    content()
}
