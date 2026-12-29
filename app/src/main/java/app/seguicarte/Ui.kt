package app.seguicarte

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Typography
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val Barlow = FontFamily(
    Font(R.font.barlow_400, FontWeight.Normal), Font(R.font.barlow_500, FontWeight.Medium),
    Font(R.font.barlow_600, FontWeight.SemiBold), Font(R.font.barlow_700, FontWeight.Bold),
)

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = Barlow, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight,
    // Cifre della stessa larghezza: i prezzi si allineano in colonna.
    fontFeatureSettings = "tnum",
)

private val AppTypography = Typography(
    headlineLarge = style(38, 42, FontWeight.SemiBold),
    headlineMedium = style(26, 31, FontWeight.SemiBold),
    titleLarge = style(21, 26, FontWeight.SemiBold),
    titleMedium = style(18, 23, FontWeight.SemiBold),
    titleSmall = style(16, 21, FontWeight.SemiBold),
    bodyLarge = style(17, 24),
    bodyMedium = style(16, 22),
    bodySmall = style(14, 19),
    labelLarge = style(16, 20, FontWeight.SemiBold),
    labelMedium = style(13, 17, FontWeight.Medium),
    labelSmall = style(12, 16, FontWeight.Medium),
)

/** Il tappetino da gioco: lo sfondo verde delle intestazioni, uguale nei due temi. */
object Mat {
    val felt = Color(0xFF12403F)
    val ink = Color(0xFFFFFFFF)
    val muted = Color(0xFFA9C9C3)
    val up = Color(0xFFFF9C94)
    val down = Color(0xFF8FC6FF)
}
private val Amber = Color(0xFFF2B544)
private val AmberInk = Color(0xFF2B1D00)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) {
        darkColorScheme(
            primary = Color(0xFF8CCFC4), onPrimary = Color(0xFF05302E),
            secondaryContainer = Color(0xFF1F5653), onSecondaryContainer = Color(0xFFE0F3EF),
            tertiaryContainer = Amber, onTertiaryContainer = AmberInk,
            background = Color(0xFF0D1716), onBackground = Color(0xFFE8EFEC),
            surface = Color(0xFF0D1716), onSurface = Color(0xFFE8EFEC), onSurfaceVariant = Color(0xFF9DB0A9),
            surfaceContainer = Color(0xFF152220), surfaceContainerHigh = Color(0xFF1B2B28), surfaceContainerHighest = Color(0xFF22342F),
            outline = Color(0xFF4F625C), outlineVariant = Color(0xFF2A3B37),
        )
    } else {
        lightColorScheme(
            primary = Mat.felt, onPrimary = Color.White,
            secondaryContainer = Color(0xFFCFE8E2), onSecondaryContainer = Color(0xFF0B3331),
            tertiaryContainer = Amber, onTertiaryContainer = AmberInk,
            background = Color.White, onBackground = Color(0xFF14211F),
            surface = Color.White, onSurface = Color(0xFF14211F), onSurfaceVariant = Color(0xFF55655F),
            surfaceContainer = Color(0xFFF1F6F4), surfaceContainerHigh = Color(0xFFEAF1EE), surfaceContainerHighest = Color(0xFFE3ECE8),
            outline = Color(0xFF82958D), outlineVariant = Color(0xFFD5E0DB),
        )
    }
    MaterialTheme(colorScheme = colors, typography = AppTypography) {
        // Fuori da uno Scaffold non c'è uno stile predefinito: senza questo tornerebbe il font di sistema.
        ProvideTextStyle(MaterialTheme.typography.bodyMedium, content)
    }
}

@Composable
fun IconAction(icon: Int, label: String, onClick: () -> Unit) =
    IconButton(onClick) { Icon(painterResource(icon), label) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    fab: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) = Scaffold(
    topBar = {
        TopAppBar(
            title = { Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { onBack?.let { IconAction(R.drawable.ic_back, "Indietro", it) } },
            actions = actions,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Mat.felt, titleContentColor = Mat.ink,
                navigationIconContentColor = Mat.ink, actionIconContentColor = Mat.ink,
            ),
        )
    },
    floatingActionButton = fab,
    bottomBar = bottomBar,
    content = content,
)

