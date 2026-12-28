package kg.euromashina.mobile.documents.workorder

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import java.math.BigDecimal
import kg.euromashina.mobile.AppState
import kg.euromashina.mobile.AppViewModel
import kg.euromashina.mobile.WorkspaceScreen
import kg.euromashina.mobile.catalogs.DemoCatalogs
import kg.euromashina.mobile.catalogs.mobileusersettings.InvoiceFields
import kg.euromashina.mobile.common.connection.AccountIdentity
import kg.euromashina.mobile.common.theme.EuroTheme
import kg.euromashina.mobile.savePicture
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures of the screens that need 1C: all states of a work order, permitted fields, large font. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WorkOrderPicturesTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun workOrderStates() = takePictures("")

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h720dp-xxhdpi", fontScale = 1.5f)
    fun largeFontOnASmallPhone() = takePictures("-large-font")

    private val state = AppState(
        account = AccountIdentity("https://example.test/base", "Механик"),
        products = DemoCatalogs.products,
        customers = DemoCatalogs.customers,
        references = DemoCatalogs.references,
        invoiceFields = InvoiceFields(contract = true, warehouse = true, bank = true),
        workOrders = listOf(
            order("288 AR", WorkOrderStatus.DRAFT),
            order("01KG555ABC", WorkOrderStatus.ERROR, "Нет связи с 1С. Проверьте интернет и повторите."),
            order("", WorkOrderStatus.UNCERTAIN, "1С не ответила. Нажмите «Проверить в 1С»."),
            order("01KG777ADE", WorkOrderStatus.SENT, number = "EM-77"),
        ),
    )

    private fun order(plate: String, status: WorkOrderStatus, message: String = "", number: String = "") = WorkOrder(
        id = plate,
        date = "2026-12-28T10:00:00",
        customer = DemoCatalogs.customers.first { it.id == "demo-customer-1" },
        lines = listOf(line("demo-product-1", "2.5", "1250")),
        services = listOf(line("demo-service-1", "1", "12500")),
        status = status,
        message = message,
        remoteNumber = number,
        vehiclePlate = plate,
        repairDescription = "Диагностика и ремонт трансмиссии Allison",
    )

    private fun line(product: String, quantity: String, price: String) =
        WorkOrderLine(DemoCatalogs.products.first { it.id == product }, BigDecimal(quantity), BigDecimal(price))

    private fun takePictures(suffix: String) {
        val model = AppViewModel(ApplicationProvider.getApplicationContext())
        compose.setContent { EuroTheme { WorkspaceScreen(state, model) } }
        for (label in listOf("Нужна сверка с 1С", "Не закрыт", "В работе")) {
            compose.onNodeWithTag("orders-list").performScrollToNode(hasText(label))
        }
        compose.savePicture("orders-states$suffix.png")
        compose.onNodeWithTag("orders-closed").performClick()
        compose.onNodeWithText("01KG777ADE").performClick()
        compose.onNodeWithTag("order-pdf").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithTag("order-total").assertTextEquals("15\u00A0625,00\u00A0сом")
        compose.savePicture("order-closed$suffix.png", dialog = true)
        compose.onNodeWithTag("screen-close").performClick()
        compose.onNodeWithText("Создать заказ-наряд").assertIsDisplayed().performClick()
        compose.onNodeWithTag("invoice-bank").assertExists()
        compose.onNodeWithText("Сохранить").assertIsDisplayed()
        compose.savePicture("editor-all-fields$suffix.png")
    }
}
