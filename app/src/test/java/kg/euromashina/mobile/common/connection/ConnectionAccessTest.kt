package kg.euromashina.mobile.common.connection

import android.app.Application
import android.os.Looper
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import kg.euromashina.mobile.AppState
import kg.euromashina.mobile.AppViewModel
import kg.euromashina.mobile.WorkspaceScreen
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.common.exchange.ODataResponse
import kg.euromashina.mobile.common.exchange.ODataTransport
import kg.euromashina.mobile.metadataFixture
import kg.euromashina.mobile.mobileSettingsJson
import kg.euromashina.mobile.waitFor
import kg.euromashina.mobile.waitUntilIdle
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConnectionAccessTest {
    @get:Rule val compose = createComposeRule()

    @Test fun enteringProgrammerNameAloneDoesNotRevealAddress() {
        var state by mutableStateOf(AppState(settings = ConnectionSettings("https://example.test/base/")))
        var requested = false
        compose.setContent { MaterialTheme {
            LoginScreen(state, { _, _, _ -> }, {}, { _, _ -> requested = true },
                { state = state.copy(connectionEditorAuthorized = false) })
        } }
        compose.onNodeWithText("Адрес базы").assertDoesNotExist()
        compose.onNode(hasSetTextAction() and hasText("Логин 1С")).performTextReplacement("Программист")
        compose.onNodeWithText("Адрес базы").assertDoesNotExist()
        compose.onNodeWithText("Настроить адрес базы").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(requested) }
        compose.onNodeWithText("Адрес базы").assertDoesNotExist()
        compose.runOnIdle { state = state.copy(connectionEditorAuthorized = true) }
        compose.onNodeWithText("Адрес базы").assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText("Логин 1С")).performTextReplacement("Менеджер")
        compose.onNodeWithText("Адрес базы").assertDoesNotExist()
    }

    @Test fun ordinaryLoginCannotOverrideServerEvenByCallingViewModelDirectly() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        var calls = 0
        val model = AppViewModel(application) { _, _ -> calls++; error("Network should not be reached") }
        model.login("https://another.test/base/", "Менеджер", "test")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, calls)
        assertFalse(model.state.value.loggedIn)
        model.checkConnection()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, calls)
        assertFalse(model.state.value.canManageConnection)
    }

    @Test fun builtInAddressReplacesOldSavedAddressOnlyOnce() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val preferences = application.getSharedPreferences("connection", 0)
        preferences.edit().clear().putString("url", "http://old.test/base/odata/standard.odata/").putString("username", "Механик").commit()
        val updated = AppViewModel(application).state.value.settings
        assertEquals("http://rdp.it-help.kg:85/EM/odata/standard.odata/", updated.url)
        assertEquals("Механик", updated.username)
        preferences.edit().putString("url", "https://chosen.test/base/odata/standard.odata/").commit()
        assertEquals("https://chosen.test/base/odata/standard.odata/", AppViewModel(application).state.value.settings.url)
    }

    @Test fun qrLoginAsksBeforeSendingPasswordToNewServer() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val metadata = metadataFixture()
        var clients = 0
        val model = AppViewModel(application) { settings, password ->
            clients++
            assertEquals("https://qr.example.test/EM/odata/standard.odata/", settings.url)
            assertEquals("Механик", settings.username)
            ODataClient(settings, password, true, ODataTransport { uri, auth, _ ->
                when {
                    uri.path.endsWith("\$metadata") -> ODataResponse(200, metadata)
                    auth == null -> ODataResponse(401, "")
                    uri.path.endsWith("/hs/mobile-settings/settings") -> ODataResponse(200, mobileSettingsJson())
                    else -> ODataResponse(200, """{"value":[]}""")
                }
            })
        }
        val code = """{"url":"https://qr.example.test/EM/odata/standard.odata/","login":"Механик","password":"test"}"""
        model.loginByQr("чужой код")
        model.waitFor { !it.busy && it.message != null }
        model.loginByQr(code)
        model.waitFor { !it.busy && it.pendingQr != null }
        assertEquals(0, clients)
        model.cancelQr()
        assertNull(model.state.value.pendingQr)
        model.loginByQr(code)
        model.waitFor { !it.busy && it.pendingQr != null }
        model.confirmQr()
        model.waitFor { it.loggedIn }
        assertEquals("Механик", model.state.value.account?.username)
        model.logout()
        // The confirmed address is remembered, so the next scan signs in without a question.
        model.waitUntilIdle()
        if (model.state.value.loggedIn) model.logout()
        model.loginByQr(code)
        model.waitFor { it.loggedIn }
        assertNull(model.state.value.pendingQr)
        model.waitUntilIdle()
        model.logout()
    }

    @Test fun settingsUnlockRequiresSuccessfulOneCAuthentication() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val metadata = metadataFixture()
        val model = AppViewModel(application) { settings, password ->
            ODataClient(settings, password, true, ODataTransport { uri, auth, _ ->
                when {
                    uri.path.endsWith("\$metadata") -> ODataResponse(200, metadata)
                    auth == null || password != "test-correct" -> ODataResponse(401, "")
                    else -> ODataResponse(200, """{"value":[]}""")
                }
            })
        }
        model.authorizeConnectionSettings("Программист", "wrong")
        model.waitUntilIdle()
        assertFalse(model.state.value.connectionEditorAuthorized)
        model.authorizeConnectionSettings("Программист", "test-correct")
        model.waitUntilIdle()
        assertTrue(model.state.value.connectionEditorAuthorized)
        assertFalse(model.state.value.loggedIn)
        model.lockConnectionSettings()
        assertFalse(model.state.value.connectionEditorAuthorized)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConnectionTabTest {
    @get:Rule val compose = createComposeRule()

    @Test fun onlyAuthenticatedProgrammerCanSeeConnectionTab() {
        val model = AppViewModel(ApplicationProvider.getApplicationContext<Application>())
        var state by mutableStateOf(AppState(account = AccountIdentity("https://example.test/base/", "Менеджер")))
        compose.setContent { MaterialTheme { WorkspaceScreen(state, model) } }
        compose.onNodeWithText("Подключение", substring = false).assertDoesNotExist()
        compose.onNodeWithText("https://example.test/base/").assertDoesNotExist()
        compose.runOnIdle { state = state.copy(account = AccountIdentity("https://example.test/base/", "Программист")) }
        compose.onNodeWithText("Подключение", substring = false).performClick()
        compose.onNodeWithText("https://example.test/base/").assertIsDisplayed()
        compose.runOnIdle { state = state.copy(account = AccountIdentity("https://example.test/base/", "Менеджер")) }
        compose.onNodeWithText("Подключение", substring = false).assertDoesNotExist()
        compose.onNodeWithText("https://example.test/base/").assertDoesNotExist()
    }
}
