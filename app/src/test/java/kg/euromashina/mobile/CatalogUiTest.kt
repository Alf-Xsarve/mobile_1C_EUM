package kg.euromashina.mobile

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import java.io.File
import kg.euromashina.mobile.catalogs.CatalogBrowser
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.CatalogKind
import kg.euromashina.mobile.catalogs.DemoCatalogs
import kg.euromashina.mobile.catalogs.contracts.ContractState
import kg.euromashina.mobile.catalogs.contracts.contracts
import kg.euromashina.mobile.catalogs.mobileusersettings.InvoiceFields
import kg.euromashina.mobile.common.connection.AccountIdentity
import kg.euromashina.mobile.common.theme.EuroTheme
import kg.euromashina.mobile.documents.workorder.WorkOrder
import kg.euromashina.mobile.documents.workorder.WorkOrderEditor
import kg.euromashina.mobile.documents.workorder.WorkOrderLine
import kg.euromashina.mobile.documents.workorder.WorkOrderStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CatalogFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun awaitTag(tag: String) { compose.waitUntil(20_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() } }
    private fun demo() {
        compose.runOnIdle { compose.activity.deleteDatabase("demo-local.db") }
        screenshot("login.png")
        compose.onNodeWithText("Посмотреть учебный режим").performClick()
        compose.waitUntil(20_000) { compose.onAllNodes(hasText("Создать заказ-наряд") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun browseFoldersSearchAllGroupsAndOpenRichCard() {
        demo()
        compose.onNodeWithText("Справочники").performClick()
        awaitTag("catalog-item-demo-scope")
        compose.onNodeWithTag("catalog-item-demo-scope").performClick()
        awaitTag("catalog-item-demo-parts")
        compose.onNodeWithTag("catalog-item-demo-parts").performClick()
        awaitTag("catalog-item-demo-filters")
        screenshot("catalog-folders.png")
        compose.onNodeWithTag("catalog-item-demo-filters").performClick()
        awaitTag("catalog-item-demo-product-1")
        compose.onNodeWithText("Заказы", substring = false).performClick()
        compose.onNodeWithText("Справочники", substring = false).performClick()
        awaitTag("catalog-item-demo-product-1")
        compose.onNodeWithTag("catalog-root").assertDoesNotExist()
        compose.onNodeWithTag("catalog-path").performClick()
        compose.onNodeWithTag("catalog-root").performClick()
        awaitTag("catalog-item-demo-scope")
        compose.onNodeWithTag("catalog-search").performTextReplacement("FILTER-001")
        awaitTag("catalog-item-demo-product-1")
        compose.onNodeWithTag("catalog-info-demo-product-1").performClick()
        awaitTag("catalog-detail")
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Артикул").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Карточка товара").assertIsDisplayed()
        screenshot("catalog-card.png", dialog = true)
        compose.onNodeWithTag("catalog-detail-close").performClick()
        compose.onNodeWithTag("catalog-item-demo-product-1").assertIsDisplayed()
    }

    @Test fun loadingIsASeparatePageAndListsHaveNoDownloadControls() {
        demo()
        compose.onNodeWithText("Загрузка", substring = false).performClick()
        compose.onNodeWithText("Загрузка данных").assertIsDisplayed()
        compose.onNodeWithTag("catalog-sync").assertIsNotEnabled()
        screenshot("catalog-loading.png")
        compose.onNodeWithTag("open-catalogs").performClick()
        awaitTag("catalog-item-demo-scope")
        compose.onNodeWithTag("catalog-sync").assertDoesNotExist()
        compose.onNodeWithText("Последняя успешная загрузка:", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("catalog-search").assertIsDisplayed()
    }

    @Test fun createInvoiceUsingFolderPickerAndSelectionFromCard() {
        demo()
        compose.onNodeWithText("Создать заказ-наряд").performClick()
        for (tag in listOf("invoice-contract", "invoice-warehouse", "invoice-bank")) compose.onNodeWithTag(tag).assertDoesNotExist()
        compose.onNodeWithText("НДС",substring=true).assertDoesNotExist()
        compose.onNodeWithText("НСП",substring=true).assertDoesNotExist()
        compose.onNodeWithText("Выбрать контрагента").performScrollTo()
        compose.onNodeWithText("Выбрать контрагента").performClick()
        awaitTag("catalog-item-demo-buyers")
        compose.onNodeWithTag("catalog-item-demo-buyers").performClick()
        awaitTag("catalog-item-demo-customer-1")
        compose.onNodeWithText("Выбор контрагента").assertIsDisplayed()
        compose.onNodeWithTag("catalog-info-demo-customer-1").performClick()
        awaitTag("catalog-detail")
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("catalog-detail-pick") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("catalog-detail-pick").performClick()
        compose.onNodeWithTag("invoice-vehicle").performTextReplacement("288 AR")
        compose.onNodeWithTag("invoice-repair").performTextReplacement("Диагностика и ремонт трансмиссии Allison")
        compose.onNodeWithText("Добавить деталь").performScrollTo().performClick()
        awaitTag("catalog-search")
        compose.onNodeWithTag("catalog-search").performTextReplacement("FILTER-001")
        awaitTag("catalog-item-demo-product-1")
        compose.onNodeWithTag("catalog-item-demo-product-1").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("invoice-line-price").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("invoice-line-price").performTextReplacement("100.25")
        compose.onNodeWithText("Сумма: 100,25\u00A0сом").assertIsDisplayed()
        screenshot("invoice-line.png")
        compose.onNodeWithText("Добавить", substring = false).performClick()
        compose.onNodeWithText("Добавить услугу").performScrollTo().performClick()
        awaitTag("catalog-item-demo-scope")
        compose.onNodeWithTag("catalog-item-demo-scope").performClick()
        awaitTag("catalog-item-demo-service-1")
        compose.onNodeWithTag("catalog-item-demo-parts").assertDoesNotExist()
        compose.onNodeWithText("Выбор услуги").assertIsDisplayed()
        compose.onNodeWithTag("catalog-item-demo-service-1").performClick()
        awaitTag("invoice-line-price")
        compose.onNodeWithText("Работа по часам").assertDoesNotExist()
        compose.onNodeWithTag("invoice-work").assertDoesNotExist()
        compose.onNodeWithTag("invoice-line-quantity").performTextReplacement("2")
        compose.onNodeWithTag("invoice-line-price").performTextReplacement("250")
        screenshot("invoice-work.png")
        compose.onNodeWithText("Добавить", substring = false).performClick()
        compose.onNodeWithText("Услуги", substring = false).performScrollTo()
        compose.onNodeWithText("НДС",substring=true).assertDoesNotExist()
        compose.onNodeWithText("НСП",substring=true).assertDoesNotExist()
        compose.onNodeWithTag("order-total").assertIsDisplayed().assertTextEquals("600,25\u00A0сом")
        screenshot("invoice-sections.png")
        compose.onNodeWithTag("invoice-date").performScrollTo()
        screenshot("order-editor.png")
        compose.onNodeWithTag("invoice-date").performClick()
        compose.onNodeWithText("Готово").assertIsDisplayed()
        screenshot("order-date.png", dialog = true)
        compose.onNodeWithText("Отмена").performClick()
        compose.onNodeWithText("Сохранить").assertIsDisplayed().performClick()
        compose.waitUntil(20_000) { compose.onAllNodesWithText("Заказ-наряды").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Учебный покупатель").assertIsDisplayed()
        compose.onNodeWithText("600,25\u00A0сом").assertIsDisplayed()
        screenshot("orders-list.png")
        compose.onNodeWithText("Учебный покупатель").performClick()
        compose.onNodeWithText("Договор", substring = true).assertDoesNotExist()
        screenshot("work-order-card.png", dialog = true)
        compose.onNodeWithText("Детали для ремонта").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Услуги", substring = false).assertIsDisplayed()
        compose.onNodeWithTag("order-close").assertIsDisplayed().assertIsNotEnabled()
    }

    private fun screenshot(name: String, dialog: Boolean = false) {
        val dir = File(checkNotNull(System.getProperty("euromashina.screenshotDir"))).apply { mkdirs() }
        compose.waitForIdle()
        compose.runOnIdle {
            val view = if (dialog) checkNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog().window).decorView else compose.activity.window.decorView
            val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap))
            File(dir, name).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CatalogDensityTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun checkDensity(customers: Boolean, name: String) {
        val products = (1..120).map { CatalogItem("p$it", "Фильтр масляный, позиция ${it.toString().padStart(3, '0')}", "P-$it",
            attributesJson = """{"Артикул":"FILTER-$it"}""") }
        val buyers = (1..120).map { CatalogItem("c$it", "ОсОО «Автокомплект ${it.toString().padStart(3, '0')}»", "K-$it",
            attributesJson = """{"ИНН":"10000000${it.toString().padStart(4, '0')}"}""") }
        val state = AppState(products = products, customers = buyers, account = AccountIdentity("https://example.test/base", "Тестовый пользователь"))
        val application = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val model = AppViewModel(application)
        compose.setContent { EuroTheme {
            Surface(Modifier.fillMaxSize()) { WorkspaceScreen(state, model) }
        } }
        compose.onNodeWithText("Подключение", substring = false).assertDoesNotExist()
        compose.onNodeWithText("Справочники", substring = false).performClick()
        if (customers) compose.onNodeWithText("Контрагенты (120)").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Показано 50 из 120").fetchSemanticsNodes().isNotEmpty() }
        val viewport = compose.onNodeWithTag("catalog-list").fetchSemanticsNode().boundsInRoot
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val density = application.resources.displayMetrics.density
        val search = compose.onNodeWithTag("catalog-search").fetchSemanticsNode().boundsInRoot
        assertTrue("List must occupy at least 70% of the screen", viewport.height / root.height >= 0.70f)
        assertTrue("Search must remain compact", search.height / density <= 42f)
        val rows = compose.onAllNodes(SemanticsMatcher("catalog rows") {
            it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.startsWith("catalog-item-") == true
        }).fetchSemanticsNodes().count {
            val bounds = it.boundsInRoot
            bounds.height >= 48f * density && bounds.top >= viewport.top && bounds.bottom <= viewport.bottom
        }
        assertTrue("At least ten readable rows must fit", rows >= 10)
        println("Catalog density: ${if (customers) "customers" else "products"}; visible=$rows; viewport=${viewport.height / root.height}; searchDp=${search.height / density}")
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap))
            val dir = File(checkNotNull(System.getProperty("euromashina.screenshotDir"))).apply { mkdirs() }
            File(dir, name).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    @Test fun productsUseMostOfTheScreen() = checkDensity(false, "catalog-products-compact.png")
    @Test fun customersUseMostOfTheScreen() = checkDensity(true, "catalog-customers-compact.png")
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class CatalogPagingUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun showMoreAddsFiftyAndSearchFindsAnUnshownRow() {
        val entries = (1..120).map { CatalogItem("row-$it", "Товар ${it.toString().padStart(3, '0')}") }
        var selected: CatalogItem? = null
        compose.setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) {
            CatalogBrowser(CatalogKind.PRODUCTS, entries, true, onOpen = { selected = it }, modifier = Modifier.fillMaxSize())
        } } }
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Показано 50 из 120").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("catalog-list").performScrollToNode(hasTestTag("catalog-more"))
        compose.onNodeWithTag("catalog-more").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Показано 100 из 120").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("catalog-search").performTextReplacement("120")
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("catalog-item-row-120").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("catalog-item-row-120").performClick()
        compose.runOnIdle { assertEquals("row-120", selected?.id) }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class InvoiceFieldChoiceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun permittedFieldsAreShownAndContractFollowsTheCustomer() {
        var saved: WorkOrder? = null
        var state by mutableStateOf(AppState(customers = DemoCatalogs.customers.filter { !it.isFolder }.map { it.copy(parentId = "") }, products = DemoCatalogs.products,
            references = DemoCatalogs.references, invoiceFields = InvoiceFields(contract = true, warehouse = true, bank = true)))
        val order = WorkOrder(customer = DemoCatalogs.customers.first { it.id == "demo-customer-1" },
            lines = listOf(WorkOrderLine(DemoCatalogs.products.first { it.id == "demo-product-1" }, java.math.BigDecimal.ONE, java.math.BigDecimal.TEN)))
        compose.setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) {
            WorkOrderEditor(state, order, onLoadContracts = { state = state.copy(contracts = ContractState(it.id, DemoCatalogs.contracts(it.id))) },
                onInspect = { _, _, _ -> }, onCancel = {}, onSave = { saved = it })
        } } }
        compose.onNodeWithTag("invoice-contract").assertTextEquals("Договор", "По умолчанию").performClick()
        compose.onNodeWithTag("contract-item-demo-contract-demo-customer-1-1").performClick()
        compose.onNodeWithTag("invoice-contract").assertTextEquals("Договор", "Основной договор · учебный")
        compose.onNodeWithTag("invoice-bank").performScrollTo().performClick()
        compose.onNodeWithText("Учебный счёт").performClick()
        compose.onNodeWithTag("invoice-bank").assertTextEquals("Банковский счёт", "Учебный счёт")
        compose.onNodeWithText("Учебный покупатель", substring = false).performScrollTo().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("catalog-item-demo-customer-2").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("catalog-item-demo-customer-2").performClick()
        compose.onNodeWithTag("invoice-contract").assertTextEquals("Договор", "По умолчанию").performClick()
        compose.onNodeWithTag("contract-item-demo-contract-demo-customer-1-1").assertDoesNotExist()
        compose.onNodeWithTag("contract-item-demo-contract-demo-customer-2-2").performClick()
        compose.onNodeWithText("Сохранить", substring = false).assertIsDisplayed().performClick()
        assertEquals("demo-contract-demo-customer-2-2", saved?.contract?.id)
        assertEquals("", saved?.accounting?.bank)
    }

    @Test fun leavingTheEditorAsksOnlyWhenSomethingChanged() {
        var cancelled = 0
        compose.setContent { MaterialTheme { WorkOrderEditor(AppState(), null, onLoadContracts = {}, onInspect = { _, _, _ -> }, onCancel = { cancelled++ }, onSave = {}) } }
        compose.onNodeWithTag("editor-cancel").performClick()
        compose.runOnIdle { assertEquals(1, cancelled) }
        compose.onNodeWithTag("invoice-vehicle").performTextInput("288 AR")
        compose.onNodeWithTag("editor-cancel").performClick()
        compose.onNodeWithText("Остаться").performClick()
        compose.runOnIdle { assertEquals(1, cancelled) }
        compose.onNodeWithTag("editor-cancel").performClick()
        compose.onNodeWithTag("editor-discard").performClick()
        compose.runOnIdle { assertEquals(2, cancelled) }
    }
}

