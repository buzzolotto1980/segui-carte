package app.seguicarte

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class PriceCheckerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store = Store.inMemory(context)
    private val settings = Settings(context)
    private var now = 1000L
    private var fetch: (Watch) -> List<Offer> = { emptyList() }
    private val checker = PriceChecker(store, settings, { fetch(it) }, { now }, {})

    private fun checkAt(time: Long, cents: Long?): List<Alert> {
        now = time
        fetch = { listOfNotNull(cents?.let { c -> offer(c) }) }
        return checker.check()
    }

    @Test fun `ciclo completo con avviso e storico dei soli cambiamenti`() {
        val id = store.add(watch(zeroOnly = true, minCondition = "Near Mint"))
        assertTrue(checkAt(1, 1000).isEmpty())
        assertTrue(checkAt(2, 1000).isEmpty())
        assertTrue(checkAt(3, null).isEmpty())
        assertNull(store.watch(id)!!.price)
        assertEquals(listOf(eur(1000) to eur(800)), checkAt(4, 800).map { it.from to it.to })
        assertTrue(checkAt(5, 800).isEmpty())
        assertEquals(
            listOf(HistoryPoint(1, eur(1000)), HistoryPoint(3, null), HistoryPoint(4, eur(800))),
            store.history(id),
        )
        assertEquals(-20.0, store.views(5).single().percent!!, 0.001)
    }

    @Test fun `un errore conserva i dati e non blocca le altre carte`() {
        val a = store.add(watch(name = "A"))
        val b = store.add(watch(name = "B"))
        checkAt(1, 1000)
        now = 2
        fetch = { if (it.id == a) throw IOException() else listOf(offer(500)) }
        assertEquals(listOf("B"), checker.check().map { it.watch.name })
        assertEquals(eur(1000), store.watch(a)!!.price)
        assertEquals(eur(500), store.watch(b)!!.price)
        assertEquals("Connessione a CardTrader non riuscita", settings.lastError)
        assertEquals(2L, settings.lastSuccess)
    }

    @Test fun `codice rifiutato ferma il controllo e lo segnala`() {
        repeat(3) { store.add(watch()) }
        var calls = 0
        fetch = { calls++; throw ApiException("rifiutato", unauthorized = true) }
        checker.check()
        assertEquals(1, calls)
        assertEquals("rifiutato", settings.lastError)
        assertNull(settings.lastSuccess)
    }

    @Test fun `carta rimossa durante il controllo`() {
        val id = store.add(watch())
        checkAt(1, 1000)
        fetch = { store.remove(id); listOf(offer(1)) }
        assertTrue(checker.check().isEmpty())
        assertTrue(store.watches().isEmpty())
        assertTrue(store.history(id).isEmpty())
    }
}
