package app.tsosu

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import org.robolectric.Shadows.shadowOf

/**
 * Application for all Robolectric tests (see robolectric.properties).
 * Registers the activity that hosts `createComposeRule()` content, so tests run
 * on every build variant without a test-only activity in an app manifest.
 */
class ComposeTestApp : Application() {
    override fun onCreate() {
        super.onCreate()
        shadowOf(packageManager)
            .addActivityIfNotPresent(ComponentName(this, ComponentActivity::class.java))
    }
}
