package app.seguicarte

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Game(val id: Long, val name: String)
data class Expansion(val id: Long, val gameId: Long, val code: String, val name: String)
data class Blueprint(
    val id: Long,
    val name: String,
    val version: String?,
    val number: String?,
    val languages: List<String>,
    /** false per i prodotti sigillati e gli accessori. */
    val hasCondition: Boolean,
    val hasFoil: Boolean,
    /** true se la finitura è un campo `*_foil`, l'unico per cui l'API offre un filtro. */
    val apiFoil: Boolean,
    val image: String? = null,
)

class ApiException(message: String, val unauthorized: Boolean = false) : IOException(message)

/** Tutte le chiamate sono bloccanti: vanno fatte fuori dal thread principale. */
class CardTraderApi(
    private val token: String,
    private val baseUrl: String = "https://api.cardtrader.com/api/v2",
    private val sleep: (Long) -> Unit = Thread::sleep,
) {
    /** Fallisce con [ApiException] se il codice non è valido. */
    fun verify() { get("/info") }

    fun games(): List<Game> = get("/games").asList("array").objects().map {
        Game(it.getLong("id"), it.text("display_name") ?: it.getString("name"))
    }.sortedBy { it.name.lowercase() }

    fun expansions(): List<Expansion> = get("/expansions").asList("array").objects().map {
        Expansion(it.getLong("id"), it.getLong("game_id"), it.text("code").orEmpty(), it.getString("name"))
    }.sortedBy { it.name.lowercase() }

    fun blueprints(expansionId: Long): List<Blueprint> =
        get("/blueprints/export", "expansion_id" to "$expansionId").asList("array").objects().map(::blueprint)
            .sortedBy { it.name.lowercase() }

    /** Anteprima di una carta, o vuoto se non ha foto. */
    fun image(blueprintId: Long): String = (get("/blueprints/$blueprintId") as? JSONObject)
        ?.optJSONObject("image")?.optJSONObject("preview")?.text("url")
        ?.takeIf { it.startsWith("/uploads/") }?.let { "https://cardtrader.com$it" }.orEmpty()

    fun offers(watch: Watch): List<Offer> = offers(
        watch.blueprintId,
        buildList {
            watch.language?.let { add("language" to it) }
            if (watch.apiFoil && watch.foil == Foil.ONLY) add("foil" to "true")
        },
    )

    fun offers(blueprintId: Long, filters: List<Pair<String, String>> = emptyList()): List<Offer> {
        val params = listOf("blueprint_id" to "$blueprintId") + filters
        // Risposta: { "<id carta>": [offerte] }. Senza offerte può essere un oggetto o una lista vuoti.
        val root = get("/marketplace/products", *params.toTypedArray()) as? JSONObject ?: return emptyList()
        return root.optJSONArray("$blueprintId")?.objects().orEmpty().map(::offer)
    }

    private fun blueprint(json: JSONObject): Blueprint {
        val properties = json.optJSONArray("editable_properties")?.objects().orEmpty()
        val names = properties.map { it.optString("name") }
        val languages = properties.firstOrNull { it.optString("name").endsWith("_language") }
            ?.optJSONArray("possible_values")
            ?.let { values -> (0 until values.length()).mapNotNull { values.opt(it) as? String } }
            .orEmpty()
        return Blueprint(
            id = json.getLong("id"),
            name = json.getString("name"),
            version = json.text("version"),
            number = json.optJSONObject("fixed_properties")?.text("collector_number"),
            languages = languages,
            hasCondition = "condition" in names,
            hasFoil = names.any(::isFoilProperty),
            apiFoil = names.any { it.endsWith("_foil") },
            // Le carte senza foto hanno un'immagine segnaposto del sito.
            image = json.text("image_url")?.takeIf { "/uploads/" in it },
        )
    }

    private fun offer(json: JSONObject): Offer {
        val properties = json.optJSONObject("properties_hash") ?: JSONObject()
        val keys = properties.keys().asSequence().toList()
        val price = json.getJSONObject("price")
        val condition = properties.text("condition")
        // I prodotti sigillati, senza condizione, hanno un'abilitazione a CT Zero separata.
        val zeroField = if (condition == null) "can_sell_sealed_with_ct_zero" else "can_sell_via_hub"
        return Offer(
            price = Price(price.getLong("cents"), price.getString("currency")),
            language = keys.firstOrNull { it.endsWith("_language") }?.let { properties.text(it) },
            condition = condition,
            foil = keys.filter(::isFoilProperty).any { key ->
                when (val value = properties.opt(key)) {
                    is Boolean -> value
                    is String -> value.isNotEmpty() && value != "Regular" && value != "false"
                    else -> false
                }
            },
            zero = json.optJSONObject("user")?.optBoolean(zeroField) == true,
            excluded = json.optBoolean("on_vacation") || json.optBoolean("graded") ||
                json.optBoolean("bundle") || properties.optBoolean("altered") || properties.optBoolean("signed"),
        )
    }

    // Magic e altri: "*_foil"; Pokémon: "*_reverse"; Flesh and Blood: "fab_foil_new".
    private fun isFoilProperty(name: String) =
        name.endsWith("_foil") || name.endsWith("_reverse") || name.endsWith("_foil_new")

    private fun get(path: String, vararg params: Pair<String, String>): Any {
        val query = params.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
        val url = URL(baseUrl + path + if (query.isEmpty()) "" else "?$query")
        repeat(2) { attempt ->
            val connection = url.openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 15_000
                connection.readTimeout = 60_000
                connection.setRequestProperty("Authorization", "Bearer $token")
                connection.setRequestProperty("Accept", "application/json")
                when (val status = connection.responseCode) {
                    200 -> return parse(connection.inputStream.use { it.readBytes().decodeToString() })
                    401, 403 -> throw ApiException("CardTrader ha rifiutato il codice di accesso", unauthorized = true)
                    429 -> if (attempt == 0) {
                        val seconds = connection.getHeaderField("Retry-After")?.toLongOrNull() ?: 5
                        sleep(seconds.coerceIn(1, 30) * 1000)
                    } else {
                        throw ApiException("CardTrader ha ricevuto troppe richieste: riprova tra poco")
                    }
                    else -> throw ApiException("CardTrader non risponde correttamente (errore $status)")
                }
            } finally {
                connection.disconnect()
            }
        }
        error("irraggiungibile")
    }

    private fun parse(body: String): Any = try {
        JSONTokener(body).nextValue().takeIf { it is JSONObject || it is JSONArray }
    } catch (_: JSONException) {
        null
    } ?: throw ApiException("Risposta di CardTrader non leggibile")

    private fun Any.asList(wrapper: String): JSONArray =
        this as? JSONArray
            ?: (this as? JSONObject)?.optJSONArray(wrapper)
            ?: throw ApiException("Risposta di CardTrader non leggibile")
}

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull(::optJSONObject)

private fun JSONObject.text(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
