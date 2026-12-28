package app.seguicarte

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DetailScreen(
    view: WatchView, history: List<HistoryPoint>, now: Long,
    onBack: () -> Unit, onThreshold: (Int) -> Unit, onOpen: () -> Unit, onRemove: () -> Unit,
) = Page(view.watch.name, onBack) { padding ->
    var confirming by remember { mutableStateOf(false) }
    Column(
        Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Muted(view.watch.filtersLabel())
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(view.watch.priceLabel(), style = MaterialTheme.typography.headlineMedium)
            Percent(view.percent)
        }
        if (view.percent != null) Muted("Rispetto a ${view.reference!!.format()}, negli ultimi 7 giorni")
        if (view.watch.checkedAt != null && view.watch.price == null) {
            Text("Al momento nessuna offerta rispetta i filtri scelti.")
        }
        // Una linea ha senso solo con prezzi nella stessa valuta.
        val currency = history.lastOrNull { it.price != null }?.price?.currency
        val points = history.filter { it.price == null || it.price.currency == currency }
        if (points.count { it.price != null } > 1) PriceChart(points, now)
        Choice("Avvisami se cambia almeno del", THRESHOLDS, view.watch.thresholdPercent, { "$it%" }, onThreshold)
        Button(onClick = onOpen, modifier = Modifier.fillMaxWidth()) { Text("Apri su CardTrader") }
        TextButton(onClick = { confirming = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Smetti di seguire", color = MaterialTheme.colorScheme.error)
        }
        if (history.isNotEmpty()) {
            Text("Storico", style = MaterialTheme.typography.titleMedium)
            val format = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale.ITALIAN) }
            history.takeLast(50).asReversed().forEach { point ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Muted(format.format(Date(point.at)))
                    Text(point.price?.format() ?: "non disponibile", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    if (confirming) AlertDialog(
        onDismissRequest = { confirming = false },
        title = { Text("Smettere di seguire?") },
        text = { Text("Lo storico prezzi di ${view.watch.name} verrà cancellato.") },
        confirmButton = { TextButton(onClick = { confirming = false; onRemove() }) { Text("Smetti di seguire") } },
        dismissButton = { TextButton(onClick = { confirming = false }) { Text("Annulla") } },
    )
}

/** Linea a gradini: ogni prezzo vale fino al cambiamento successivo; interrotta se non disponibile. */
@Composable
private fun PriceChart(points: List<HistoryPoint>, now: Long) {
    val line = colorResource(R.color.down)
    val surface = MaterialTheme.colorScheme.surface
    val grid = MaterialTheme.colorScheme.outlineVariant
    val prices = points.mapNotNull { it.price }
    val low = prices.minBy { it.cents }
    val high = prices.maxBy { it.cents }
    val start = points.first().at
    val end = maxOf(now, points.last().at + 1)
    val format = remember { SimpleDateFormat("d MMM", Locale.ITALIAN) }
    Column(
        Modifier.semantics { contentDescription = "Grafico del prezzo, minimo ${low.format()}, massimo ${high.format()}" },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Muted("Massimo ${high.format()}")
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val inset = 6.dp.toPx()
            fun x(at: Long) = inset + (size.width - 2 * inset) * (at - start).toFloat() / (end - start)
            fun y(price: Price): Float {
                val span = high.cents - low.cents
                val share = if (span == 0L) 0.5f else (price.cents - low.cents).toFloat() / span
                return size.height - inset - (size.height - 2 * inset) * share
            }
            for (edge in listOf(inset, size.height - inset)) drawLine(grid, Offset(0f, edge), Offset(size.width, edge), 1.dp.toPx())
            points.forEachIndexed { index, point ->
                val price = point.price ?: return@forEachIndexed
                val next = points.getOrNull(index + 1)
                val right = x(next?.at ?: end)
                drawLine(line, Offset(x(point.at), y(price)), Offset(right, y(price)), 2.dp.toPx(), StrokeCap.Round)
                next?.price?.let { drawLine(line, Offset(right, y(price)), Offset(right, y(it)), 2.dp.toPx(), StrokeCap.Round) }
                if (next == null) {
                    drawCircle(surface, 6.dp.toPx(), Offset(right, y(price)))
                    drawCircle(line, 4.dp.toPx(), Offset(right, y(price)))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Muted("Minimo ${low.format()}")
            Muted("${format.format(Date(start))} – ${format.format(Date(end))}")
        }
    }
}
