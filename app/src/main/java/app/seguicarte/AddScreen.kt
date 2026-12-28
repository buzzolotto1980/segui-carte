package app.seguicarte

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Normalizer
import java.util.Locale

val THRESHOLDS = listOf(1, 3, 5, 10, 15, 25)

/** Catalogo CardTrader; l'elenco delle edizioni è unico per tutti i giochi e si scarica una volta. */
class Catalog(private val api: CardTraderApi) {
    private var expansions: List<Expansion>? = null

    suspend fun games() = io { api.games() }
    suspend fun expansions(gameId: Long) =
        (expansions ?: io { api.expansions() }.also { expansions = it }).filter { it.gameId == gameId }
    suspend fun blueprints(expansionId: Long) = io { api.blueprints(expansionId) }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }
}

@Composable
fun AddScreen(catalog: Catalog, onClose: () -> Unit, onAdd: (Watch) -> Unit) {
    var game by remember { mutableStateOf<Game?>(null) }
    var expansion by remember { mutableStateOf<Expansion?>(null) }
    var blueprint by remember { mutableStateOf<Blueprint?>(null) }
    val back = {
        when {
            blueprint != null -> blueprint = null
            expansion != null -> expansion = null
            game != null -> game = null
            else -> onClose()
        }
    }
    BackHandler(onBack = back)

    val chosenGame = game
    val chosenExpansion = expansion
    val chosenBlueprint = blueprint
    when {
        chosenGame == null -> Picker("Scegli il gioco", "games", back, { catalog.games() }, { it.name }) { game = it }
        chosenExpansion == null -> Picker(
            "Scegli l'edizione", chosenGame.id, back, { catalog.expansions(chosenGame.id) },
            { it.name }, { it.code.uppercase() },
        ) { expansion = it }
        chosenBlueprint == null -> Picker(
            "Scegli la carta", chosenExpansion.id, back, { catalog.blueprints(chosenExpansion.id) },
            { it.name }, { listOfNotNull(it.version, it.number?.let { n -> "n. $n" }).joinToString(" · ") },
        ) { blueprint = it }
        else -> OptionsScreen(chosenBlueprint, chosenExpansion, back, onAdd)
    }
}

/** Ignora maiuscole e accenti: "Aether" non deve richiedere la grafia esatta. */
private fun String.searchable() =
    Normalizer.normalize(lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

@Composable
fun <T> Picker(
    title: String, key: Any, onBack: () -> Unit, load: suspend () -> List<T>,
    label: (T) -> String, detail: (T) -> String = { "" }, onPick: (T) -> Unit,
) = Page(title, onBack) { padding ->
    var entries by remember(key) { mutableStateOf<List<T>?>(null) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    var attempt by remember(key) { mutableIntStateOf(0) }
    var query by remember(key) { mutableStateOf("") }
    LaunchedEffect(key, attempt) {
        error = null
        error = failure { entries = load() }
    }
    Column(Modifier.padding(padding).fillMaxSize()) {
        val loaded = entries
        val problem = error
        when {
            problem != null -> Column(Modifier.padding(16.dp)) {
                Text(problem, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { attempt++ }) { Text("Riprova") }
            }
            loaded == null -> Loading()
            else -> {
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    label = { Text("Cerca") }, singleLine = true,
                )
                val words = query.searchable().split(" ").filter { it.isNotBlank() }
                val shown = remember(loaded, words) {
                    loaded.filter { entry ->
                        val text = "${label(entry)} ${detail(entry)}".searchable()
                        words.all { it in text }
                    }
                }
                if (shown.isEmpty()) Muted("Nessun risultato", Modifier.padding(16.dp))
                LazyColumn(Modifier.fillMaxSize()) {
                    items(shown) { entry ->
                        Column(Modifier.fillMaxWidth().clickable { onPick(entry) }.padding(horizontal = 16.dp, vertical = 14.dp)) {
                            Text(label(entry))
                            detail(entry).takeIf { it.isNotBlank() }?.let { Muted(it) }
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }
}

fun languageName(code: String): String {
    // CardTrader usa le sigle dei Paesi per giapponese e coreano.
    val locale = Locale.forLanguageTag(when (code) { "jp" -> "ja"; "kr" -> "ko"; else -> code })
    val name = locale.getDisplayName(Locale.ITALIAN)
    return if (name.isBlank()) code.uppercase() else name.replaceFirstChar { it.titlecase(Locale.ITALIAN) }
}

@Composable
fun OptionsScreen(blueprint: Blueprint, expansion: Expansion, onBack: () -> Unit, onAdd: (Watch) -> Unit) =
    Page(blueprint.name, onBack) { padding ->
        var language by remember { mutableStateOf(blueprint.languages.firstOrNull { it == "it" }) }
        var zeroOnly by remember { mutableStateOf(true) }
        var condition by remember { mutableStateOf("Near Mint".takeIf { blueprint.hasCondition }) }
        var foil by remember { mutableStateOf(if (blueprint.hasFoil) Foil.NONE else Foil.ANY) }
        var threshold by remember { mutableIntStateOf(5) }
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Muted(listOfNotNull(expansion.name, blueprint.version, blueprint.number?.let { "n. $it" }).joinToString(" · "))
            if (blueprint.languages.isNotEmpty()) {
                Choice("Lingua", listOf(null) + blueprint.languages, language, { it?.let(::languageName) ?: "Qualsiasi" }) { language = it }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Solo CT Zero", style = MaterialTheme.typography.titleSmall)
                    Muted("Considera solo i venditori CardTrader Zero")
                }
                Switch(zeroOnly, { zeroOnly = it })
            }
            if (blueprint.hasCondition) Choice("Condizione minima", listOf(null) + CONDITIONS, condition, { it ?: "Qualsiasi" }) { condition = it }
            if (blueprint.hasFoil) Choice("Foil", Foil.entries, foil, { it.label }) { foil = it }
            Choice("Avvisami se cambia almeno del", THRESHOLDS, threshold, { "$it%" }) { threshold = it }
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    onAdd(
                        Watch(
                            blueprintId = blueprint.id,
                            name = listOfNotNull(blueprint.name, blueprint.version?.let { "($it)" }).joinToString(" "),
                            expansion = expansion.name, language = language, zeroOnly = zeroOnly,
                            minCondition = condition, foil = foil, apiFoil = blueprint.apiFoil, thresholdPercent = threshold,
                        ),
                    )
                },
            ) { Text("Segui questa carta") }
        }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choice(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) = Column {
    Text(title, style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { FilterChip(it == selected, { onSelect(it) }, { Text(label(it)) }) }
    }
}
