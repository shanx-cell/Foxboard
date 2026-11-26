package unicode.sinhala.keyboard

import android.annotation.SuppressLint
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.activity.ComponentActivity
import androidx.core.animation.doOnEnd
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import unicode.sinhala.com.R

/**
 * Hosts the short branded handoff after the Android 12 system splash.
 * The IME service is not involved in application startup.
 */
@SuppressLint("CustomSplashScreen") // The system splash is followed by the existing branded handoff.
class SplashActivity : ComponentActivity() {

    private var hasOpenedMainActivity = false

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)

        val content = findViewById<View>(R.id.splash_content)
        val logo = findViewById<View>(R.id.logo)
        val glow = findViewById<View>(R.id.logo_glow)
        val brandName = findViewById<View>(R.id.brand_name)
        val loading = findViewById<View>(R.id.loading_indicator)
        val dots = listOf(
            findViewById<View>(R.id.loading_dot_one),
            findViewById<View>(R.id.loading_dot_two),
            findViewById<View>(R.id.loading_dot_three)
        )

        content.alpha = 1f
        logo.alpha = 0f
        logo.scaleX = 0.92f
        logo.scaleY = 0.92f
        glow.alpha = 0f
        brandName.alpha = 0f
        loading.alpha = 0f
        dots.forEach { it.alpha = 0.35f }

        val logoIn = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(logo, View.ALPHA, 0f, 1f),
                ObjectAnimator.ofFloat(logo, View.SCALE_X, 0.92f, 1f),
                ObjectAnimator.ofFloat(logo, View.SCALE_Y, 0.92f, 1f)
            )
            duration = 420L
            interpolator = DecelerateInterpolator()
        }

        val glowIn = ObjectAnimator.ofFloat(glow, View.ALPHA, 0f, 1f).apply {
            duration = 520L
            interpolator = DecelerateInterpolator()
        }
        val glowPulse = ObjectAnimator.ofFloat(glow, View.ALPHA, 0.58f, 1f, 0.58f).apply {
            duration = 1100L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
        }
        val brandIn = ObjectAnimator.ofFloat(brandName, View.ALPHA, 0f, 1f).apply {
            startDelay = 100L
            duration = 360L
            interpolator = DecelerateInterpolator()
        }
        val loadingIn = ObjectAnimator.ofFloat(loading, View.ALPHA, 0f, 1f).apply {
            startDelay = 180L
            duration = 280L
            interpolator = DecelerateInterpolator()
        }

        AnimatorSet().apply {
            playTogether(logoIn, glowIn, brandIn, loadingIn)
            doOnEnd {
                glowPulse.start()
                animateDots(dots)
                openMainActivity(content, glowPulse)
            }
            start()
        }
    }

    private fun animateDots(dots: List<View>) {
        dots.forEachIndexed { index, dot ->
            ObjectAnimator.ofFloat(dot, View.ALPHA, 0.3f, 1f, 0.3f).apply {
                startDelay = index * 140L
                duration = 620L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.RESTART
                start()
            }
        }
    }

    private fun openMainActivity(content: View, glowPulse: ObjectAnimator) {
        content.postDelayed({
            if (hasOpenedMainActivity || isFinishing) return@postDelayed
            hasOpenedMainActivity = true
            glowPulse.cancel()
            content.animate()
                .alpha(0f)
                .setDuration(180L)
                .withEndAction {
                    startActivity(Intent(this, MainActivity::class.java))
                    overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
                    finish()
                }
                .start()
        }, 2800L)
    }
}
