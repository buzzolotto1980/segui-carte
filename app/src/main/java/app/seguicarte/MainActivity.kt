package app.seguicarte

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var requestedWatch by mutableLongStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // L'intestazione è scura in entrambi i temi: icone di stato sempre chiare.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        if (savedInstanceState == null) requestedWatch = intent.getLongExtra(EXTRA_WATCH, 0)
        setContent { AppTheme { SeguiCarte(requestedWatch) { requestedWatch = 0 } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requestedWatch = intent.getLongExtra(EXTRA_WATCH, 0)
    }

    companion object { const val EXTRA_WATCH = "watch" }
}

private sealed interface Screen {
    data object Home : Screen
    data object Add : Screen
    data object Token : Screen
    data class Detail(val id: Long) : Screen
}

@Composable
private fun SeguiCarte(requestedWatch: Long, onRequestHandled: () -> Unit) {
    val context = LocalContext.current
    val store = remember { Store.get(context) }
    val settings = remember { Settings(context) }
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf(settings.token) }
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    val version by store.version.collectAsState()
    val views by produceState<List<WatchView>?>(null, version) {
        value = withContext(Dispatchers.IO) { store.views(System.currentTimeMillis()) }
    }
    val checking by remember { WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(PriceWorker.NOW) }
        .collectAsState(emptyList())

    /** Modifica i dati e allinea il widget, fuori dal thread principale. */
    fun edit(block: () -> Unit) {
        scope.launch(Dispatchers.IO) {
            block()
            SummaryWidget.updateAll(context)
        }
    }

    LaunchedEffect(requestedWatch) {
        if (requestedWatch != 0L) {
            screen = Screen.Detail(requestedWatch)
            onRequestHandled()
        }
    }
    // Le carte aggiunte prima della versione 1.3 non hanno l'immagine: si recupera una volta sola.
    val withoutImage = views.orEmpty().filter { it.watch.image == null }.map { it.watch.id to it.watch.blueprintId }
    LaunchedEffect(token, withoutImage.isEmpty()) {
        val api = CardTraderApi(token ?: return@LaunchedEffect)
        withContext(Dispatchers.IO) {
            for ((id, blueprintId) in withoutImage) failure { store.setImage(id, api.image(blueprintId)) }
        }
    }
    AskForNotifications(enabled = token != null)
    BackHandler(enabled = screen != Screen.Home && screen != Screen.Add) { screen = Screen.Home }

    val current = screen
    val savedToken = token
    when {
        savedToken == null || current == Screen.Token -> TokenScreen(
            replacing = savedToken != null,
            onBack = { screen = Screen.Home },
            onBatterySettings = { context.open(Intent(ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) },
            verify = { withContext(Dispatchers.IO) { CardTraderApi(it).verify() } },
            onSaved = {
                settings.token = it
                settings.lastError = null
                token = it
                screen = Screen.Home
                PriceWorker.runNow(context, queue = true)
            },
            onOpenSite = { context.open(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.cardtrader.com"))) },
            clipboard = {
                context.getSystemService(ClipboardManager::class.java).primaryClip
                    ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
            },
        )
        current == Screen.Add -> AddScreen(
            catalog = remember(savedToken) { Catalog(CardTraderApi(savedToken), CardIndex.get(context)) },
            lastGame = remember { settings.lastGame },
            onGame = { settings.lastGame = it },
            onClose = { screen = Screen.Home },
            onAdd = { watch ->
                screen = Screen.Home
                edit {
                    store.add(watch)
                    PriceWorker.runNow(context, queue = true)
                }
            },
        )
        current is Screen.Detail && views?.any { it.watch.id == current.id } != false -> {
            val view = views?.firstOrNull { it.watch.id == current.id } ?: return
            val history by produceState(emptyList<HistoryPoint>(), current.id, version) {
                value = withContext(Dispatchers.IO) { store.history(current.id) }
            }
            DetailScreen(
                view = view, history = history, now = System.currentTimeMillis(),
                onBack = { screen = Screen.Home },
                onThreshold = { edit { store.setThreshold(current.id, it) } },
                onOpen = {
                    context.open(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.cardtrader.com/cards/${view.watch.blueprintId}")))
                },
                onRemove = {
                    screen = Screen.Home
                    edit { store.remove(current.id) }
                },
            )
        }
        else -> HomeScreen(
            views = views.orEmpty(),
            loaded = views != null,
            updated = remember(version) { settings.lastSuccess }?.let { timeLabel(context, it) },
            error = remember(version, token) { settings.lastError },
            checking = checking.any { !it.state.isFinished },
            onRefresh = { PriceWorker.runNow(context) },
            onAdd = { screen = Screen.Add },
            onSettings = { screen = Screen.Token },
            onSelect = { screen = Screen.Detail(it) },
        )
    }
}

@Composable
private fun AskForNotifications(enabled: Boolean) {
    if (Build.VERSION.SDK_INT < 33) return
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(enabled) { if (enabled) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
}

private fun Context.open(intent: Intent) {
    runCatching { startActivity(intent) }
}
