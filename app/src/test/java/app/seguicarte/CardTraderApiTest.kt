package app.seguicarte

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CardTraderApiTest {
    private val server = MockWebServer()
    private val sleeps = mutableListOf<Long>()
    private lateinit var api: CardTraderApi

    @Before fun start() {
        server.start()
        api = CardTraderApi("abc", server.url("").toString().trimEnd('/'), sleeps::add)
    }

    @After fun stop() = server.shutdown()

    private fun respond(status: Int, body: String) = server.enqueue(
        MockResponse().setResponseCode(status).setBody(body).apply { if (status == 429) setHeader("Retry-After", "2") },
    )

    @Test fun `legge le offerte e chiede lingua e foil all'API`() {
        respond(200, """{"10":[
            {"price":{"cents":410,"currency":"EUR"},"properties_hash":{"condition":"Near Mint","mtg_language":"it","mtg_foil":true},
             "user":{"can_sell_via_hub":true},"on_vacation":false,"graded":null,"bundle":false},
            {"price":{"cents":90,"currency":"EUR"},"properties_hash":{"condition":"Poor","pokemon_language":"en","pokemon_reverse":false,"signed":true},
             "user":{"can_sell_via_hub":false}}]}""")
        val offers = api.offers(watch(foil = Foil.ONLY))
        val request = server.takeRequest()
        assertEquals("/marketplace/products?blueprint_id=10&language=it&foil=true", request.path)
        assertEquals("Bearer abc", request.getHeader("Authorization"))
        assertEquals(Offer(eur(410), "it", "Near Mint", foil = true, zero = true), offers[0])
        assertEquals(Offer(eur(90), "en", "Poor", foil = false, zero = false, excluded = true), offers[1])
    }

    @Test fun `i prodotti sigillati usano la loro abilitazione a CT Zero`() {
        respond(200, """{"10":[{"price":{"cents":9000,"currency":"EUR"},"properties_hash":{"pokemon_language":"it"},
            "user":{"can_sell_via_hub":false,"can_sell_sealed_with_ct_zero":true}}]}""")
        assertTrue(api.offers(watch()).single().zero)
    }

    @Test fun `immagine di una carta gia seguita`() {
        respond(200, """{"id":10,"image":{"url":"/uploads/a.jpg","preview":{"url":"/uploads/preview_a.jpg"}}}""")
        respond(200, """{"id":10,"image":{"url":"/assets/x.png","preview":{"url":"/assets/fallbacks/x.png"}}}""")
        assertEquals("https://cardtrader.com/uploads/preview_a.jpg", api.image(10))
        assertEquals("", api.image(10))
        assertEquals("/blueprints/10", server.takeRequest().path)
    }

    @Test fun `nomi delle lingue`() =
        assertEquals(listOf("Giapponese", "Coreano", "Italiano"), listOf("jp", "kr", "it").map(::languageName))

    @Test fun `nessuna offerta`() {
        respond(200, "{}")
        respond(200, """{"10":[]}""")
        assertTrue(api.offers(watch()).isEmpty())
        assertTrue(api.offers(watch()).isEmpty())
    }

    @Test fun `legge le carte di un'edizione`() {
        respond(200, """[{"id":1,"name":"Drago","version":null,"fixed_properties":{"collector_number":"12a"},
            "editable_properties":[{"name":"condition","possible_values":["Near Mint"]},
            {"name":"mtg_language","possible_values":["en","it"]},{"name":"mtg_foil","possible_values":[true,false]}]},
            {"id":2,"name":"Box","version":"","editable_properties":[]}]""")
        val (box, dragon) = api.blueprints(7)
        assertEquals(Blueprint(1, "Drago", null, "12a", listOf("en", "it"), hasCondition = true, hasFoil = true, apiFoil = true), dragon)
        assertFalse(box.hasFoil)
        assertFalse(box.hasCondition)
        assertTrue(box.languages.isEmpty())
    }

    @Test fun `giochi con o senza contenitore`() {
        respond(200, """{"array":[{"id":1,"name":"Magic","display_name":"Magic: the Gathering"}]}""")
        respond(200, """[{"id":5,"name":"Pokemon"}]""")
        assertEquals(listOf(Game(1, "Magic: the Gathering")), api.games())
        assertEquals(listOf(Game(5, "Pokemon")), api.games())
    }

    @Test fun `codice rifiutato`() {
        respond(401, "{}")
        assertTrue(assertThrows(ApiException::class.java) { api.verify() }.unauthorized)
    }

    @Test fun `troppe richieste - aspetta e riprova una volta`() {
        respond(429, "")
        respond(200, "{}")
        api.verify()
        assertEquals(listOf(2000L), sleeps)
        respond(429, "")
        respond(429, "")
        assertThrows(ApiException::class.java) { api.verify() }
    }

    @Test fun `risposta illeggibile`() {
        respond(200, "<html>manutenzione</html>")
        assertThrows(ApiException::class.java) { api.verify() }
    }
}
