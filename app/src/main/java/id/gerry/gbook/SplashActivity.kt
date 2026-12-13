package id.gerry.gbook

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Opening splash: shows the G-Book logo first (Google-app style) on pure AMOLED black,
 * animated in with a soft fade, then transitions to [MainActivity]. v0.4.1 locks the splash
 * font scale to 1.0 so oversized Android system text does not distort the brand screen.
 */
class SplashActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        val config = Configuration(newBase.resources.configuration).apply { fontScale = 1f }
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        // Matches Theme.GBook.Splash and the Library backdrop top, so the window colour, the bars
        // and the first Compose frame are all the same surface. Pure black here used to make the
        // app visibly "change colour" the moment the library appeared.
        window.statusBarColor = AndroidColor.parseColor("#0D0B14")
        window.navigationBarColor = AndroidColor.parseColor("#0D0B14")

        setContentView(R.layout.splash)

        // Force the edge-to-edge status/navigation icons to stay light on the black backplate.
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightNavigationBars = false

        // Switch panels BEFORE the animation starts. Doing it after start() made the first
        // frames of the icon render at 60Hz and then jump to 120Hz mid-fade on cold start.
        preferHighestRefreshRate()

        val logo = findViewById<ImageView>(R.id.splash_logo)
        logo.alpha = 0f
        logo.animate()
            .alpha(1f)
            .setDuration(700L)
            .start()

        // Let the icon's first frame reach the display before the hand-off timer begins. On a
        // cold process the timer used to start inside onCreate and could expire before the
        // fade had a full set of frames, which read as a stutter.
        window.decorView.post {
            handler.postDelayed({
                if (!isFinishing && !isDestroyed) {
                    startActivity(Intent(this, MainActivity::class.java))
                    overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
                    finish()
                }
            }, SPLASH_HOLD_MS)
        }
    }

    /**
     * Selects the fastest display mode that preserves the current resolution.
     *
     * The splash is the first window the user sees, and the fade that opens the app happens
     * while it is still on screen. If the app opens at 60Hz and only asks for 120Hz once
     * [MainActivity] resumes, that opening fade is visibly choppier than the rest of the app —
     * the first impression is the one animation that stutters.
     *
     * Mirrors the same call in `MainActivity` so the whole launch sequence runs at the panel's
     * native rate.
     */
    private fun preferHighestRefreshRate() {
        val display = window.decorView.display ?: return
        val current = display.mode
        val fastest = display.supportedModes
            .asSequence()
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate }
            ?: return
        window.attributes = window.attributes.apply {
            preferredDisplayModeId = fastest.modeId
            preferredRefreshRate = fastest.refreshRate
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
    }

    private companion object {
        const val SPLASH_HOLD_MS = 1500L
    }
}
