package com.v2ray.ang.ui.mobile.base

import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.Composable
import com.v2ray.ang.handler.AppLocaleManager
import com.v2ray.ang.ui.mobile.compose.AppTheme

abstract class BaseComponentActivity : AppCompatActivity() {

    /** The mobile task root keeps its own back-to-background behavior. */
    protected open val predictiveBackEnabled: Boolean = true

    private var backWindowTranslucent = false
    private var backWindowBackground: Drawable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLocaleManager.onActivityCreated(this)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                // Progress events and custom Activity close transitions are available from API 34.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                    predictiveBackEnabled && !isTaskRoot &&
                    (resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) != Configuration.UI_MODE_TYPE_TELEVISION
                ) {
                    PredictiveBackContainer(
                        onPreviewStart = ::beginBackPreview,
                        onCancel = ::endBackPreview,
                        onBack = ::completeBack,
                    ) { ScreenContent() }
                } else {
                    ScreenContent()
                }
            }
        }
    }

    @Composable
    protected abstract fun ScreenContent()

    private fun beginBackPreview() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || backWindowTranslucent) return
        // Keep the real Activity underneath visible only for the duration of the gesture.
        backWindowBackground = window.decorView.background
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setTranslucent(true)
        backWindowTranslucent = true
    }

    private fun endBackPreview() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || !backWindowTranslucent) return
        setTranslucent(false)
        window.setBackgroundDrawable(backWindowBackground)
        backWindowBackground = null
        backWindowTranslucent = false
    }

    private fun completeBack(previewShown: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && previewShown) {
            // The Compose foreground has already slid away; don't replay an Activity close animation.
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        }
        finish()
    }

    override fun onStop() {
        if (!isFinishing) endBackPreview()
        super.onStop()
    }
}
