package kg.euromashina.mobile.common.storage

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.CatalogKind
import kg.euromashina.mobile.catalogs.EXCHANGE_CATALOGS
import kg.euromashina.mobile.catalogs.mobileusersettings.MobileCatalogSettings
import kg.euromashina.mobile.documents.workorder.WorkOrder
import kg.euromashina.mobile.documents.workorder.WorkOrderJson
import kg.euromashina.mobile.documents.workorder.WorkOrderStatus
import kg.euromashina.mobile.informationregisters.prices.PRICES_ENTITY

data class CachedRecord(val rawJson: String, val updatedAt: Long)

data class CachedLabel(val label: String, val updatedAt: Long)

private const val MAX_SAVED_CARDS = 500
private const val MAX_SAVED_LABELS = 2000

private val CATALOG_COLUMNS = arrayOf("id", "name", "code", "parent_id", "is_folder", "attributes")

/** Work orders and copies of the 1C catalogs of one user on the phone. */
class LocalStore(context: Context, databaseName: String) : SQLiteOpenHelper(context, databaseName, null, 3) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE invoices (id TEXT PRIMARY KEY, payload TEXT NOT NULL)")
        db.execSQL(
            "CREATE TABLE catalog (kind TEXT NOT NULL, id TEXT NOT NULL, name TEXT NOT NULL, code TEXT NOT NULL, " +
                "parent_id TEXT NOT NULL DEFAULT '', is_folder INTEGER NOT NULL DEFAULT 0, " +
                "attributes TEXT NOT NULL DEFAULT '{}', PRIMARY KEY(kind,id))",
        )
        createCacheTables(db)
        createPriceTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE catalog ADD COLUMN parent_id TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE catalog ADD COLUMN is_folder INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE catalog ADD COLUMN attributes TEXT NOT NULL DEFAULT '{}'")
            createCacheTables(db)
        }
        if (oldVersion < 3) createPriceTable(db)
    }

    /** Prices are entered by hand now. The table stays, so that the database matches the one of older versions. */
    private fun createPriceTable(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS price_records (organization TEXT, price_type TEXT, item TEXT, period TEXT, " +
                "payload TEXT NOT NULL, PRIMARY KEY(organization,price_type,item,period))",
        )
    }

    private fun createCacheTables(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS catalog_details (collection TEXT NOT NULL, id TEXT NOT NULL, " +
                "payload TEXT NOT NULL, updated_at INTEGER NOT NULL, PRIMARY KEY(collection,id))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS reference_labels (collection TEXT NOT NULL, id TEXT NOT NULL, " +
                "label TEXT NOT NULL, updated_at INTEGER NOT NULL, PRIMARY KEY(collection,id))",
        )
        db.execSQL("CREATE TABLE IF NOT EXISTS cache_metadata (key TEXT PRIMARY KEY, value INTEGER NOT NULL)")
    }

    // Work orders. The table is called "invoices" since the first version.

    fun workOrders(): List<WorkOrder> =
        select("SELECT payload FROM invoices ORDER BY rowid DESC") { WorkOrderJson.decode(it.getString(0)) }

    fun save(order: WorkOrder) {
        val values = ContentValues().apply {
            put("id", order.id)
            put("payload", WorkOrderJson.encode(order))
        }
        val row = writableDatabase.insertWithOnConflict("invoices", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        check(row >= 0) { "Не удалось сохранить счёт на устройстве" }
    }

    /** An invoice may have reached 1C before the app was closed, so its order must be checked, not sent again. */
    fun recoverSending() {
        workOrders().filter { it.status == WorkOrderStatus.SENDING }.forEach { order ->
            save(order.copy(
                status = WorkOrderStatus.UNCERTAIN,
                message = "Приложение закрылось во время отправки. Нужна сверка с 1С",
            ))
        }
    }

    // Catalogs.

    fun catalog(kind: String): List<CatalogItem> = readableDatabase.query(
        "catalog", CATALOG_COLUMNS, "kind=?", arrayOf(kind), null, null, "is_folder DESC, name COLLATE NOCASE",
    ).use { cursor ->
        cursor.map {
            CatalogItem(
                id = it.getString(0),
                name = it.getString(1),
                code = it.getString(2),
                parentId = it.getString(3),
                isFolder = it.getInt(4) != 0,
                attributesJson = it.getString(5),
            )
        }
    }

    fun references(): Map<String, List<CatalogItem>> = EXCHANGE_CATALOGS.associateWith { catalog(referenceKind(it)) }

    fun contracts(customerId: String): List<CatalogItem> = catalog(contractKind(customerId))

    fun catalogName(collection: String, id: String): String? {
        val kind = when (collection) {
            CatalogKind.PRODUCTS.entity -> "products"
            CatalogKind.CUSTOMERS.entity -> "customers"
            else -> return null
        }
        return select("SELECT name FROM catalog WHERE kind=? AND id=?", kind, id) { it.getString(0) }.firstOrNull()
    }

    fun lastCatalogSync(): Long =
        select("SELECT value FROM cache_metadata WHERE key='catalog_sync'") { it.getLong(0) }.firstOrNull() ?: 0L

    /** Apply newly received permissions before showing or refreshing cached rows. */
    fun restrictCatalogs(settings: MobileCatalogSettings) = change { db ->
        for ((kind, groups) in listOf("products" to settings.productGroups, "customers" to settings.customerGroups)) {
            catalog(kind).filter { it.isFolder || it.group !in groups }.forEach {
                db.delete("catalog", "kind=? AND id=?", arrayOf(kind, it.id))
            }
        }
    }

    fun replaceCatalogs(
        products: List<CatalogItem>,
        customers: List<CatalogItem>,
        references: Map<String, List<CatalogItem>> = emptyMap(),
    ) = change { db ->
        replaceItems(db, "products", products)
        replaceItems(db, "customers", customers)
        references.forEach { (entity, items) -> replaceItems(db, referenceKind(entity), items) }
        deleteOldPrices(db)
        db.execSQL(
            "INSERT OR REPLACE INTO cache_metadata(key,value) VALUES('catalog_sync',?)",
            arrayOf(System.currentTimeMillis()),
        )
    }

    fun replaceContracts(customerId: String, contracts: List<CatalogItem>) {
        require(contracts.all { !it.isFolder && it.attribute("Owner_Key").equals(customerId, ignoreCase = true) })
        change { db -> replaceItems(db, contractKind(customerId), contracts) }
    }

    private fun referenceKind(entity: String) = "reference:$entity"

    private fun contractKind(customerId: String) = "contracts:$customerId"

    private fun replaceItems(db: SQLiteDatabase, kind: String, items: List<CatalogItem>) {
        db.delete("catalog", "kind=?", arrayOf(kind))
        items.forEach { item ->
            val values = ContentValues().apply {
                put("kind", kind)
                put("id", item.id)
                put("name", item.name)
                put("code", item.code)
                put("parent_id", item.parentId)
                put("is_folder", if (item.isFolder) 1 else 0)
                put("attributes", item.attributesJson)
            }
            db.insertOrThrow("catalog", null, values)
        }
    }

    /** Versions before 0.9 kept a copy of the 1C prices, which nobody reads now. */
    private fun deleteOldPrices(db: SQLiteDatabase) {
        db.delete("price_records", null, null)
        db.delete("catalog_details", "collection=?", arrayOf(PRICES_ENTITY))
    }

    // Item cards and names of linked objects.

    fun details(collection: String, id: String): CachedRecord? =
        select("SELECT payload,updated_at FROM catalog_details WHERE collection=? AND id=?", collection, id) {
            CachedRecord(it.getString(0), it.getLong(1))
        }.firstOrNull()

    fun saveDetails(collection: String, id: String, payload: String) {
        val values = ContentValues().apply {
            put("collection", collection)
            put("id", id)
            put("payload", payload)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("catalog_details", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        keepLatest(writableDatabase, "catalog_details", MAX_SAVED_CARDS)
    }

    fun label(collection: String, id: String): CachedLabel? =
        select("SELECT label,updated_at FROM reference_labels WHERE collection=? AND id=?", collection, id) {
            CachedLabel(it.getString(0), it.getLong(1))
        }.firstOrNull()

    fun saveLabels(collection: String, labels: Map<String, String>) = change { db ->
        labels.forEach { (id, label) ->
            val values = ContentValues().apply {
                put("collection", collection)
                put("id", id)
                put("label", label)
                put("updated_at", System.currentTimeMillis())
            }
            db.insertWithOnConflict("reference_labels", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        }
        keepLatest(db, "reference_labels", MAX_SAVED_LABELS)
    }

    private fun keepLatest(db: SQLiteDatabase, table: String, count: Int) {
        db.execSQL("DELETE FROM $table WHERE rowid NOT IN (SELECT rowid FROM $table ORDER BY updated_at DESC LIMIT $count)")
    }

    private fun <T> select(sql: String, vararg arguments: String, read: (Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, arguments).use { it.map(read) }

    private fun <T> Cursor.map(read: (Cursor) -> T): List<T> = buildList { while (moveToNext()) add(read(this@map)) }

    /** All changes are saved together or not at all. */
    private fun change(action: (SQLiteDatabase) -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            action(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
