package app.seguicarte

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) {
        darkColorScheme(
            primary = Color(0xFF8FC1FA), onPrimary = Color(0xFF0B2A4A),
            primaryContainer = Color(0xFF17324D), onPrimaryContainer = Color(0xFFD6E8FD),
            secondaryContainer = Color(0xFF17324D), onSecondaryContainer = Color(0xFFD6E8FD),
            background = Color(0xFF121416), surface = Color(0xFF121416), surfaceContainerHighest = Color(0xFF22272C),
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF17324D), onPrimary = Color.White,
            primaryContainer = Color(0xFF17324D), onPrimaryContainer = Color.White,
            secondaryContainer = Color(0xFFD6E8FD), onSecondaryContainer = Color(0xFF17324D),
            background = Color.White, surface = Color.White, surfaceContainerHighest = Color(0xFFEEF2F6),
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    fab: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) = Scaffold(
    topBar = {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { onBack?.let { TextButton(onClick = it) { Text("Indietro") } } },
            actions = actions,
        )
    },
    floatingActionButton = fab,
    content = content,
)

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
)

@Composable
fun Percent(percent: Double?) {
    if (percent == null) return
    val color = when {
        percent > 0 -> colorResource(R.color.up)
        percent < 0 -> colorResource(R.color.down)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(formatPercent(percent), color = color, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun HomeScreen(
    views: List<WatchView>, loaded: Boolean, updated: String?, error: String?, checking: Boolean,
    onRefresh: () -> Unit, onAdd: () -> Unit, onSettings: () -> Unit, onSelect: (Long) -> Unit,
) = Page(
    title = "Segui Carte",
    actions = {
        TextButton(onClick = onRefresh, enabled = !checking) { Text(if (checking) "Controllo…" else "Aggiorna") }
        TextButton(onClick = onSettings) { Text("Impostazioni") }
    },
    fab = { ExtendedFloatingActionButton(onClick = onAdd) { Text("Aggiungi carta") } },
) { padding ->
    val summary = summarize(views)
    LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        item {
            Card(Modifier.fillMaxWidth().padding(16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "${countLabel(summary.total)}   ${movesLabel(summary)}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Muted("Variazioni negli ultimi 7 giorni" + (updated?.let { " · aggiornato $it" } ?: ""))
                    if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (loaded && views.isEmpty()) item {
            Text(
                "Non segui ancora nessuna carta. Aggiungine una: ti avviserò quando il prezzo cambia.",
                Modifier.padding(horizontal = 32.dp, vertical = 24.dp).fillMaxWidth(), textAlign = TextAlign.Center,
            )
        }
        items(views, key = { it.watch.id }) { view ->
            Row(
                Modifier.fillMaxWidth().clickable { onSelect(view.watch.id) }.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(view.watch.name, fontWeight = FontWeight.Medium)
                    Muted(view.watch.filtersLabel())
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(view.watch.priceLabel(), fontWeight = FontWeight.Bold)
                    Percent(view.percent)
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        }
    }
}

@Composable
fun TokenScreen(
    replacing: Boolean, onBack: () -> Unit, onBatterySettings: () -> Unit,
    verify: suspend (String) -> Unit, onSaved: (String) -> Unit,
) = Page(title = if (replacing) "Impostazioni" else "Benvenuto", onBack = onBack.takeIf { replacing }) { padding ->
    var value by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Column(
        Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(if (replacing) "Sostituisci il codice CardTrader" else "Collega CardTrader", style = MaterialTheme.typography.titleMedium)
        Text(
            "Sul sito di CardTrader apri le impostazioni del profilo, copia il codice di accesso API (token) e incollalo qui. " +
                "Resta su questo telefono e viene inviato solo a CardTrader.",
        )
        OutlinedTextField(
            value, { value = it; error = null }, Modifier.fillMaxWidth(),
            label = { Text("Codice di accesso") }, singleLine = true, isError = error != null,
            visualTransformation = PasswordVisualTransformation(),
            supportingText = error?.let { { Text(it) } },
        )
        Button(
            enabled = value.isNotBlank() && !busy,
            onClick = {
                // Un token copiato può contenere spazi o a capo, non ammessi nell'intestazione HTTP.
                val token = value.filterNot(Char::isWhitespace)
                scope.launch {
                    busy = true
                    error = failure { verify(token); onSaved(token) }
                    busy = false
                }
            },
        ) { Text(if (busy) "Verifica…" else "Verifica e salva") }
        if (replacing) {
            HorizontalDivider()
            Text("Controlli in ritardo?", style = MaterialTheme.typography.titleMedium)
            Text("I prezzi si controllano circa ogni ora. Se arrivano tardi, togli a Segui Carte il risparmio batteria.")
            TextButton(onClick = onBatterySettings) { Text("Apri impostazioni batteria") }
        }
    }
}

/** Esegue [block] e restituisce il messaggio d'errore da mostrare, o null se è riuscito. */
suspend fun failure(block: suspend () -> Unit): String? = try {
    block()
    null
} catch (e: CancellationException) {
    throw e
} catch (e: ApiException) {
    e.message
} catch (_: Exception) {
    "Connessione a CardTrader non riuscita"
}

@Composable
fun Loading() = Column(Modifier.fillMaxWidth().padding(48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    CircularProgressIndicator(Modifier.size(36.dp))
}