/** Pictures of the screens that need 1C: all states of a work order, large font, permitted fields, the invoice. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenPicturesTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val customer = DemoCatalogs.customers.first { it.id == "demo-customer-1" }
    private val line = WorkOrderLine(DemoCatalogs.products.first { it.id == "demo-product-1" }, java.math.BigDecimal("2.5"), java.math.BigDecimal("1250"))
    private val service = WorkOrderLine(DemoCatalogs.products.first { it.id == "demo-service-1" }, java.math.BigDecimal.ONE, java.math.BigDecimal("12500"))
    private fun order(plate: String, status: WorkOrderStatus, message: String = "", number: String = "") = WorkOrder(id = plate, date = "2026-12-28T10:00:00",
        customer = customer, lines = listOf(line), services = listOf(service), status = status, vehiclePlate = plate, message = message, remoteNumber = number,
        repairDescription = "Диагностика и ремонт трансмиссии Allison")
    private val failed = order("01KG555ABC", WorkOrderStatus.ERROR, "Нет связи с 1С. Проверьте интернет и повторите.")
    private val closed = order("01KG777ADE", WorkOrderStatus.SENT, number = "EM-77")
    private val state = AppState(account = AccountIdentity("https://example.test/base", "Механик"), products = DemoCatalogs.products, customers = DemoCatalogs.customers,
        references = DemoCatalogs.references, invoiceFields = InvoiceFields(contract = true, warehouse = true, bank = true),
        workOrders = listOf(order("288 AR", WorkOrderStatus.DRAFT), failed, order("", WorkOrderStatus.UNCERTAIN, "1С не ответила. Нажмите «Проверить в 1С»."), closed))

    private fun picture(name: String, dialog: Boolean = false) {
        compose.waitForIdle()
        compose.runOnIdle {
            val view = if (dialog) checkNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog().window).decorView else compose.activity.window.decorView
            val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap))
            val dir = File(checkNotNull(System.getProperty("euromashina.screenshotDir"))).apply { mkdirs() }
            File(dir, name).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    private fun workspace(suffix: String) {
        val model = AppViewModel(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        compose.setContent { EuroTheme { WorkspaceScreen(state, model) } }
        for (label in listOf("Нужна сверка с 1С", "Не закрыт", "В работе")) compose.onNodeWithTag("orders-list").performScrollToNode(hasText(label))
        picture("orders-states$suffix.png")
        compose.onNodeWithTag("orders-closed").performClick()
        compose.onNodeWithText("01KG777ADE").performClick()
        compose.onNodeWithTag("order-pdf").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithTag("order-total").assertTextEquals("15\u00A0625,00\u00A0сом")
        picture("order-closed$suffix.png", dialog = true)
        compose.onNodeWithTag("screen-close").performClick()
        compose.onNodeWithText("Создать заказ-наряд").assertIsDisplayed().performClick()
        compose.onNodeWithTag("invoice-bank").assertExists()
        compose.onNodeWithText("Сохранить").assertIsDisplayed()
        picture("editor-all-fields$suffix.png")
    }

    @Test fun workOrderStates() = workspace("")

    @Test @Config(sdk = [35], qualifiers = "w360dp-h720dp-xxhdpi", fontScale = 1.5f) fun largeFontOnASmallPhone() = workspace("-large-font")

    @Test fun calendarChangesTheDateButNotItsStoredFormat() {
        var saved: WorkOrder? = null
        compose.setContent { EuroTheme { Surface(Modifier.fillMaxSize()) {
            WorkOrderEditor(state, failed, onLoadContracts = {}, onInspect = { _, _, _ -> }, onCancel = {}, onSave = { saved = it })
        } } }
        compose.onNodeWithTag("invoice-date").performScrollTo().assertTextEquals("Дата", "28.12.2026").performClick()
        compose.onNodeWithText("15 декабря 2026", substring = true).performClick()
        compose.onNodeWithText("Готово").performClick()
        compose.onNodeWithTag("invoice-date").assertTextEquals("Дата", "15.12.2026")
        compose.onNodeWithText("Сохранить").performClick()
        assertEquals("2026-12-15T00:00:00", saved?.date)
    }

    @Test fun invoiceScreen() {
        // Robolectric cannot draw a PDF, so the picture shows the screen with a file that did not open.
        val file = File(compose.activity.cacheDir, "missing.pdf")
        compose.setContent { EuroTheme { kg.euromashina.mobile.documents.invoice.InvoicePdfDialog(
            kg.euromashina.mobile.documents.invoice.InvoicePdf("order", "EM-77", file), false, {}, {}) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Не удалось показать PDF", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("invoice-print").assertIsDisplayed()
        picture("invoice-pdf.png", dialog = true)
    }
}
