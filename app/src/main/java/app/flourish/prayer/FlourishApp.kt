package app.flourish.prayer

import android.app.Application
import app.flourish.prayer.data.Community
import app.flourish.prayer.data.DevotionalStore
import app.flourish.prayer.data.FlourishDatabase
import app.flourish.prayer.data.Practice
import app.flourish.prayer.data.Scripture
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth

class FlourishApp : Application() {
    val database by lazy { FlourishDatabase.open(this) }
    val scripture by lazy { Scripture(this) }
    val devotionals by lazy { DevotionalStore(this) }
    val community by lazy { Community(this, database) }
    val practice by lazy { Practice(this) }

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.USE_EMULATORS) {
            check(FirebaseApp.getApps(this).isEmpty()) { "Remove google-services.json when using the local emulator build." }
            FirebaseApp.initializeApp(this, FirebaseOptions.Builder()
                .setProjectId("demo-flourish")
                .setApplicationId("1:123456789:android:0123456789abcdef")
                .setApiKey("AIza" + "0".repeat(35)).build())
            FirebaseAuth.getInstance().useEmulator("10.0.2.2", 9099)
        }
        community.uid?.let { community.schedule(it) }
        DailyVerseWidgetProvider.updateAll(this)
    }
}
