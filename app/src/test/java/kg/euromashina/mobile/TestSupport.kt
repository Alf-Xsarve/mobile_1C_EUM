package kg.euromashina.mobile

import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import java.io.File
import kg.euromashina.mobile.common.connection.ConnectionSettings
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.common.exchange.ODataResponse
import kg.euromashina.mobile.common.exchange.ODataTransport
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog

const val HIDDEN_INVOICE_FIELDS = """{"contract":false,"warehouse":false,"bank":false,"organization":""}"""

/** Metadata saved from the real publication. */
fun metadataFixture(): String =
    AppState::class.java.getResourceAsStream("/fixtures/em-metadata.xml")!!.bufferedReader().use { it.readText() }

/** An answer of the settings service of the 1C extension. */
fun mobileSettingsJson(
    productGroups: List<String> = emptyList(),
    customerGroups: List<String> = emptyList(),
    settingsId: String = "30000000-0000-0000-0000-000000000099",
    invoiceFields: String = HIDDEN_INVOICE_FIELDS,
    schemaVersion: Int = 3,
): String = JSONObject()
    .put("schemaVersion", schemaVersion)
    .put("settingsId", settingsId)
    .put("productGroups", JSONArray(productGroups))
    .put("customerGroups", JSONArray(customerGroups))
    .put("invoiceFields", JSONObject(invoiceFields))
    .toString()

fun rowsResponse(vararg rows: JSONObject): ODataResponse =
    ODataResponse(200, JSONObject().put("value", JSONArray(rows.toList())).toString())

fun testClient(url: String = "https://example.test/base/", transport: ODataTransport): ODataClient =
    ODataClient(ConnectionSettings(url, "user"), "secret", transport = transport)

/** Lets background work reach the main thread until [condition] holds. */
fun AppViewModel.waitFor(condition: (AppState) -> Boolean) {
    val deadline = System.nanoTime() + 15_000_000_000L
    while (!condition(state.value) && System.nanoTime() < deadline) {
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(10)
    }
    val current = state.value
    assertTrue(
        "Timed out: loggedIn=${current.loggedIn}; busy=${current.busy}; message=${current.message}; sync=${current.syncError}",
        condition(current),
    )
}

fun AppViewModel.waitUntilIdle() = waitFor { !it.busy }

fun ComposeTestRule.waitFor(node: SemanticsMatcher) =
    waitUntil(20_000) { onAllNodes(node).fetchSemanticsNodes().isNotEmpty() }

fun ComposeTestRule.waitForTag(tag: String) = waitFor(hasTestTag(tag))

/** Signs in to the demo mode with fresh data. */
fun AndroidComposeTestRule<*, MainActivity>.openDemo() {
    runOnIdle { activity.deleteDatabase("demo-local.db") }
    savePicture("login.png")
    onNodeWithText("Посмотреть учебный режим").performClick()
    waitFor(hasText("Создать заказ-наряд") and isEnabled())
}

/** Saves a picture of the screen, or of the dialog over it, for a visual check. */
fun AndroidComposeTestRule<*, out ComponentActivity>.savePicture(name: String, dialog: Boolean = false) {
    waitForIdle()
    runOnIdle {
        val window = if (dialog) latestDialog().window else activity.window
        val view = checkNotNull(window).decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val folder = File(checkNotNull(System.getProperty("euromashina.screenshotDir"))).apply { mkdirs() }
        File(folder, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}

private fun latestDialog(): Dialog = ShadowDialog.getLatestDialog()
