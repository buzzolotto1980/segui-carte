package app.seguicarte

import androidx.work.testing.WorkManagerTestInitHelper

/** Robolectric la usa al posto di [App]; sul telefono WorkManager si inizializza da solo. */
class TestApp : App() {
    override fun onCreate() {
        WorkManagerTestInitHelper.initializeTestWorkManager(this)
        super.onCreate()
    }
}
