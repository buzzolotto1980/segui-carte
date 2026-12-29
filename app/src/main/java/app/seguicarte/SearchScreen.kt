package app.seguicarte

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay

/** Avanzamento del download dell'elenco carte. */
data class IndexStatus(val done: Int = 0, val total: Int = 0, val error: String? = null) {
    val running get() = error == null && done < total
}

@Composable
fun SearchScreen(
    game: Game, query: String, onQuery: (String) -> Unit, status: IndexStatus, onRetry: () -> Unit,
    search: suspend (String) -> List<CardName>, onBack: () -> Unit, onChangeGame: () -> Unit,
    onBrowse: () -> Unit, onPick: (String) -> Unit,
) = Page("Cerca una carta", onBack) { padding ->
    // Durante il download i risultati si completano man mano, senza ripetere la ricerca a ogni edizione.
    val refresh = if (status.running) status.done / 25 else -1
    val results by produceState<List<CardName>?>(null, game.id, query, refresh) {
        delay(150)
        value = search(query)
    }
    Column(Modifier.padding(padding).fillMaxSize()) {
        SearchField(query, onQuery, "Nome in inglese", Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onChangeGame) { Text("Gioco: ${game.name}") }
            TextButton(onClick = onBrowse) { Text("Sfoglia per edizione") }
        }
        if (status.running) Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp)) {
            LinearProgressIndicator({ status.done.toFloat() / status.total }, Modifier.fillMaxWidth())
            Muted("Aggiorno l'elenco delle carte: ${status.done} edizioni su ${status.total}. Puoi già cercare, i risultati si completano man mano.")
        }
        status.error?.let {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(it, Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = onRetry) { Text("Riprova") }
            }
        }
        val found = results
        if (query.searchable().length >= 2 && found?.isEmpty() == true) {
            Muted(
                if (status.running) "Ancora nessun risultato" else "Nessuna carta trovata. CardTrader usa i nomi inglesi.",
                Modifier.padding(16.dp),
            )
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(found.orEmpty(), key = { it.name }) { card ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(card.name) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CardImage(card.image, Modifier.width(48.dp))
                    Column {
                        Text(card.name, style = MaterialTheme.typography.titleSmall)
                        Muted(if (card.editions == 1) "1 versione" else "${card.editions} versioni")
                    }
                }
            }
        }
    }
}

/** Tutte le stampe di una carta con la loro immagine. */
@Composable
fun EditionsScreen(
    name: String, load: suspend () -> List<Edition>, quote: suspend (Long) -> Quote, opening: Boolean, error: String?,
    onBack: () -> Unit, onPick: (Edition) -> Unit,
) = Page(name, onBack) { padding ->
    val editions by produceState<List<Edition>?>(null, name) { value = load() }
    var filter by remember(name) { mutableStateOf("") }
    val words = filter.searchable().split(" ")
    val all = editions.orEmpty()
    val shown = remember(all, words) {
        all.filter { e ->
            val text = "${e.expansion.name} ${e.expansion.code} ${e.version.orEmpty()} ${e.number.orEmpty()}".searchable()
            words.all { it in text }
        }
    }
    Column(Modifier.padding(padding).fillMaxSize()) {
        error?.let { Text(it, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error) }
        if (opening) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (all.size > 8) SearchField(
            filter, { filter = it }, "Filtra tra ${all.size} versioni", Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
        )
        if (editions != null && shown.isEmpty()) Muted("Nessun risultato", Modifier.padding(16.dp))
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            items(shown, key = { it.blueprintId }) { edition ->
                Column(Modifier.clickable(enabled = !opening) { onPick(edition) }) {
                    CardImage(edition.image?.let(::largeImage), Modifier.fillMaxWidth())
                    Text(
                        edition.expansion.name, Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    val details = listOfNotNull(edition.version, edition.number?.let { "n. $it" }).joinToString(", ")
                    if (details.isNotEmpty()) Muted(details)
                    QuoteLabel(edition.blueprintId, quote)
                }
            }
        }
    }
}

/** Prezzo minimo e minimo CT Zero. Si carica solo per le carte su cui ci si ferma scorrendo. */
@Composable
fun QuoteLabel(blueprintId: Long, load: suspend (Long) -> Quote) {
    var quote by remember(blueprintId) { mutableStateOf<Quote?>(null) }
    var failed by remember(blueprintId) { mutableStateOf(false) }
    LaunchedEffect(blueprintId) {
        delay(250)
        failed = failure { quote = load(blueprintId) } != null
    }
    val shown = quote
    when {
        failed -> Muted("Prezzo non caricato")
        shown == null -> Muted("Prezzo…")
        shown.lowest == null -> Muted("Nessuna offerta")
        else -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("da ${shown.lowest.format()}", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.titleMedium)
                if (shown.zero == null) Muted("Non su CT Zero") else Tag("CT Zero da ${shown.zero.format()}", strong = true)
            }
        }
    }
}

/** L'anteprima è larga 180 pixel, la versione "show" 488. */
fun largeImage(preview: String) = preview.replace("/preview_", "/show_")

/** Senza foto mostra il nome, come il retro di una bustina etichettata. */
@Composable
fun CardImage(url: String?, modifier: Modifier = Modifier, name: String = "") = Box(
    modifier.aspectRatio(180f / 251f).clip(RoundedCornerShape(5))
        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    contentAlignment = Alignment.Center,
) {
    var failed by remember(url) { mutableStateOf(false) }
    if (url.isNullOrEmpty() || failed) Text(
        name, Modifier.padding(6.dp).clearAndSetSemantics {}, color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis,
    ) else AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, onError = { failed = true })
}

/** Tiene aggiornato l'elenco locale finché la schermata di aggiunta è aperta. */
@Composable
fun rememberIndexStatus(game: Game?, update: suspend (Long, (Int, Int) -> Unit) -> Int): Pair<IndexStatus, () -> Unit> {
    var status by remember(game) { mutableStateOf(IndexStatus()) }
    var attempt by remember(game) { mutableIntStateOf(0) }
    LaunchedEffect(game, attempt) {
        if (game == null) return@LaunchedEffect
        status = IndexStatus()
        var failed = 0
        val error = failure { failed = update(game.id) { done, total -> if (done >= status.done) status = IndexStatus(done, total) } }
            ?: "Alcune edizioni non sono state scaricate ($failed)".takeIf { failed > 0 }
        status = if (error == null) IndexStatus() else status.copy(error = error)
    }
    return status to { attempt++ }
}
