package kg.euromashina.mobile.catalogs.mobileusersettings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.net.URI
import java.util.Collections
import kg.euromashina.mobile.AppViewModel
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.common.connection.AccountIdentity
import kg.euromashina.mobile.common.connection.ConnectionSettings
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.common.exchange.ODataResponse
import kg.euromashina.mobile.common.exchange.ODataTransport
import kg.euromashina.mobile.common.storage.LocalStore
import kg.euromashina.mobile.metadataFixture
import kg.euromashina.mobile.mobileSettingsJson
import kg.euromashina.mobile.rowsResponse
import kg.euromashina.mobile.waitFor
import kg.euromashina.mobile.waitUntilIdle
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PersonalSyncTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val product = "40000000-0000-0000-0000-000000000001"
    private val customer = "40000000-0000-0000-0000-000000000002"
    private val group = "40000000-0000-0000-0000-000000000004"
    private val refused = ODataResponse(403, "")

    /** 1C with one product and one customer. The tests change its answers while the app works. */
    private inner class Server : ODataTransport {
        private val metadata = metadataFixture()
        val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
        @Volatile var settings = ODataResponse(200, mobileSettingsJson(listOf(group), listOf(group)))
        @Volatile var catalogsWork = true

        override fun get(target: URI, authorization: String?, accept: String): ODataResponse {
            requests += target.toString()
            return when {
                target.path.endsWith("\$metadata") -> ODataResponse(200, metadata)
                authorization == null -> ODataResponse(401, "")
                target.path.endsWith("/hs/mobile-settings/settings") -> settings
                target.rawQuery.orEmpty().contains("top=0") -> rowsResponse()
                !catalogsWork -> ODataResponse(500, "")
                target.path.endsWith("Catalog_Номенклатура") ->
                    rowsResponse(row(product, "Новая услуга вне старой папки").put("Услуга", true))
                target.path.endsWith("Catalog_Контрагенты") -> rowsResponse(row(customer, "Ручной контрагент"))
                else -> rowsResponse()
            }
        }

        private fun row(id: String, name: String) =
            JSONObject().put("Ref_Key", id).put("Parent_Key", group).put("Description", name)

        fun model() = AppViewModel(application) { settings, password -> ODataClient(settings, password, true, this) }
    }

    private fun store(username: String): LocalStore {
        val settings = ConnectionSettings(AccountIdentity.DEVELOPMENT_URL, username)
        return LocalStore(application, AccountIdentity.create(settings, true).databaseName)
    }

    @Test fun revokedFoldersDisappearAndRevokedAccessEndsSession() {
        val server = Server()
        val model = server.model()
        model.login(model.state.value.settings.url, "personal-sync-test", "test")
        model.waitFor { it.lastCatalogSync > 0 && !it.catalogSyncing }
        assertTrue(model.state.value.loggedIn)
        assertEquals(product, model.state.value.products.single().id)
        assertTrue(model.state.value.products.single().isService)
        assertEquals(customer, model.state.value.customers.single().id)
        assertTrue(server.requests.none { it.contains("InformationRegister_") })

        server.settings = ODataResponse(200, mobileSettingsJson())
        model.syncCatalogs()
        model.waitFor { !it.catalogSyncing && it.products.isEmpty() && it.customers.isEmpty() }

        server.settings = refused
        model.syncCatalogs()
        model.waitFor { !it.loggedIn }
        assertTrue(model.state.value.products.isEmpty())
    }

    @Test fun missingSettingsDoNotShowPreviouslyCachedCatalogs() {
        val username = "missing-mobile-settings-test"
        store(username).use { it.replaceCatalogs(listOf(CatalogItem(product, "Старый кэш")), emptyList()) }
        val model = Server().apply { settings = refused }.model()
        model.login(model.state.value.settings.url, username, "test")
        model.waitUntilIdle()
        assertFalse(model.state.value.loggedIn)
        assertTrue(model.state.value.products.isEmpty())
        assertTrue(model.state.value.message.orEmpty().contains("настройкам"))
    }

    @Test fun newPermissionsPruneOldCacheEvenWhenODataRefreshFails() {
        val username = "prune-mobile-cache-test"
        val allowed = CatalogItem(product, "Разрешённый кэш", attributesJson = """{"Parent_Key":"$group"}""")
        val revoked = CatalogItem("40000000-0000-0000-0000-000000000099", "Отозванный элемент")
        val revokedCustomer = CatalogItem(customer, "Отозванный контрагент")
        store(username).use { it.replaceCatalogs(listOf(allowed, revoked), listOf(revokedCustomer)) }
        val server = Server().apply {
            settings = ODataResponse(200, mobileSettingsJson(productGroups = listOf(group)))
            catalogsWork = false
        }
        val model = server.model()
        model.login(model.state.value.settings.url, username, "test")
        model.waitFor { it.loggedIn && !it.catalogSyncing && it.syncError != null }
        assertEquals(listOf(product), model.state.value.products.map { it.id })
        assertTrue(model.state.value.customers.isEmpty())
        store(username).use { store ->
            assertEquals(listOf(product), store.catalog("products").map { it.id })
            assertTrue(store.catalog("customers").isEmpty())
        }
        model.logout()
    }
}
