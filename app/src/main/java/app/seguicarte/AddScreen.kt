package app.seguicarte

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

val THRESHOLDS = listOf(1, 3, 5, 10, 15, 25)

/** Catalogo CardTrader; l'elenco delle edizioni è unico per tutti i giochi e si scarica una volta. */
class Catalog(private val api: CardTraderApi, private val index: CardIndex) {
    private var expansions: List<Expansion>? = null

    suspend fun games() = io { api.games() }
    suspend fun expansions(gameId: Long) =
        (expansions ?: io { api.expansions() }.also { expansions = it }).filter { it.gameId == gameId }
    suspend fun blueprints(expansionId: Long) = io { api.blueprints(expansionId) }

    suspend fun updateIndex(gameId: Long, onProgress: (Int, Int) -> Unit) =
        index.update(gameId, api, System.currentTimeMillis(), onProgress)
    suspend fun search(gameId: Long, query: String) = index.search(gameId, query)
    suspend fun editions(gameId: Long, name: String) = index.editions(gameId, name)

    private val quotes = ConcurrentHashMap<Long, Quote>()
    private val quoteSlots = Semaphore(4)

    /** Prezzi attuali di una versione, conservati finché la schermata di aggiunta è aperta. */
    suspend fun quote(blueprintId: Long): Quote = quotes[blueprintId] ?: quoteSlots.withPermit {
        io { quote(api.offers(blueprintId)) }.also { quotes[blueprintId] = it }
    }

    /** L'indice non contiene lingue e finiture: si leggono dall'edizione quando la carta è scelta. */
    suspend fun blueprint(edition: Edition): Blueprint =
        blueprints(edition.expansion.id).firstOrNull { it.id == edition.blueprintId }
            ?: throw ApiException("Questa carta non è più nel catalogo di CardTrader")

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }
}

@Composable
fun AddScreen(catalog: Catalog, lastGame: Game?, onGame: (Game) -> Unit, onClose: () -> Unit, onAdd: (Watch) -> Unit) {
    var game by remember { mutableStateOf(lastGame) }
    var choosingGame by remember { mutableStateOf(lastGame == null) }
    var query by remember { mutableStateOf("") }
    var name by remember { mutableStateOf<String?>(null) }
    var browsing by remember { mutableStateOf(false) }
    var expansion by remember { mutableStateOf<Expansion?>(null) }
    var blueprint by remember { mutableStateOf<Blueprint?>(null) }
    var opening by remember { mutableStateOf<Job?>(null) }
    var openError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val (status, retry) = rememberIndexStatus(game, catalog::updateIndex)

    fun back() {
        opening?.cancel()
        opening = null
        openError = null
        when {
            blueprint != null -> { blueprint = null; if (!browsing) expansion = null }
            expansion != null -> expansion = null
            browsing -> browsing = false
            name != null -> name = null
            choosingGame && game != null -> choosingGame = false
            else -> onClose()
        }
    }
    BackHandler(onBack = ::back)

    val chosenGame = game
    val chosenName = name
    val chosenExpansion = expansion
    val chosenBlueprint = blueprint
    when {
        chosenGame == null || choosingGame -> Picker("Scegli il gioco", "games", ::back, { catalog.games() }, { it.name }) {
            game = it
            choosingGame = false
            onGame(it)
        }
        chosenBlueprint != null && chosenExpansion != null -> OptionsScreen(chosenBlueprint, chosenExpansion, ::back, onAdd)
        browsing && chosenExpansion == null -> Picker(
            "Scegli l'edizione", chosenGame.id, ::back, { catalog.expansions(chosenGame.id) },
            { it.name }, { it.code.uppercase() },
        ) { expansion = it }
        browsing && chosenExpansion != null -> Picker(
            "Scegli la carta", chosenExpansion.id, ::back, { catalog.blueprints(chosenExpansion.id) },
            { it.name }, { listOfNotNull(it.version, it.number?.let { n -> "n. $n" }).joinToString(", ") }, { it.image }, { QuoteLabel(it.id, catalog::quote) },
        ) { blueprint = it }
        chosenName != null -> EditionsScreen(
            chosenName, { catalog.editions(chosenGame.id, chosenName) }, catalog::quote, opening != null, openError, ::back,
        ) { edition ->
            opening = scope.launch {
                openError = failure {
                    blueprint = catalog.blueprint(edition)
                    expansion = edition.expansion
                }
                opening = null
            }
        }
        else -> SearchScreen(
            chosenGame, query, { query = it }, status, retry, { catalog.search(chosenGame.id, it) }, ::back,
            onChangeGame = { choosingGame = true }, onBrowse = { browsing = true }, onPick = { name = it },
        )
    }
}

