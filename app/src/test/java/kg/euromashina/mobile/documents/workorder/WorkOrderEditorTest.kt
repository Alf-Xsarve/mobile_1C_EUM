package kg.euromashina.mobile.documents.workorder

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import java.math.BigDecimal
import kg.euromashina.mobile.AppState
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.DemoCatalogs
import kg.euromashina.mobile.catalogs.contracts.ContractState
import kg.euromashina.mobile.catalogs.mobileusersettings.InvoiceFields
import kg.euromashina.mobile.common.theme.EuroTheme
import kg.euromashina.mobile.waitForTag
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class WorkOrderEditorTest {
    @get:Rule val compose = createComposeRule()

    private var saved: WorkOrder? = null
    private var cancelled = 0
    private var state by mutableStateOf(AppState(
        customers = DemoCatalogs.customers.filter { !it.isFolder }.map { it.copy(parentId = "") },
        products = DemoCatalogs.products,
        references = DemoCatalogs.references,
        invoiceFields = InvoiceFields(contract = true, warehouse = true, bank = true),
    ))
    private val order = WorkOrder(
        date = "2026-12-28T10:00:00",
        customer = DemoCatalogs.customers.first { it.id == "demo-customer-1" },
        lines = listOf(
            WorkOrderLine(DemoCatalogs.products.first { it.id == "demo-product-1" }, BigDecimal.ONE, BigDecimal.TEN),
        ),
    )

    @Composable
    private fun Editor(existing: WorkOrder?, onLoadContracts: (CatalogItem) -> Unit = {}) = EuroTheme {
        Surface(Modifier.fillMaxSize()) {
            WorkOrderEditor(
                state,
                existing,
                onLoadContracts,
                onInspect = { _, _, _ -> },
                onCancel = { cancelled++ },
                onSave = { saved = it },
            )
        }
    }

    @Test fun permittedFieldsAreShownAndContractFollowsTheCustomer() {
        compose.setContent {
            Editor(order) { state = state.copy(contracts = ContractState(it.id, DemoCatalogs.contracts(it.id))) }
        }
        compose.onNodeWithTag("invoice-contract").assertTextEquals("Договор", "По умолчанию").performClick()
        compose.onNodeWithTag("contract-item-demo-contract-demo-customer-1-1").performClick()
        compose.onNodeWithTag("invoice-contract").assertTextEquals("Договор", "Основной договор · учебный")
        compose.onNodeWithTag("invoice-bank").performScrollTo().performClick()
        compose.onNodeWithText("Учебный счёт").performClick()
        compose.onNodeWithTag("invoice-bank").assertTextEquals("Банковский счёт", "Учебный счёт")
        compose.onNodeWithText("Учебный покупатель", substring = false).performScrollTo().performClick()
        compose.waitForTag("catalog-item-demo-customer-2")
        compose.onNodeWithTag("catalog-item-demo-customer-2").performClick()
        compose.onNodeWithTag("invoice-contract").assertTextEquals("Договор", "По умолчанию").performClick()
        compose.onNodeWithTag("contract-item-demo-contract-demo-customer-1-1").assertDoesNotExist()
        compose.onNodeWithTag("contract-item-demo-contract-demo-customer-2-2").performClick()
        compose.onNodeWithText("Сохранить", substring = false).assertIsDisplayed().performClick()
        assertEquals("demo-contract-demo-customer-2-2", saved?.contract?.id)
        assertEquals("", saved?.accounting?.bank)
    }

    @Test fun leavingTheEditorAsksOnlyWhenSomethingChanged() {
        compose.setContent { Editor(existing = null) }
        compose.onNodeWithTag("editor-cancel").performClick()
        compose.runOnIdle { assertEquals(1, cancelled) }
        compose.onNodeWithTag("order-serial-number").performTextInput("288 AR")
        compose.onNodeWithTag("editor-cancel").performClick()
        compose.onNodeWithText("Остаться").performClick()
        compose.runOnIdle { assertEquals(1, cancelled) }
        compose.onNodeWithTag("editor-cancel").performClick()
        compose.onNodeWithTag("editor-discard").performClick()
        compose.runOnIdle { assertEquals(2, cancelled) }
    }

    @Test fun enteredDataSurviveRecreationOfTheScreen() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Editor(order) }
        compose.onNodeWithTag("order-serial-number").performTextInput("288 AR")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("editor-cancel").performClick()
        compose.onNodeWithText("Остаться").performClick()
        compose.onNodeWithText("Сохранить").performClick()
        assertEquals("288 AR", saved?.serialNumber)
        assertEquals(order.id, saved?.id)
    }

    @Test fun calendarChangesTheDateButNotItsStoredFormat() {
        compose.setContent { Editor(order) }
        compose.onNodeWithTag("invoice-date").performScrollTo().assertTextEquals("Дата", "28.12.2026").performClick()
        compose.onNodeWithText("15 декабря 2026", substring = true).performClick()
        compose.onNodeWithText("Готово").performClick()
        compose.onNodeWithTag("invoice-date").assertTextEquals("Дата", "15.12.2026")
        compose.onNodeWithText("Сохранить").performClick()
        assertEquals("2026-12-15T00:00:00", saved?.date)
    }
}
