package kg.euromashina.mobile.documents.workorder

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import kg.euromashina.mobile.MainActivity
import kg.euromashina.mobile.openDemo
import kg.euromashina.mobile.savePicture
import kg.euromashina.mobile.waitFor
import kg.euromashina.mobile.waitForTag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Creating a work order in the running app, on demo data. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WorkOrderFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun createOrderUsingFolderPickerAndSelectionFromCard() {
        compose.openDemo()
        compose.onNodeWithText("Создать заказ-наряд").performClick()
        for (tag in listOf("invoice-contract", "invoice-warehouse", "invoice-bank")) {
            compose.onNodeWithTag(tag).assertDoesNotExist()
        }
        compose.onNodeWithText("НДС", substring = true).assertDoesNotExist()
        compose.onNodeWithText("НСП", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Выбрать контрагента").performScrollTo()
        compose.onNodeWithText("Выбрать контрагента").performClick()
        compose.waitForTag("catalog-item-demo-buyers")
        compose.onNodeWithTag("catalog-item-demo-buyers").performClick()
        compose.waitForTag("catalog-item-demo-customer-1")
        compose.onNodeWithText("Выбор контрагента").assertIsDisplayed()
        compose.onNodeWithTag("catalog-info-demo-customer-1").performClick()
        compose.waitForTag("catalog-detail")
        compose.waitFor(hasTestTag("catalog-detail-pick") and isEnabled())
        compose.onNodeWithTag("catalog-detail-pick").performClick()
        compose.onNodeWithTag("order-serial-number").performTextReplacement("288 AR")
        compose.onNodeWithTag("invoice-repair").performTextReplacement("Диагностика и ремонт трансмиссии Allison")
        compose.onNodeWithText("Добавить деталь").performScrollTo().performClick()
        compose.waitForTag("catalog-search")
        compose.onNodeWithTag("catalog-search").performTextReplacement("FILTER-001")
        compose.waitForTag("catalog-item-demo-product-1")
        compose.onNodeWithTag("catalog-item-demo-product-1").performClick()
        compose.waitForTag("invoice-line-price")
        compose.onNodeWithTag("invoice-line-price").performTextReplacement("100.25")
        compose.onNodeWithText("Сумма: 100,25\u00A0сом").assertIsDisplayed()
        compose.savePicture("invoice-line.png")
        compose.onNodeWithText("Добавить", substring = false).performClick()
        compose.onNodeWithText("Добавить услугу").performScrollTo().performClick()
        compose.waitForTag("catalog-item-demo-scope")
        compose.onNodeWithTag("catalog-item-demo-scope").performClick()
        compose.waitForTag("catalog-item-demo-service-1")
        compose.onNodeWithTag("catalog-item-demo-parts").assertDoesNotExist()
        compose.onNodeWithText("Выбор услуги").assertIsDisplayed()
        compose.onNodeWithTag("catalog-item-demo-service-1").performClick()
        compose.waitForTag("invoice-line-price")
        compose.onNodeWithText("Работа по часам").assertDoesNotExist()
        compose.onNodeWithTag("invoice-work").assertDoesNotExist()
        compose.onNodeWithTag("invoice-line-quantity").performTextReplacement("2")
        compose.onNodeWithTag("invoice-line-price").performTextReplacement("250")
        compose.savePicture("invoice-work.png")
        compose.onNodeWithText("Добавить", substring = false).performClick()
        compose.onNodeWithText("Услуги", substring = false).performScrollTo()
        compose.onNodeWithText("НДС", substring = true).assertDoesNotExist()
        compose.onNodeWithText("НСП", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("order-total").assertIsDisplayed().assertTextEquals("600,25\u00A0сом")
        compose.savePicture("invoice-sections.png")
        compose.onNodeWithTag("invoice-date").performScrollTo()
        compose.savePicture("order-editor.png")
        compose.onNodeWithTag("invoice-date").performClick()
        compose.onNodeWithText("Готово").assertIsDisplayed()
        compose.savePicture("order-date.png", dialog = true)
        compose.onNodeWithText("Отмена").performClick()
        compose.onNodeWithText("Сохранить").assertIsDisplayed().performClick()
        compose.waitFor(hasText("Заказ-наряды"))
        compose.onNodeWithText("Учебный покупатель").assertIsDisplayed()
        compose.onNodeWithText("600,25\u00A0сом").assertIsDisplayed()
        compose.savePicture("orders-list.png")
        compose.onNodeWithText("Учебный покупатель").performClick()
        compose.onNodeWithText("Договор", substring = true).assertDoesNotExist()
        compose.savePicture("work-order-card.png", dialog = true)
        compose.onNodeWithText("Детали для ремонта").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Услуги", substring = false).assertIsDisplayed()
        compose.onNodeWithTag("order-close").assertIsDisplayed().assertIsNotEnabled()
    }
}
