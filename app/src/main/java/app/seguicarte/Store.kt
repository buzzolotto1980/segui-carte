package app.seguicarte

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Codice di accesso ed esito dell'ultimo controllo. File escluso dai backup. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("private", Context.MODE_PRIVATE)

    var token: String?
        get() = prefs.getString("token", null)
        set(value) = prefs.edit { putString("token", value) }

    /** Ultimo gioco scelto, da riproporre alla prossima ricerca. */
    var lastGame: Game?
        get() = prefs.getString("gameName", null)?.let { Game(prefs.getLong("gameId", 0), it) }
        set(value) = prefs.edit { putLong("gameId", value?.id ?: 0).putString("gameName", value?.name) }

    var lastSuccess: Long?
        get() = prefs.getLong("lastSuccess", 0).takeIf { it > 0 }
        set(value) = prefs.edit { putLong("lastSuccess", value ?: 0) }

    var lastError: String?
        get() = prefs.getString("lastError", null)
        set(value) = prefs.edit { putString("lastError", value) }
}

class Store private constructor(context: Context, name: String?) :
    SQLiteOpenHelper(context, name, null, 2) {

    private val _version = MutableStateFlow(0)

    /** Cambia a ogni scrittura: l'interfaccia lo osserva per rileggere i dati. */
    val version: StateFlow<Int> = _version
    fun touch() { _version.value++ }

    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE watch (
                id INTEGER PRIMARY KEY AUTOINCREMENT, blueprint_id INTEGER NOT NULL, name TEXT NOT NULL,
                expansion TEXT NOT NULL, language TEXT, zero_only INTEGER NOT NULL, min_condition TEXT,
                foil TEXT NOT NULL, api_foil INTEGER NOT NULL, threshold INTEGER NOT NULL,
                price_cents INTEGER, price_currency TEXT, base_cents INTEGER, base_currency TEXT,
                checked_at INTEGER, image TEXT)""",
        )
        db.execSQL(
            """CREATE TABLE history (
                watch_id INTEGER NOT NULL REFERENCES watch(id) ON DELETE CASCADE,
                at INTEGER NOT NULL, cents INTEGER, currency TEXT)""",
        )
        db.execSQL("CREATE INDEX history_watch ON history(watch_id, at)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE watch ADD COLUMN image TEXT")
    }

    fun add(watch: Watch): Long = writableDatabase.insertOrThrow(
        "watch", null,
        ContentValues().apply {
            put("blueprint_id", watch.blueprintId)
            put("name", watch.name)
            put("expansion", watch.expansion)
            put("language", watch.language)
            put("zero_only", if (watch.zeroOnly) 1 else 0)
            put("min_condition", watch.minCondition)
            put("foil", watch.foil.name)
            put("api_foil", if (watch.apiFoil) 1 else 0)
            put("threshold", watch.thresholdPercent)
            put("image", watch.image)
        },
    ).also { touch() }

    fun remove(id: Long) {
        writableDatabase.delete("watch", "id = ?", arrayOf("$id"))
        touch()
    }

    fun setImage(id: Long, image: String) {
        writableDatabase.update("watch", ContentValues().apply { put("image", image) }, "id = ?", arrayOf("$id"))
        touch()
    }

    fun setThreshold(id: Long, percent: Int) {
        writableDatabase.update(
            "watch", ContentValues().apply { put("threshold", percent) }, "id = ?", arrayOf("$id"),
        )
        touch()
    }

    fun watches(): List<Watch> =
        readableDatabase.rawQuery("SELECT * FROM watch ORDER BY name COLLATE NOCASE, id", null).use { it.map(::readWatch) }

    fun watch(id: Long): Watch? =
        readableDatabase.rawQuery("SELECT * FROM watch WHERE id = ?", arrayOf("$id")).use { it.map(::readWatch) }.firstOrNull()

    fun history(id: Long): List<HistoryPoint> = readableDatabase
        .rawQuery("SELECT at, cents, currency FROM history WHERE watch_id = ? ORDER BY at, rowid", arrayOf("$id"))
        .use { it.map { c -> HistoryPoint(c.getLong(0), c.price("cents", "currency")) } }

    fun views(now: Long): List<WatchView> = watches().map { WatchView(it, reference(history(it.id), now)) }

    /**
     * Salva l'esito di un controllo e restituisce l'eventuale avviso. Rilegge la carta nella stessa
     * transazione: nel frattempo può essere stata rimossa o può esserne cambiata la soglia.
     */
    fun record(id: Long, price: Price?, now: Long): Alert? {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val watch = watch(id) ?: return null
            val result = evaluate(watch, price)
            db.update(
                "watch",
                ContentValues().apply {
                    put("price_cents", result.price?.cents)
                    put("price_currency", result.price?.currency)
                    put("base_cents", result.base?.cents)
                    put("base_currency", result.base?.currency)
                    put("checked_at", now)
                },
                "id = ?", arrayOf("$id"),
            )
            // Nello storico finiscono solo i cambiamenti.
            if (watch.checkedAt == null || watch.price != price) {
                db.insertOrThrow(
                    "history", null,
                    ContentValues().apply {
                        put("watch_id", id)
                        put("at", now)
                        put("cents", price?.cents)
                        put("currency", price?.currency)
                    },
                )
            }
            db.setTransactionSuccessful()
            return result.alert
        } finally {
            db.endTransaction()
            touch()
        }
    }

    private fun readWatch(c: Cursor) = Watch(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        blueprintId = c.getLong(c.getColumnIndexOrThrow("blueprint_id")),
        name = c.getString(c.getColumnIndexOrThrow("name")),
        expansion = c.getString(c.getColumnIndexOrThrow("expansion")),
        language = c.getString(c.getColumnIndexOrThrow("language")),
        zeroOnly = c.getInt(c.getColumnIndexOrThrow("zero_only")) == 1,
        minCondition = c.getString(c.getColumnIndexOrThrow("min_condition")),
        foil = Foil.valueOf(c.getString(c.getColumnIndexOrThrow("foil"))),
        apiFoil = c.getInt(c.getColumnIndexOrThrow("api_foil")) == 1,
        thresholdPercent = c.getInt(c.getColumnIndexOrThrow("threshold")),
        price = c.price("price_cents", "price_currency"),
        base = c.price("base_cents", "base_currency"),
        checkedAt = c.getColumnIndexOrThrow("checked_at").let { if (c.isNull(it)) null else c.getLong(it) },
        image = c.getString(c.getColumnIndexOrThrow("image")),
    )

    private fun Cursor.price(cents: String, currency: String): Price? {
        val index = getColumnIndexOrThrow(cents)
        return if (isNull(index)) null else Price(getLong(index), getString(getColumnIndexOrThrow(currency)))
    }

    private fun <T> Cursor.map(read: (Cursor) -> T): List<T> = buildList { while (moveToNext()) add(read(this@map)) }

    companion object {
        @Volatile private var instance: Store? = null

        fun get(context: Context): Store = instance ?: synchronized(this) {
            instance ?: Store(context.applicationContext, "watches.db").also { instance = it }
        }

        fun open(context: Context, name: String) = Store(context, name)

        fun inMemory(context: Context) = Store(context, null)
    }
}
