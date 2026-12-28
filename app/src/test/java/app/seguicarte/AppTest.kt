package app.seguicarte

import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.ListenableWorker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppTest {
    private val app = ApplicationProvider.getApplicationContext<App>()

    @Test fun `il controllo orario e programmato e la schermata si apre`() {
        val work = WorkManager.getInstance(app).getWorkInfosForUniqueWork("check-hourly").get().single()
        assertEquals(3_600_000L, work.periodicityInfo!!.repeatIntervalMillis)
        ActivityScenario.launch(MainActivity::class.java).use { }
    }

    @Test fun `senza codice il controllo termina senza errori`() = runBlocking {
        val worker = TestListenableWorkerBuilder<PriceWorker>(app).build()
        assertEquals(ListenableWorker.Result.success(), worker.doWork())
    }
}
