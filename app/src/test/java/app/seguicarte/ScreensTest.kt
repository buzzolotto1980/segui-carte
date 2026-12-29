package app.seguicarte

import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.click
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Prova schermate e widget e ne salva un'immagine in build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "it-w393dp-h800dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val day = CHANGE_WINDOW_MS / 7
    private val now = 1_798_000_000_000
    private val views = listOf(
        view(1, "Drago delle Vette", 410, 500, "it"),
        view(2, "Sentinella di Vetro", 2200, 2018, "en", zero = false),
        view(3, "Mago della Marea con un nome davvero molto lungo", 135, 144, "it"),
        view(4, "Foresta Antica", 90, 90, "it"),
        view(5, "Carta senza offerte", null, 700, "it"),
    )

    private fun view(id: Long, name: String, cents: Long?, before: Long, language: String, zero: Boolean = true) = WatchView(
        watch(language = language, zeroOnly = zero, minCondition = "Near Mint", name = name)
            .copy(id = id, price = cents?.let(::eur), checkedAt = now), eur(before),
    )

    private fun show(content: @Composable () -> Unit) = rule.setContent { AppTheme { Surface { content() } } }

    private fun save(name: String, view: View = rule.activity.window.decorView) {
        rule.waitForIdle()
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream()
            .use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun home(name: String) {
        var selected = 0L
        show { HomeScreen(views, true, "14:05", null, false, {}, {}, {}, { selected = it }) }
        rule.onNodeWithText("▲ 1 salita   ▼ 2 scese").assertExists()
        rule.onNodeWithText("non disponibile").assertExists()
        save(name)
        rule.onNodeWithText("Sentinella di Vetro").performClick()
        assertEquals(2L, selected)
    }

    @Test fun `lista`() = home("home")
    @Test @Config(qualifiers = "it-w393dp-h800dp-night-xhdpi") fun `lista scura`() = home("home-scura")

    @Test fun `primo avvio con codice rifiutato e poi corretto`() {
        val saved = mutableListOf<String>()
        show {
            TokenScreen(false, {}, {}, { if (it != "giusto") throw ApiException("rifiutato", true) }, saved::add, {}, { null })
        }
        val field = rule.onNode(hasSetTextAction())
        field.performTextInput("sbagliato")
        rule.onNodeWithText("Verifica e salva").performClick()
        rule.onNodeWithText("rifiutato").assertExists()
        assertEquals(emptyList<String>(), saved)
        save("codice")
    }

    @Test fun `incolla verifica e salva solo un vero codice`() {
        var copied: String? = "un messaggio privato"
        val sent = mutableListOf<String>()
        val saved = mutableListOf<String>()
        var opened = false
        show { TokenScreen(false, {}, {}, { sent.add(it) }, saved::add, { opened = true }, { copied }) }
        save("codice-vuoto")
        rule.onNodeWithText("Apri CardTrader").performClick()
        assertTrue(opened)
        rule.onNodeWithText("Incolla il codice").performClick()
        rule.onNodeWithText("Il testo copiato non è un codice", substring = true).assertExists()
        assertEquals(emptyList<String>(), sent)
        copied = " Bearer eyJhbGci.eyJ_a-b.c1-_\n"
        rule.onNodeWithText("Incolla il codice").performClick()
        rule.waitForIdle()
        assertEquals(listOf("eyJhbGci.eyJ_a-b.c1-_"), sent)
        assertEquals(sent, saved)
    }

    @Test fun `grafico anche con un solo prezzo`() {
        show { DetailScreen(views[0], listOf(HistoryPoint(now - 2 * day, eur(410))), now, {}, {}, {}, {}) }
        rule.onNodeWithText("Nessun cambiamento finora: € 4,10").assertExists()
        save("dettaglio-un-prezzo")
    }

    @Test @Config(qualifiers = "it-w393dp-h800dp-night-xhdpi") fun `il grafico dice il prezzo nel punto toccato`() {
        val history = listOf(HistoryPoint(now - 10 * day, eur(500)), HistoryPoint(now - 5 * day, null), HistoryPoint(now - 2 * day, eur(410)))
        show { DetailScreen(views[0], history, now, {}, {}, {}, {}) }
        val chart = rule.onNodeWithContentDescription("Grafico del prezzo", substring = true)
        chart.performTouchInput { click(percentOffset(0.6f, 0.5f)) }
        rule.onNodeWithText("  non disponibile", substring = true).assertExists()
        chart.performTouchInput { swipe(percentOffset(0.6f, 0.5f), percentOffset(0.2f, 0.5f)) }
        rule.onNodeWithText("  € 5,00", substring = true).assertExists()
        save("dettaglio-tocco")
    }

    @Test fun `dettaglio`() {
        val history = listOf(
            HistoryPoint(now - 9 * day, eur(500)), HistoryPoint(now - 6 * day, eur(520)), HistoryPoint(now - 4 * day, null),
            HistoryPoint(now - 3 * day, eur(470)), HistoryPoint(now - day, eur(410)),
        )
        var threshold = 0
        var removed = false
        show { DetailScreen(views[0], history, now, {}, { threshold = it }, {}, { removed = true }) }
        save("dettaglio")
        rule.onNodeWithText("10%").performScrollTo().performClick()
        assertEquals(10, threshold)
        rule.onNodeWithText("Smetti di seguire").performScrollTo().performClick()
        assertEquals(false, removed)
        rule.onNode(hasText("Annulla")).performClick()
        assertEquals(false, removed)
    }

    @Test fun `aggiunta completa di una carta`() {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse().setBody(
                when (request.path) {
                    "/games" -> """{"array":[{"id":1,"name":"Magic"},{"id":5,"name":"Pokemon"}]}"""
                    "/expansions" -> """[{"id":7,"game_id":1,"code":"abc","name":"Prima Edizione"},{"id":8,"game_id":5,"code":"x","name":"Altro gioco"}]"""
                    "/blueprints/export?expansion_id=7" -> """[{"id":10,"name":"Drago Élite","version":null,"fixed_properties":{"collector_number":"12"},
                        "editable_properties":[{"name":"condition","possible_values":["Near Mint"]},{"name":"mtg_language","possible_values":["en","it","zh-CN"]},{"name":"mtg_foil","possible_values":[true,false]}]},
                        {"id":11,"name":"Foresta","editable_properties":[]}]"""
                    else -> "{}"
                },
            )
        }
        server.start()
        val added = mutableListOf<Watch>()
        val catalog = Catalog(CardTraderApi("t", server.url("").toString().trimEnd('/')), CardIndex.inMemory(rule.activity))
        var lastGame: Game? = null
        show { AddScreen(catalog, null, { lastGame = it }, {}, added::add) }
        fun pick(text: String) {
            rule.waitUntil(10_000) { rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText(text).performClick()
        }
        pick("Magic")
        assertEquals(Game(1, "Magic"), lastGame)
        pick("Sfoglia per edizione")
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Prima Edizione")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Altro gioco").assertDoesNotExist()
        pick("Prima Edizione")
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Foresta")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasSetTextAction()).performTextInput("elite drago")
        rule.onNodeWithText("Foresta").assertDoesNotExist()
        save("scelta-carta")
        pick("Drago Élite")
        save("opzioni")
        rule.onNodeWithText("Inglese").performClick()
        rule.onNodeWithText("Solo foil").performScrollTo().performClick()
        rule.onNodeWithText("Segui questa carta").performClick()
        assertEquals(
            Watch(
                blueprintId = 10, name = "Drago Élite", expansion = "Prima Edizione", language = "en", zeroOnly = true,
                minCondition = "Near Mint", foil = Foil.ONLY, apiFoil = true, thresholdPercent = 5, image = "",
            ),
            added.single(),
        )
        server.shutdown()
    }

    @Test fun `ricerca diretta con le immagini delle edizioni`() {
        val server = MockWebServer()
        val base by lazy { server.url("").toString().trimEnd('/') }
        fun picture(color: Int) = okio.Buffer().apply {
            Bitmap.createBitmap(180, 251, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
                .compress(Bitmap.CompressFormat.PNG, 100, outputStream())
        }
        fun card(id: Int, name: String) = """{"id":$id,"name":"$name","version":null,"fixed_properties":{"collector_number":"$id"},
            "image_url":"$base/uploads/preview_$id.png","editable_properties":[{"name":"mtg_language","possible_values":["en","it"]}]}"""
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path!!
                return when {
                    path == "/expansions" -> MockResponse().setBody(
                        (1..3).joinToString(",", "[", "]") { """{"id":$it,"game_id":1,"code":"e$it","name":"Edizione $it"}""" })
                    path.startsWith("/blueprints/export") -> {
                        val id = path.last().digitToInt()
                        MockResponse().setBody("[${card(id, "Drago Élite")},${card(id + 10, "Foresta $id")}]")
                    }
                    path == "/marketplace/products?blueprint_id=1" -> MockResponse().setBody("""{"1":[
                        {"price":{"cents":120,"currency":"EUR"},"properties_hash":{"condition":"Poor"},"user":{"can_sell_via_hub":false}},
                        {"price":{"cents":150,"currency":"EUR"},"properties_hash":{"condition":"Near Mint"},"user":{"can_sell_via_hub":true}}]}""")
                    path == "/marketplace/products?blueprint_id=2" -> MockResponse().setBody("""{"2":[]}""")
                    "/uploads/" in path -> MockResponse().setHeader("Content-Type", "image/png")
                        .setBody(picture(listOf(0xFF3B6E8F, 0xFF8F3B4E, 0xFF4E8F3B)[path.filter(Char::isDigit).toInt() % 3].toInt()))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        val added = mutableListOf<Watch>()
        val catalog = Catalog(CardTraderApi("t", base), CardIndex.inMemory(rule.activity))
        show { AddScreen(catalog, Game(1, "Magic"), {}, {}, added::add) }
        fun await(text: String) =
            rule.waitUntil(10_000) { rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasSetTextAction()).performTextInput("elite dra")
        await("3 versioni")
        rule.onNodeWithText("Foresta 1").assertDoesNotExist()
        Thread.sleep(500)
        save("ricerca")
        rule.onNodeWithText("Drago Élite").performClick()
        await("Edizione 2")
        await("da € 1,20")
        rule.onNodeWithText("CT Zero da € 1,50").assertExists()
        await("Nessuna offerta")
        await("Prezzo non caricato")
        Thread.sleep(500)
        save("edizioni")
        val images = generateSequence { server.takeRequest(0, java.util.concurrent.TimeUnit.SECONDS)?.path }.filter { "show_" in it }
        assertEquals(setOf("/uploads/show_1.png", "/uploads/show_2.png", "/uploads/show_3.png"), images.toSet())
        rule.onNodeWithText("Edizione 2").performClick()
        await("Segui questa carta")
        Thread.sleep(300)
        save("opzioni-immagine")
        rule.onNodeWithText("Segui questa carta").performClick()
        assertEquals(listOf(2L, "Drago Élite", "Edizione 2", "it"), added.single().let { listOf(it.blueprintId, it.name, it.expansion, it.language) })
        server.shutdown()
    }

    private fun widget(name: String, heightDp: Int, summary: Summary, settings: Settings): View {
        val activity = rule.activity
        val density = activity.resources.displayMetrics.density
        lateinit var view: View
        rule.runOnUiThread {
            val parent = FrameLayout(activity)
            view = SummaryWidget.build(activity, summary, settings, heightDp).apply(activity, parent)
            val (w, h) = (350 * density).toInt() to (heightDp * density).toInt()
            view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, w, h)
        }
        save(name, view)
        return view
    }

    private fun widgets(suffix: String) {
        val settings = Settings(rule.activity)
        val rows = { view: View -> view.findViewById<LinearLayout>(R.id.rows) }
        val message = { view: View -> view.findViewById<TextView>(R.id.message) }
        settings.token = null
        assertEquals(View.VISIBLE, message(widget("widget-vuoto$suffix", 110, summarize(emptyList()), settings)).visibility)
        settings.token = "t"
        settings.lastSuccess = System.currentTimeMillis()
        val medium = rows(widget("widget-medio$suffix", 180, summarize(views), settings))
        assertEquals(3, medium.childCount)
        assertEquals("Drago delle Vette", medium.getChildAt(0).findViewById<TextView>(R.id.name).text)
        assertEquals("▼ −18%", medium.getChildAt(0).findViewById<TextView>(R.id.percent).text)
        assertEquals(0, rows(widget("widget-basso$suffix", 60, summarize(views), settings)).childCount)
        settings.lastError = "CardTrader ha rifiutato il codice di accesso"
        val failed = widget("widget-errore$suffix", 260, summarize(views), settings)
        assertEquals("CardTrader ha rifiutato il codice di accesso", message(failed).text)
        assertEquals(4, rows(failed).childCount)
    }

    @Test fun `widget`() = widgets("")
    @Test @Config(qualifiers = "it-w393dp-h800dp-night-xhdpi") fun `widget scuro`() = widgets("-scuro")

    @Test fun `notifica`() {
        val context: Context = rule.activity
        Notifications.createChannel(context)
        Notifications.show(context, listOf(Alert(views[0].watch, eur(500), eur(410))))
        val shown = shadowOf(context.getSystemService(NotificationManager::class.java)).getNotification(1)
        assertEquals("▼ −18%  Drago delle Vette", shown.extras.getString("android.title"))
        assertEquals(true, shown.extras.getString("android.text")!!.startsWith("€ 4,10 (prima € 5,00)"))
    }
}
