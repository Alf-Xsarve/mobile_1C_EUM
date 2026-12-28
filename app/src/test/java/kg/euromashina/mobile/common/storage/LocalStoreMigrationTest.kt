package kg.euromashina.mobile.common.storage

import android.content.Context
import android.database.DatabaseUtils
import androidx.test.core.app.ApplicationProvider
import java.math.BigDecimal
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.CatalogKind
import kg.euromashina.mobile.catalogs.DemoCatalogs
import kg.euromashina.mobile.catalogs.catalog
import kg.euromashina.mobile.catalogs.contracts.contracts
import kg.euromashina.mobile.common.connection.AccountIdentity
import kg.euromashina.mobile.common.connection.ConnectionSettings
import kg.euromashina.mobile.documents.workorder.WorkOrder
import kg.euromashina.mobile.documents.workorder.WorkOrderJson
import kg.euromashina.mobile.documents.workorder.WorkOrderLine
import kg.euromashina.mobile.documents.workorder.WorkOrderStatus
import kg.euromashina.mobile.informationregisters.prices.PRICES_ENTITY
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LocalStoreMigrationTest {
    private val order = WorkOrder(
        customer = CatalogItem("c", "Покупатель"),
        lines = listOf(WorkOrderLine(CatalogItem("p", "Товар"), BigDecimal.ONE, BigDecimal.TEN)),
    )

    @Test fun upgradeKeepsExistingCatalogAndOrdersAndAddsPersistentFolders() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-test.db"
        context.deleteDatabase(name)
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
            old.execSQL("CREATE TABLE invoices (id TEXT PRIMARY KEY, payload TEXT NOT NULL)")
            old.execSQL(
                "CREATE TABLE catalog (kind TEXT NOT NULL,id TEXT NOT NULL,name TEXT NOT NULL,code TEXT NOT NULL,PRIMARY KEY(kind,id))",
            )
            old.execSQL("INSERT INTO invoices(id,payload) VALUES(?,?)", arrayOf(order.id, WorkOrderJson.encode(order)))
            old.execSQL("INSERT INTO catalog VALUES('products','p','Товар','P001')")
            old.version = 1
        }
        LocalStore(context, name).use { store ->
            assertEquals(order, store.workOrders().single())
            assertEquals(CatalogItem("p", "Товар", "P001"), store.catalog("products").single())
            store.replaceCatalogs(DemoCatalogs.products, DemoCatalogs.customers)
            store.saveDetails(CatalogKind.PRODUCTS.entity, "demo-product-1", """{"Артикул":"A-1"}""")
            store.saveLabels("Catalog_Units", mapOf("unit" to "Штука"))
            assertTrue(store.lastCatalogSync() > 0)
        }
        LocalStore(context, name).use { store ->
            assertEquals(order, store.workOrders().single())
            assertTrue(store.catalog("products").any { it.isFolder })
            assertEquals("demo-filters", store.catalog("products").first { it.id == "demo-product-1" }.parentId)
            assertNotNull(store.details(CatalogKind.PRODUCTS.entity, "demo-product-1"))
            assertEquals("Штука", store.label("Catalog_Units", "unit")?.label)
        }
    }

    @Test fun accountDatabasesCannotReadEachOthersCachedRecords() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val first = AccountIdentity.create(ConnectionSettings("https://example.com/base", "first")).databaseName
        val second = AccountIdentity.create(ConnectionSettings("https://example.com/base", "second")).databaseName
        context.deleteDatabase(first)
        context.deleteDatabase(second)
        LocalStore(context, first).use { it.replaceCatalogs(DemoCatalogs.products, DemoCatalogs.customers) }
        LocalStore(context, second).use { store ->
            assertTrue(store.catalog("products").isEmpty())
            assertTrue(store.workOrders().isEmpty())
        }
    }

    @Test fun contractsPersistPerOwnerAndEmptyRefreshClearsOnlyThatOwnersCache() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "contracts-cache-test.db"
        context.deleteDatabase(name)
        LocalStore(context, name).use { store ->
            store.replaceContracts("first", DemoCatalogs.contracts("first"))
            store.replaceContracts("second", DemoCatalogs.contracts("second"))
        }
        LocalStore(context, name).use { store ->
            assertTrue(store.contracts("first").all { it.attribute("Owner_Key") == "first" })
            assertEquals(2, store.contracts("second").size)
            assertThrows(IllegalArgumentException::class.java) { store.replaceContracts("first", DemoCatalogs.contracts("second")) }
            store.replaceContracts("first", emptyList())
            assertTrue(store.contracts("first").isEmpty())
            assertEquals(2, store.contracts("second").size)
        }
    }

    @Test fun interruptedSendingBecomesReconciliation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "sending-recovery.db"
        context.deleteDatabase(name)
        LocalStore(context, name).use { it.save(order.copy(status = WorkOrderStatus.SENDING)) }
        LocalStore(context, name).use { store ->
            store.recoverSending()
            assertEquals(WorkOrderStatus.UNCERTAIN, store.workOrders().single().status)
        }
    }

    @Test fun loadingCatalogsRemovesPricesOfOlderVersions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "old-prices.db"
        context.deleteDatabase(name)
        LocalStore(context, name).use { store ->
            store.writableDatabase.execSQL("INSERT INTO price_records VALUES('org','type','p','2026-12-01','{}')")
            store.saveDetails(PRICES_ENTITY, "p|org", "{}")
            store.saveDetails(CatalogKind.PRODUCTS.entity, "p", "{}")
            store.replaceCatalogs(DemoCatalogs.products, DemoCatalogs.customers)
            assertEquals(0, DatabaseUtils.queryNumEntries(store.readableDatabase, "price_records"))
            assertNull(store.details(PRICES_ENTITY, "p|org"))
            assertNotNull(store.details(CatalogKind.PRODUCTS.entity, "p"))
        }
    }
}
