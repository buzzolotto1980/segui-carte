package app.seguicarte

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.os.BundleCompat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

class SummaryWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = async {
        ids.forEach { render(context, manager, it) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle?) =
        async { render(context, manager, id) }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_REFRESH) PriceWorker.runNow(context) else super.onReceive(context, intent)
    }

    /** Legge il database fuori dal thread principale. */
    private fun async(block: () -> Unit) {
        val pending = goAsync()
        thread { try { block() } finally { pending?.finish() } }
    }

    companion object {
        const val ACTION_REFRESH = "app.seguicarte.REFRESH"
        private const val HEADER_DP = 52
        private const val ROW_DP = 40
        private const val MAX_ROWS = 10

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, SummaryWidget::class.java))
                .forEach { render(context, manager, it) }
        }

        private fun render(context: Context, manager: AppWidgetManager, id: Int) {
            val summary = summarize(Store.get(context).views(System.currentTimeMillis()))
            val settings = Settings(context)
            val options = manager.getAppWidgetOptions(id)
            val sizes = BundleCompat.getParcelableArrayList(options, AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
            val views = if (Build.VERSION.SDK_INT >= 31 && !sizes.isNullOrEmpty()) {
                RemoteViews(sizes.distinct().associateWith { build(context, summary, settings, it.height.toInt()) })
            } else {
                // In verticale l'altezza effettiva è quella massima dichiarata dalla Home.
                val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 110
                build(context, summary, settings, height)
            }
            manager.updateAppWidget(id, views)
        }

        fun build(context: Context, summary: Summary, settings: Settings, heightDp: Int): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget)
            views.setTextViewText(R.id.summary, "${countLabel(summary.total)}   ▲ ${summary.up}   ▼ ${summary.down}")
            views.setTextViewText(R.id.updated, settings.lastSuccess?.let { timeLabel(context, it) }.orEmpty())
            views.setOnClickPendingIntent(android.R.id.background, openIntent(context, null))
            views.setOnClickPendingIntent(
                R.id.refresh,
                PendingIntent.getBroadcast(
                    context, 0, Intent(context, SummaryWidget::class.java).setAction(ACTION_REFRESH),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )

            val message = when {
                settings.token == null -> "Apri l'app e inserisci il codice CardTrader"
                summary.total == 0 -> "Apri l'app per aggiungere le carte da seguire"
                else -> settings.lastError
            }
            views.setViewVisibility(R.id.message, if (message == null) View.GONE else View.VISIBLE)
            views.setTextViewText(R.id.message, message.orEmpty())

            views.removeAllViews(R.id.rows)
            val room = heightDp - HEADER_DP - if (message == null) 0 else ROW_DP
            summary.movers.take((room / ROW_DP).coerceIn(0, MAX_ROWS)).forEach { views.addView(R.id.rows, row(context, it)) }
            return views
        }

        private fun row(context: Context, view: WatchView): RemoteViews {
            val row = RemoteViews(context.packageName, R.layout.widget_row)
            val percent = view.percent
            row.setTextViewText(R.id.name, view.watch.name)
            row.setTextViewText(R.id.filters, view.watch.filtersLabel())
            row.setTextViewText(R.id.price, view.watch.priceLabel())
            row.setTextViewText(R.id.percent, percent?.let(::formatPercent).orEmpty())
            val color = when {
                percent == null || percent == 0.0 -> R.color.ink_muted
                percent > 0 -> R.color.up
                else -> R.color.down
            }
            // Da Android 12 il colore segue il tema chiaro/scuro anche senza ridisegnare il widget.
            if (Build.VERSION.SDK_INT >= 31) row.setColor(R.id.percent, "setTextColor", color)
            else row.setTextColor(R.id.percent, context.getColor(color))
            row.setOnClickPendingIntent(R.id.row, openIntent(context, view.watch.id))
            return row
        }
    }
}

fun countLabel(count: Int) = if (count == 1) "1 carta" else "$count carte"

fun movesLabel(summary: Summary): String =
    "▲ ${summary.up} ${if (summary.up == 1) "salita" else "salite"}   ▼ ${summary.down} ${if (summary.down == 1) "scesa" else "scese"}"

fun Watch.priceLabel(): String = price?.format() ?: if (checkedAt == null) "in attesa" else "non disponibile"

/** Ora se è oggi, altrimenti giorno e mese: un dato vecchio deve riconoscersi. */
fun timeLabel(context: Context, at: Long): String {
    val time = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    return if (time.toLocalDate() == LocalDate.now()) DateFormat.getTimeFormat(context).format(Date(at))
    else time.format(DateTimeFormatter.ofPattern("d MMM", Locale.ITALIAN))
}

/** Apre l'app, sul dettaglio della carta se indicata. */
fun openIntent(context: Context, watchId: Long?): PendingIntent = PendingIntent.getActivity(
    context, watchId?.toInt() ?: 0,
    Intent(context, MainActivity::class.java)
        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .apply { watchId?.let { putExtra(MainActivity.EXTRA_WATCH, it) } },
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
)
