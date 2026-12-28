package app.seguicarte

import java.io.IOException

/** Controlla le carte seguite e restituisce gli avvisi da mostrare. */
class PriceChecker(
    private val store: Store,
    private val settings: Settings,
    private val fetch: (Watch) -> List<Offer>,
    private val clock: () -> Long = System::currentTimeMillis,
    private val pause: () -> Unit = { Thread.sleep(200) },
) {
    /** Una carta che non si riesce a leggere conserva i dati precedenti e non blocca le altre. */
    fun check(watches: List<Watch> = store.watches()): List<Alert> = synchronized(lock) {
        val alerts = mutableListOf<Alert>()
        var succeeded = 0
        var error: String? = null
        for ((index, watch) in watches.withIndex()) {
            if (index > 0) pause()
            try {
                val price = cheapest(fetch(watch), watch)
                store.record(watch.id, price, clock())?.let(alerts::add)
                succeeded++
            } catch (e: ApiException) {
                error = e.message
                if (e.unauthorized) break
            } catch (_: IOException) {
                error = "Connessione a CardTrader non riuscita"
            } catch (_: org.json.JSONException) {
                error = "Risposta di CardTrader non leggibile"
            }
        }
        settings.lastError = error
        if (succeeded > 0) settings.lastSuccess = clock()
        store.touch()
        alerts
    }

    private companion object {
        /** Il controllo orario e quello manuale possono partire insieme: uno alla volta. */
        val lock = Any()
    }
}