@Composable
fun <T> Picker(
    title: String, key: Any, onBack: () -> Unit, load: suspend () -> List<T>,
    label: (T) -> String, detail: (T) -> String = { "" },
    image: ((T) -> String?)? = null, footer: @Composable (T) -> Unit = {}, onPick: (T) -> Unit,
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
                SearchField(query, { query = it }, "Cerca", Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp))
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
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(entry) }
                                .padding(horizontal = 16.dp, vertical = if (image == null) 14.dp else 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (image != null) CardImage(image(entry), Modifier.width(48.dp))
                            Column {
                                Text(label(entry), style = MaterialTheme.typography.titleSmall)
                                detail(entry).takeIf { it.isNotBlank() }?.let { Muted(it) }
                                footer(entry)
                            }
                        }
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
fun OptionsScreen(blueprint: Blueprint, expansion: Expansion, onBack: () -> Unit, onAdd: (Watch) -> Unit) {
    var language by remember { mutableStateOf(blueprint.languages.firstOrNull { it == "it" }) }
    var zeroOnly by remember { mutableStateOf(true) }
    var condition by remember { mutableStateOf("Near Mint".takeIf { blueprint.hasCondition }) }
    var foil by remember { mutableStateOf(if (blueprint.hasFoil) Foil.NONE else Foil.ANY) }
    var threshold by remember { mutableIntStateOf(5) }
    val name = listOfNotNull(blueprint.name, blueprint.version?.let { "($it)" }).joinToString(" ")
    Page(
        "Cosa vuoi seguire", onBack,
        bottomBar = {
            BottomAction("Segui questa carta") {
                onAdd(
                    Watch(
                        blueprintId = blueprint.id, name = name, expansion = expansion.name, language = language,
                        zeroOnly = zeroOnly, minCondition = condition, foil = foil, apiFoil = blueprint.apiFoil,
                        thresholdPercent = threshold, image = blueprint.image.orEmpty(),
                    ),
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            CardHeader(blueprint.image, blueprint.name) {
                Text(name, color = Mat.ink, style = MaterialTheme.typography.headlineMedium)
                Text(expansion.name, color = Mat.muted)
                blueprint.number?.let { Text("n. $it", color = Mat.muted) }
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(
                    Modifier.fillMaxWidth().toggleable(zeroOnly, role = Role.Switch) { zeroOnly = it },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Solo CT Zero", style = MaterialTheme.typography.titleSmall)
                        Muted("Considera solo i venditori CardTrader Zero")
                    }
                    Switch(zeroOnly, null)
                }
                if (blueprint.languages.isNotEmpty()) {
                    Choice("Lingua", listOf(null) + blueprint.languages, language, { it?.let(::languageName) ?: "Qualsiasi" }) { language = it }
                }
                if (blueprint.hasCondition) Choice("Condizione minima", listOf(null) + CONDITIONS, condition, { it ?: "Qualsiasi" }) { condition = it }
                if (blueprint.hasFoil) Choice("Foil", Foil.entries, foil, { it.label }) { foil = it }
                Choice("Avvisami se cambia almeno del", THRESHOLDS, threshold, { "$it%" }) { threshold = it }
            }
        }
    }
}

/** Una carta grande sul tappetino, con le sue informazioni accanto. */
@Composable
fun CardHeader(image: String?, name: String, content: @Composable ColumnScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().background(Mat.felt).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
    horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically,
) {
    CardImage(image?.let(::largeImage), Modifier.width(132.dp), name)
    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp), content = content)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choice(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) = Column {
    Text(title, style = MaterialTheme.typography.titleSmall)
    // 40 dp invece di 48: le righe restano toccabili e le scelte stanno in una schermata.
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp) {
        FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { FilterChip(it == selected, { onSelect(it) }, { Text(label(it)) }) }
        }
    }
}