/** Pulsante principale di una pagina, sempre visibile in basso. */
@Composable
fun BottomAction(label: String, onClick: () -> Unit) = Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
    Button(
        onClick, Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).heightIn(min = 52.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
    ) { Text(label, style = MaterialTheme.typography.titleSmall) }
}

@Composable
fun Tag(text: String, strong: Boolean = false) = Text(
    text, Modifier.background(
        if (strong) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        RoundedCornerShape(4.dp),
    ).padding(horizontal = 6.dp, vertical = 1.dp),
    color = if (strong) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.labelMedium, maxLines = 1,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterTags(watch: Watch) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
) { watch.filterTags().forEach { Tag(it, strong = it == "CT Zero") } }

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) = OutlinedTextField(
    value, onChange, modifier.fillMaxWidth(), placeholder = { Text(hint) }, singleLine = true,
    leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) }, shape = RoundedCornerShape(12.dp),
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
)

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
)

@Composable
fun Percent(percent: Double?, onMat: Boolean = false) {
    if (percent == null) return
    val color = when {
        percent > 0 -> if (onMat) Mat.up else colorResource(R.color.up)
        percent < 0 -> if (onMat) Mat.down else colorResource(R.color.down)
        else -> if (onMat) Mat.muted else MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(formatPercent(percent), color = color, style = MaterialTheme.typography.titleSmall)
}

@Composable
fun HomeScreen(
    views: List<WatchView>, loaded: Boolean, updated: String?, error: String?, checking: Boolean,
    onRefresh: () -> Unit, onAdd: () -> Unit, onSettings: () -> Unit, onSelect: (Long) -> Unit,
) = Page(
    title = "Segui Carte",
    actions = {
        if (checking) Box(Modifier.size(48.dp), Alignment.Center) {
            CircularProgressIndicator(Modifier.size(20.dp).semantics { contentDescription = "Controllo i prezzi" }, Mat.ink, 2.dp)
        } else IconAction(R.drawable.ic_refresh, "Aggiorna i prezzi", onRefresh)
        IconAction(R.drawable.ic_settings, "Impostazioni", onSettings)
    },
    fab = {
        if (views.isNotEmpty()) ExtendedFloatingActionButton(
            onClick = onAdd, containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer, shape = RoundedCornerShape(16.dp),
        ) {
            Icon(painterResource(R.drawable.ic_add), null)
            Text("Aggiungi carta", Modifier.padding(start = 8.dp))
        }
    },
) { padding ->
    LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 104.dp)) {
        if (views.isNotEmpty()) item { MoversMat(summarize(views), updated, onSelect) }
        if (error != null) item {
            Text(
                error, Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer).padding(16.dp, 12.dp),
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
        if (loaded && views.isEmpty()) item {
            Column(
                Modifier.fillMaxWidth().padding(32.dp, 72.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally,
            ) {
                Text("Scegli la prima carta da seguire", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Text(
                    "Il prezzo viene controllato ogni ora e ricevi una notifica quando cambia.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
                Button(
                    onAdd, Modifier.padding(top = 12.dp).heightIn(min = 52.dp), shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    ),
                ) { Text("Aggiungi carta") }
            }
        }
        items(views, key = { it.watch.id }) { view -> WatchRow(view) { onSelect(view.watch.id) } }
    }
}

/** Le carte che si sono mosse di più, posate sul tappetino. */
@Composable
private fun MoversMat(summary: Summary, updated: String?, onSelect: (Long) -> Unit) = Column(
    Modifier.fillMaxWidth().background(Mat.felt).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
) {
    val moved = summary.movers.filter { (it.percent ?: 0.0) != 0.0 }.take(3)
    Text(
        if (moved.isEmpty()) "Prezzi stabili" else movesLabel(summary),
        color = Mat.ink, style = MaterialTheme.typography.headlineMedium,
    )
    Text(
        "Ultimi 7 giorni, ${countLabel(summary.total)}" + (updated?.let { ". Aggiornato: $it" } ?: ""),
        color = Mat.muted, style = MaterialTheme.typography.bodySmall,
    )
    if (moved.isNotEmpty()) Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(14.dp)) {
        moved.forEach { view ->
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable { onSelect(view.watch.id) }
                    .semantics { contentDescription = view.watch.name },
            ) {
                CardImage(view.watch.image?.let(::largeImage), Modifier.fillMaxWidth(), view.watch.name)
                Text(
                    view.watch.priceLabel(), Modifier.padding(top = 8.dp), color = Mat.ink,
                    style = MaterialTheme.typography.titleMedium, maxLines = 1,
                )
                Percent(view.percent, onMat = true)
            }
        }
        // Con una o due carte le altre non si allargano a tutto lo schermo.
        repeat(3 - moved.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun WatchRow(view: WatchView, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val watch = view.watch
    CardImage(watch.image, Modifier.width(56.dp))
    Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
        Text(watch.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Muted(watch.expansion)
        FilterTags(watch)
    }
    Column(horizontalAlignment = Alignment.End) {
        if (watch.price == null) Text(
            watch.priceLabel(), Modifier.widthIn(max = 84.dp), textAlign = TextAlign.End,
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
        ) else Text(watch.priceLabel(), style = MaterialTheme.typography.titleMedium)
        Percent(view.percent)
    }
}

@Composable
fun TokenScreen(
    replacing: Boolean, onBack: () -> Unit, onBatterySettings: () -> Unit,
    verify: suspend (String) -> Unit, onSaved: (String) -> Unit,
    onOpenSite: () -> Unit, clipboard: () -> String?,
) = Page(title = if (replacing) "Impostazioni" else "Segui Carte", onBack = onBack.takeIf { replacing }) { padding ->
    var value by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun save(text: String) {
        // Un token copiato può contenere spazi o a capo, non ammessi nell'intestazione HTTP.
        val token = text.filterNot(Char::isWhitespace)
        scope.launch {
            busy = true
            error = failure { verify(token); onSaved(token) }
            busy = false
        }
    }
    fun paste() {
        val token = tokenIn(clipboard())
        if (token == null) {
            error = "Il testo copiato non è un codice CardTrader. Copialo dal sito e riprova."
        } else {
            value = token
            save(token)
        }
    }
    Column(
        Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(if (replacing) "Sostituisci il codice CardTrader" else "Collega CardTrader", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Accedi al sito di CardTrader, apri le impostazioni del profilo e copia il codice di accesso API (token). " +
                "Poi torna qui e incollalo.",
        )
        OutlinedButton(onOpenSite, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(12.dp)) {
            Text("Apri CardTrader")
        }
        Button(
            ::paste, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !busy, shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            ),
        ) { Text(if (busy) "Verifica…" else "Incolla il codice") }
        OutlinedTextField(
            value, { value = it; error = null }, Modifier.fillMaxWidth(),
            label = { Text("Codice di accesso") }, singleLine = true, isError = error != null,
            visualTransformation = PasswordVisualTransformation(),
            supportingText = error?.let { { Text(it) } }, shape = RoundedCornerShape(12.dp),
        )
        // Per chi scrive il codice a mano o riprova dopo un errore.
        if (value.isNotBlank()) Button(
            { save(value) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !busy, shape = RoundedCornerShape(12.dp),
        ) { Text("Verifica e salva") }
        Muted("Il codice resta su questo telefono e viene inviato solo a CardTrader.")
        if (replacing) {
            HorizontalDivider()
            Text("Controlli in ritardo?", style = MaterialTheme.typography.titleMedium)
            Text("I prezzi si controllano circa ogni ora. Se arrivano tardi, togli a Segui Carte il risparmio batteria.")
            OutlinedButton(onBatterySettings, shape = RoundedCornerShape(12.dp)) { Text("Apri impostazioni batteria") }
        }
    }
}

/** Il token contenuto nel testo copiato, o null se è altro: gli appunti non vanno inviati a CardTrader. */
fun tokenIn(text: String?): String? = text?.trim()?.removePrefix("Bearer ")?.filterNot(Char::isWhitespace)
    ?.takeIf { Regex("""eyJ[\w-]+\.[\w-]+\.[\w-]+""").matches(it) }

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
