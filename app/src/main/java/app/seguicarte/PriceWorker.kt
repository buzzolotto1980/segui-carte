package app.seguicarte

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

open class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.createChannel(this)
        PriceWorker.schedule(this)
    }
}

class PriceWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val settings = Settings(applicationContext)
        val token = settings.token
        if (token != null) {
            val checker = PriceChecker(Store.get(applicationContext), settings, CardTraderApi(token)::offers)
            Notifications.show(applicationContext, checker.check())
        }
        SummaryWidget.updateAll(applicationContext)
        Result.success()
    }

    companion object {
        const val NOW = "check-now"
        private const val HOURLY = "check-hourly"
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                HOURLY, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<PriceWorker>(1, TimeUnit.HOURS).setConstraints(online).build(),
            )
        }

        /** Con [queue] parte dopo un controllo già in corso, che non vedrebbe una carta appena aggiunta. */
        fun runNow(context: Context, queue: Boolean = false) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                NOW, if (queue) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<PriceWorker>().setConstraints(online).build(),
            )
        }
    }
}

object Notifications {
    private const val CHANNEL = "prices"

    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Variazioni di prezzo", NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    /** Una notifica per carta: un nuovo avviso sulla stessa carta sostituisce il precedente. */
    fun show(context: Context, alerts: List<Alert>) {
        val manager = context.getSystemService(NotificationManager::class.java)
        for (alert in alerts) {
            val watch = alert.watch
            val text = "${alert.to.format()} (prima ${alert.from.format()})\n${watch.filtersLabel()}"
            manager.notify(
                watch.id.toInt(),
                Notification.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("${formatPercent(alert.percent)}  ${watch.name}")
                    .setContentText(text)
                    .setStyle(Notification.BigTextStyle().bigText(text))
                    .setContentIntent(openIntent(context, watch.id))
                    .setAutoCancel(true)
                    .build(),
            )
        }
    }
}
