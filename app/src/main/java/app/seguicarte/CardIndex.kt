package app.seguicarte

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Normalizer
import java.util.concurrent.atomic.AtomicInteger

data class CardName(val name: String, val editions: Int, val image: String?)
data class Edition(
    val blueprintId: Long, val name: String, val version: String?, val number: String?,
    val expansion: Expansion, val image: String?,
)

/** Minuscole, senza accenti né punteggiatura: "lim dul" trova "Lim-Dûl's Vault". */
fun String.searchable(): String = Normalizer.normalize(lowercase(), Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

/**
 * Copia locale del catalogo, per cercare una carta in tutte le edizioni: l'API di CardTrader trova
 * solo nomi completi ed esatti, con al massimo 50 risultati. È ricostruibile, quindi fuori dai backup.
 */
class CardIndex private constructor(context: Context, path: String?) : SQLiteOpenHelper(context, path, null, 1) {

    init { if (path != null) setWriteAheadLoggingEnabled(true) }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE expansion (id INTEGER PRIMARY KEY, game_id INTEGER NOT NULL, code TEXT NOT NULL, name TEXT NOT NULL, at INTEGER NOT NULL)")
        db.execSQL(
            """CREATE TABLE card (id INTEGER PRIMARY KEY, expansion_id INTEGER NOT NULL, game_id INTEGER NOT NULL,
                name TEXT NOT NULL, search TEXT NOT NULL, version TEXT, number TEXT, image TEXT)""",
        )
        db.execSQL("CREATE INDEX card_name ON card(game_id, name)")
        db.execSQL("CREATE INDEX card_expansion ON card(expansion_id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    /**
     * Scarica subito le edizioni nuove, ricontrolla ogni giorno le più recenti (si riempiono man mano che
     * le carte vengono annunciate) e ogni mese le altre: anche quelle vecchie, come le promo, crescono. Se interrotto riprende da dove era. Restituisce quante edizioni non sono riuscite.
     */
    suspend fun update(gameId: Long, api: CardTraderApi, now: Long, onProgress: (done: Int, total: Int) -> Unit): Int =
        withContext(Dispatchers.IO) {
            val expansions = api.expansions().filter { it.gameId == gameId }
            val known = readableDatabase.rawQuery("SELECT id, at FROM expansion WHERE game_id = ?", arrayOf("$gameId"))
                .use { it.map { c -> c.getLong(0) to c.getLong(1) } }.toMap()
            val newest = expansions.sortedByDescending { it.id }.take(RECENT).map { it.id }.toSet()
            val todo = expansions.filter { e ->
                val at = known[e.id]
                at == null || now - at >= (if (e.id in newest) DAY_MS else 30 * DAY_MS)
            }.sortedByDescending { it.id }
            if (todo.isEmpty()) return@withContext 0
            onProgress(0, todo.size)
            val done = AtomicInteger()
            val failed = AtomicInteger()
            val slots = Semaphore(PARALLEL)
            coroutineScope {
                todo.map { expansion ->
                    async {
                        slots.withPermit {
                            try {
                                save(expansion, api.blueprints(expansion.id), now)
                            } catch (e: ApiException) {
                                // Un'edizione difettosa non ferma le altre; un codice rifiutato sì.
                                if (e.unauthorized) throw e
                                failed.incrementAndGet()
                            }
                            onProgress(done.incrementAndGet(), todo.size)
                        }
                    }
                }.awaitAll()
            }
            failed.get()
        }

    private fun save(expansion: Expansion, cards: List<Blueprint>, now: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("card", "expansion_id = ?", arrayOf("${expansion.id}"))
            for (card in cards) db.insertWithOnConflict(
                "card", null,
                ContentValues().apply {
                    put("id", card.id)
                    put("expansion_id", expansion.id)
                    put("game_id", expansion.gameId)
                    put("name", card.name)
                    put("search", card.name.searchable())
                    put("version", card.version)
                    put("number", card.number)
                    put("image", card.image)
                },
                SQLiteDatabase.CONFLICT_REPLACE,
            )
            db.insertWithOnConflict(
                "expansion", null,
                ContentValues().apply {
                    put("id", expansion.id)
                    put("game_id", expansion.gameId)
                    put("code", expansion.code)
                    put("name", expansion.name)
                    put("at", now)
                },
                SQLiteDatabase.CONFLICT_REPLACE,
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Nomi che contengono tutte le parole, prima quelli che iniziano come la ricerca. */
    suspend fun search(gameId: Long, query: String): List<CardName> = withContext(Dispatchers.IO) {
        val text = query.searchable()
        if (text.length < 2) return@withContext emptyList()
        // Dopo searchable() restano solo lettere, cifre e spazi: nessun carattere speciale per LIKE.
        val words = text.split(" ")
        readableDatabase.rawQuery(
            "SELECT name, COUNT(*), MAX(image) FROM card WHERE game_id = ?" + " AND search LIKE ?".repeat(words.size) +
                " GROUP BY name ORDER BY search = ? DESC, search LIKE ? DESC, LENGTH(name), name LIMIT 60",
            (listOf("$gameId") + words.map { "%$it%" } + text + "$text%").toTypedArray(),
        ).use { it.map { c -> CardName(c.getString(0), c.getInt(1), c.getString(2)) } }
    }

    suspend fun editions(gameId: Long, name: String): List<Edition> = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery(
            """SELECT c.id, c.name, c.version, c.number, c.image, e.id, e.code, e.name FROM card c
                JOIN expansion e ON e.id = c.expansion_id WHERE c.game_id = ? AND c.name = ?
                ORDER BY e.name COLLATE NOCASE, c.id""",
            arrayOf("$gameId", name),
        ).use {
            it.map { c ->
                Edition(
                    c.getLong(0), c.getString(1), c.getString(2), c.getString(3),
                    Expansion(c.getLong(5), gameId, c.getString(6), c.getString(7)), c.getString(4),
                )
            }
        }
    }

    private fun <T> Cursor.map(read: (Cursor) -> T): List<T> = buildList { while (moveToNext()) add(read(this@map)) }

    companion object {
        private const val PARALLEL = 4
        private const val RECENT = 30
        private const val DAY_MS = 24L * 60 * 60 * 1000
        @Volatile private var instance: CardIndex? = null

        fun get(context: Context): CardIndex = instance ?: synchronized(this) {
            instance ?: CardIndex(context.applicationContext, File(context.noBackupFilesDir, "catalog.db").path)
                .also { instance = it }
        }

        fun inMemory(context: Context) = CardIndex(context, null)
    }
}
