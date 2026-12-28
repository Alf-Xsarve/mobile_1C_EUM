package kg.euromashina.mobile.catalogs

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kg.euromashina.mobile.AppViewModel
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.common.exchange.ODataResponse
import kg.euromashina.mobile.common.exchange.ODataTransport
import kg.euromashina.mobile.metadataFixture
import kg.euromashina.mobile.mobileSettingsJson
import kg.euromashina.mobile.rowsResponse
import kg.euromashina.mobile.waitFor
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackgroundSyncTest {
    private val metadata = metadataFixture()

    /** Signs in at once; [catalogRows] answers the requests of the background loading. */
    private fun model(onRequest: (String) -> Unit = {}, catalogRows: () -> ODataResponse): AppViewModel {
        val transport = ODataTransport { uri, authorization, _ ->
            onRequest(uri.path)
            when {
                uri.path.endsWith("\$metadata") -> ODataResponse(200, metadata)
                authorization == null -> ODataResponse(401, "")
                uri.path.endsWith("/hs/mobile-settings/settings") -> ODataResponse(200, mobileSettingsJson())
                uri.rawQuery.orEmpty().contains("top=0") -> rowsResponse()
                else -> catalogRows()
            }
        }
        return AppViewModel(ApplicationProvider.getApplicationContext<Application>()) { settings, password ->
            ODataClient(settings, password, true, transport)
        }
    }

    @Test fun loadingDoesNotBlockWorkAndIsDroppedAfterSignOut() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val model = model {
            entered.countDown()
            release.await(5, TimeUnit.SECONDS)
            rowsResponse()
        }
        model.login(model.state.value.settings.url, "background-test", "test")
        model.waitFor { entered.count == 0L }
        assertTrue(model.state.value.loggedIn)
        assertTrue(model.state.value.catalogSyncing)
        assertFalse("Catalog refresh must not use the editing/sending lock", model.state.value.busy)
        model.logout()
        release.countDown()
        repeat(20) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        assertFalse(model.state.value.loggedIn)
        assertFalse(model.state.value.catalogSyncing)
        assertTrue(model.state.value.products.isEmpty())
        assertTrue(model.state.value.references.isEmpty())
    }

    @Test fun pricesAreNeverRequested() {
        val calls = Collections.synchronizedList(mutableListOf<String>())
        val model = model(onRequest = { calls += it }) { rowsResponse() }
        model.login(model.state.value.settings.url, "no-prices-test", "test")
        model.waitFor { it.lastCatalogSync > 0 }
        assertTrue(calls.any { it.endsWith("Catalog_Склады") })
        assertTrue(calls.none { it.contains("InformationRegister_") })
        model.logout()
    }
}
