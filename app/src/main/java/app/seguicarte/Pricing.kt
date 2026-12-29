package app.seguicarte

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class Price(val cents: Long, val currency: String) {
    fun format(): String {
        val amount = String.format(Locale.ITALY, "%,.2f", cents / 100.0)
        return if (currency == "EUR") "€ $amount" else "$amount $currency"
    }
}

/** Condizioni di CardTrader, dalla migliore alla peggiore. */
val CONDITIONS = listOf("Near Mint", "Slightly Played", "Moderately Played", "Played", "Poor")

enum class Foil(val label: String) { ANY("Indifferente"), ONLY("Solo foil"), NONE("Solo non foil") }

data class Offer(
    val price: Price,
    val language: String?,
    val condition: String?,
    val foil: Boolean,
    val zero: Boolean,
    /** In vacanza, gradata, a lotto, alterata o firmata: non rappresenta il prezzo della carta. */
    val excluded: Boolean = false,
)

data class Watch(
    val id: Long = 0,
    val blueprintId: Long,
    val name: String,
    val expansion: String,
    val language: String?,
    val zeroOnly: Boolean,
    val minCondition: String?,
    val foil: Foil,
    /** Se la finitura della carta è il normale foil, che l'API sa filtrare da sola. */
    val apiFoil: Boolean,
    val thresholdPercent: Int = 5,
    /** Prezzo attuale; null se non disponibile o mai controllato. */
    val price: Price? = null,
    /** Prezzo dell'ultimo avviso, o il primo visto: da qui si misura la soglia. */
    val base: Price? = null,
    val checkedAt: Long? = null,
    /** Indirizzo dell'anteprima; null se non ancora cercata, vuoto se la carta non ha foto. */
    val image: String? = null,
) {
    /** I filtri scelti, dal più importante, da mostrare come etichette. */
    fun filterTags(): List<String> = listOfNotNull(
        "CT Zero".takeIf { zeroOnly },
        language?.uppercase(),
        minCondition?.let { if (it == CONDITIONS.first()) it else "da $it" },
        "Foil".takeIf { foil == Foil.ONLY },
        "Non foil".takeIf { foil == Foil.NONE },
    )

    fun filtersLabel(): String = listOfNotNull(
        expansion,
        language?.uppercase(),
        "CT Zero".takeIf { zeroOnly },
        minCondition?.let { "min $it" },
        foil.label.takeIf { foil != Foil.ANY },
    ).joinToString(" · ")
}

/** Un prezzo valido da [at] in poi; null quando non c'erano offerte. */
data class HistoryPoint(val at: Long, val price: Price?)

data class Alert(val watch: Watch, val from: Price, val to: Price) {
    val percent: Double get() = percentChange(from, to)
}

data class Evaluation(val price: Price?, val base: Price?, val alert: Alert?)

fun percentChange(from: Price, to: Price): Double =
    if (from.cents == 0L) 0.0 else (to.cents - from.cents) * 100.0 / from.cents

/** "▲ +9%", "▼ −0,4%", oppure "=" se non è cambiato nulla. */
fun formatPercent(percent: Double): String {
    if (percent == 0.0) return "="
    val magnitude = abs(percent)
    val digits = if (magnitude < 1) {
        // Mai "0,0%": un cambiamento c'è stato.
        String.format(Locale.ITALY, "%.1f", magnitude.coerceAtLeast(0.1))
    } else {
        magnitude.roundToInt().toString()
    }
    return if (percent > 0) "▲ +$digits%" else "▼ −$digits%"
}

fun cheapest(offers: List<Offer>, watch: Watch): Price? = offers
    .filter { offer ->
        !offer.excluded &&
            (watch.language == null || offer.language == watch.language) &&
            (!watch.zeroOnly || offer.zero) &&
            meetsCondition(offer.condition, watch.minCondition) &&
            (watch.foil == Foil.ANY || offer.foil == (watch.foil == Foil.ONLY))
    }
    .minByOrNull { it.price.cents }
    ?.price

/** Prezzi più bassi di una versione, in qualsiasi lingua e condizione; null se non ci sono offerte. */
data class Quote(val lowest: Price?, val zero: Price?)

fun quote(offers: List<Offer>): Quote {
    val usable = offers.filter { !it.excluded }
    return Quote(usable.minByOrNull { it.price.cents }?.price, usable.filter { it.zero }.minByOrNull { it.price.cents }?.price)
}

private fun meetsCondition(condition: String?, minimum: String?): Boolean {
    if (minimum == null) return true
    val rank = CONDITIONS.indexOf(condition)
    return rank >= 0 && rank <= CONDITIONS.indexOf(minimum)
}

fun evaluate(watch: Watch, now: Price?): Evaluation {
    val base = watch.base
    if (now == null) return Evaluation(null, base, null)
    if (base == null || base.currency != now.currency) return Evaluation(now, now, null)
    // Confronto fra interi: un cambiamento esattamente pari alla soglia deve contare.
    val reached = now.cents != base.cents &&
        abs(now.cents - base.cents) * 100 >= base.cents * watch.thresholdPercent
    return if (reached) Evaluation(now, now, Alert(watch, base, now)) else Evaluation(now, base, null)
}

const val CHANGE_WINDOW_MS = 7L * 24 * 60 * 60 * 1000

/** Prezzo di riferimento per la variazione mostrata: 7 giorni fa, o il primo conosciuto. */
fun reference(history: List<HistoryPoint>, now: Long): Price? {
    val priced = history.filter { it.price != null }.sortedBy { it.at }
    return (priced.lastOrNull { it.at <= now - CHANGE_WINDOW_MS } ?: priced.firstOrNull())?.price
}

data class WatchView(val watch: Watch, val reference: Price?) {
    val percent: Double?
        get() {
            val price = watch.price ?: return null
            val from = reference?.takeIf { it.currency == price.currency } ?: return null
            return percentChange(from, price)
        }
}

data class Summary(val total: Int, val up: Int, val down: Int, val movers: List<WatchView>)

fun summarize(views: List<WatchView>) = Summary(
    total = views.size,
    up = views.count { (it.percent ?: 0.0) > 0 },
    down = views.count { (it.percent ?: 0.0) < 0 },
    movers = views.sortedByDescending { view -> view.percent?.let(::abs) ?: -1.0 },
)
