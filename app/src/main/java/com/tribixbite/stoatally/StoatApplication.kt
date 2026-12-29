package com.tribixbite.stoatally

import android.app.Application
import android.os.Build
import android.os.StrictMode
import com.giphy.sdk.ui.Giphy
import com.google.android.material.color.DynamicColors
import dagger.hilt.android.HiltAndroidApp
import logcat.AndroidLogcatLogger
import logcat.LogPriority

@HiltAndroidApp
class StoatApplication : Application() {
    companion object {
        lateinit var instance: StoatApplication
    }

    override fun onCreate() {
        super.onCreate()
        AndroidLogcatLogger.installOnDebuggableApp(this, minPriority = LogPriority.VERBOSE)

        // Giphy SDK init. Shipped builds carry NO key — users bring their own
        // (Settings -> Chat) and the GIF picker configures the SDK when it
        // opens. This startup configure only applies to local builds that
        // bake a key in via stoatbuild.properties (git-ignored); gifbox works
        // either way.
        if (!BuildConfig.GIPHY_API_KEY.isNullOrBlank()) {
            runCatching { Giphy.configure(this, BuildConfig.GIPHY_API_KEY, true) }
        }

        if (BuildConfig.DEBUG) {
            // Enable strict mode primarily to catch non-API usage, although we detect all
            // violations for our reference.
            // https://developer.android.com/reference/android/os/StrictMode
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy
                    .Builder()
                    .apply {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            detectNonSdkApiUsage()
                        }
                        penaltyLog()
                    }
                    .build()
            )
        }
    }

    init {
        instance = this
        DynamicColors.applyToActivitiesIfAvailable(this)
    }
}
