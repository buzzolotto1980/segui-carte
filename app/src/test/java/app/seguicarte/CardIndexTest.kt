package app.seguicarte

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
class CardIndexTest {
    private val index = CardIndex.inMemory(ApplicationProvider.getApplicationContext<Context>())
    private val server = MockWebServer()
    private val downloads = CopyOnWriteArrayList<Long>()
    private var status: (Long) -> Int = { 200 }
    private var cards = mapOf(
        1L to listOf("Lim-Dûl's Vault", "Bolt"), 2L to listOf("Lightning Bolt", "Bolt", "Boltwing"), 40L to listOf("Lightning Bolt"),
    )
    private val api by lazy { CardTraderApi("t", server.url("").toString().trimEnd('/')) {} }

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path == "/expansions") return MockResponse().setBody(
                    (cards.keys + (41L..69L)).sorted().joinToString(",", "[", ",${expansion(99, 5)}]") { expansion(it, 1) })
                val id = request.path!!.substringAfter('=').toLong()
                downloads += id
                return MockResponse().setResponseCode(status(id)).setBody(
                    cards[id].orEmpty().withIndex().joinToString(",", "[", "]") { (i, n) ->
                        """{"id":${id * 100 + i},"name":"$n","version":"","image_url":"https://x/assets/fallbacks/none.png"}"""
                    },
                )
            }
        }
        server.start()
    }
    @After fun stop() = server.shutdown()

    private fun expansion(id: Long, game: Long) = """{"id":$id,"game_id":$game,"code":"c$id","name":"Set $id"}"""
    private fun update(now: Long = 0) = runBlocking { index.update(1, api, now) { _, _ -> } }
    private fun search(text: String) = runBlocking { index.search(1, text) }.map { it.name to it.editions }

    @Test fun `trova parti del nome ignorando accenti e punteggiatura`() {
        assertEquals(0, update())
        assertEquals(listOf("Lim-Dûl's Vault" to 1), search("lim dul"))
        assertEquals(listOf("Bolt" to 2, "Boltwing" to 1, "Lightning Bolt" to 2), search("bolt"))
        assertEquals(listOf("Lightning Bolt" to 2), search("BOLT light"))
        assertEquals(emptyList<Any>(), search("%"))
        assertEquals(emptyList<Any>(), search("b"))
        assertEquals(emptyList<Any>(), runBlocking { index.search(5, "bolt") })
        val editions = runBlocking { index.editions(1, "Lightning Bolt") }
        assertEquals(listOf("Set 2", "Set 40"), editions.map { it.expansion.name })
        assertEquals(null, editions[0].image)
    }

    @Test fun `aggiunge subito le espansioni nuove e ricontrolla le altre col tempo`() {
        val day = 24L * 60 * 60 * 1000
        update()
        assertEquals(32, downloads.size)
        downloads.clear()
        update(now = day - 1)
        assertEquals(0, downloads.size)

        cards = cards + (70L to listOf("Carta Nuovissima"))
        update(now = day - 1)
        assertEquals(listOf(70L), downloads.toList())
        assertEquals(listOf("Carta Nuovissima" to 1), search("nuovissima"))

        // Una carta annunciata in un'espansione recente, e una promo aggiunta a un'edizione vecchia.
        cards = cards + (70L to listOf("Carta Nuovissima", "Appena Annunciata")) + (1L to listOf("Bolt", "Promo Tardiva"))
        downloads.clear()
        update(now = 2 * day)
        assertEquals((41L..70L).toSet(), downloads.toSet())
        assertEquals(1, search("annunciata").size)
        assertEquals(0, search("tardiva").size)
        update(now = 31 * day)
        assertEquals(1, search("tardiva").size)
        assertEquals(listOf("Lightning Bolt" to 2), search("lightning"))
    }

    @Test fun `un'edizione non riuscita si riprova la volta dopo`() {
        status = { if (it == 2L) 500 else 200 }
        assertEquals(1, update())
        assertEquals(listOf("Lightning Bolt" to 1), search("lightning"))
        status = { 200 }
        downloads.clear()
        assertEquals(0, update())
        assertEquals(listOf(2L), downloads.toList())
    }

    @Test fun `codice rifiutato interrompe il download`() {
        status = { 401 }
        assertThrows(ApiException::class.java) { update() }
    }
}
