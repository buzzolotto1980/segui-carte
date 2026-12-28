package app.seguicarte

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

fun eur(cents: Long) = Price(cents, "EUR")
fun watch(
    language: String? = "it", zeroOnly: Boolean = false, minCondition: String? = null, foil: Foil = Foil.ANY,
    threshold: Int = 5, base: Price? = null, price: Price? = base, name: String = "Carta",
) = Watch(
    blueprintId = 10, name = name, expansion = "Edizione", language = language, zeroOnly = zeroOnly,
    minCondition = minCondition, foil = foil, apiFoil = true, thresholdPercent = threshold, base = base, price = price,
)
fun offer(
    cents: Long, language: String = "it", condition: String? = "Near Mint", foil: Boolean = false,
    zero: Boolean = true, excluded: Boolean = false,
) = Offer(eur(cents), language, condition, foil, zero, excluded)

class PricingTest {
    @Test fun `sceglie la piu economica che rispetta tutti i filtri`() {
        val offers = listOf(
            offer(100, language = "en"), offer(200, zero = false), offer(300, condition = "Poor"),
            offer(400, foil = true), offer(450, excluded = true), offer(600), offer(500),
        )
        val watch = watch(zeroOnly = true, minCondition = "Slightly Played", foil = Foil.NONE)
        assertEquals(eur(500), cheapest(offers, watch))
        assertEquals(eur(400), cheapest(offers, watch.copy(foil = Foil.ONLY)))
        assertEquals(eur(100), cheapest(offers, watch(language = null)))
    }

    @Test fun `nessuna offerta adatta significa non disponibile`() =
        assertNull(cheapest(listOf(offer(100, zero = false)), watch(zeroOnly = true)))

    @Test fun `condizione sconosciuta esclusa solo se serve un minimo`() {
        assertNull(cheapest(listOf(offer(100, condition = null)), watch(minCondition = "Poor")))
        assertEquals(eur(100), cheapest(listOf(offer(100, condition = null)), watch()))
    }

    @Test fun `il primo prezzo diventa la base senza avviso`() =
        assertEquals(Evaluation(eur(500), eur(500), null), evaluate(watch(), eur(500)))

    @Test fun `avvisa esattamente alla soglia e sposta la base`() {
        val watch = watch(base = eur(1000))
        assertNull(evaluate(watch, eur(1049)).alert)
        assertNull(evaluate(watch, eur(951)).alert)
        assertEquals(eur(1050), evaluate(watch, eur(1050)).base)
        assertEquals(5.0, evaluate(watch, eur(1050)).alert!!.percent, 0.001)
        assertEquals(-5.0, evaluate(watch, eur(950)).alert!!.percent, 0.001)
    }

    @Test fun `piccoli rialzi ripetuti si sommano fino all'avviso`() {
        var watch = watch(base = eur(1000))
        val alerts = listOf(1020L, 1040L, 1060L).mapNotNull { cents ->
            evaluate(watch, eur(cents)).also { watch = watch.copy(price = it.price, base = it.base) }.alert
        }
        assertEquals(listOf(eur(1000) to eur(1060)), alerts.map { it.from to it.to })
    }

    @Test fun `assenza di offerte conserva la base e non avvisa`() {
        val watch = watch(base = eur(1000))
        assertEquals(Evaluation(null, eur(1000), null), evaluate(watch, null))
        assertEquals(eur(1000), evaluate(watch.copy(price = null), eur(800)).alert!!.from)
    }

    @Test fun `cambio di valuta riparte senza avviso`() {
        val usd = Price(900, "USD")
        assertEquals(Evaluation(usd, usd, null), evaluate(watch(base = eur(1000)), usd))
    }

    @Test fun `riferimento a sette giorni o primo prezzo`() {
        val day = CHANGE_WINDOW_MS / 7
        val history = listOf(HistoryPoint(0, null), HistoryPoint(day, eur(100)), HistoryPoint(3 * day, eur(200)), HistoryPoint(9 * day, eur(300)))
        assertEquals(eur(100), reference(history, 4 * day))
        assertEquals(eur(200), reference(history, 11 * day))
        assertNull(reference(emptyList(), day))
    }

    @Test fun `riassunto ordinato per variazione`() {
        val views = listOf(
            WatchView(watch(name = "ferma", price = eur(100)), eur(100)),
            WatchView(watch(name = "assente"), eur(100)),
            WatchView(watch(name = "su", price = eur(110)), eur(100)),
            WatchView(watch(name = "giu", price = eur(80)), eur(100)),
        )
        val summary = summarize(views)
        assertEquals(listOf(4, 1, 1), listOf(summary.total, summary.up, summary.down))
        assertEquals(listOf("giu", "su", "ferma", "assente"), summary.movers.map { it.watch.name })
    }

    @Test fun `prezzi di una versione`() {
        val offers = listOf(offer(50, excluded = true), offer(200), offer(120, zero = false, language = "en", condition = "Poor"))
        assertEquals(Quote(eur(120), eur(200)), quote(offers))
        assertEquals(Quote(null, null), quote(emptyList()))
    }

    @Test fun `formati`() {
        assertEquals("€ 1.234,50", eur(123450).format())
        assertEquals("▼ −18%", formatPercent(-18.0))
        assertEquals("▲ +0,4%", formatPercent(0.4))
        assertEquals("=", formatPercent(0.0))
    }
}
