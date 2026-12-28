package kg.euromashina.mobile.catalogs

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import kg.euromashina.mobile.MainActivity
import kg.euromashina.mobile.openDemo
import kg.euromashina.mobile.savePicture
import kg.euromashina.mobile.waitForTag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The catalogs and their loading page in the running app, on demo data. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CatalogFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun browseFoldersSearchAllGroupsAndOpenRichCard() {
        compose.openDemo()
        compose.onNodeWithText("Справочники").performClick()
        compose.waitForTag("catalog-item-demo-scope")
        compose.onNodeWithTag("catalog-item-demo-scope").performClick()
        compose.waitForTag("catalog-item-demo-parts")
        compose.onNodeWithTag("catalog-item-demo-parts").performClick()
        compose.waitForTag("catalog-item-demo-filters")
        compose.savePicture("catalog-folders.png")
        compose.onNodeWithTag("catalog-item-demo-filters").performClick()
        compose.waitForTag("catalog-item-demo-product-1")
        compose.onNodeWithText("Заказы", substring = false).performClick()
        compose.onNodeWithText("Справочники", substring = false).performClick()
        compose.waitForTag("catalog-item-demo-product-1")
        compose.onNodeWithTag("catalog-root").assertDoesNotExist()
        compose.onNodeWithTag("catalog-path").performClick()
        compose.onNodeWithTag("catalog-root").performClick()
        compose.waitForTag("catalog-item-demo-scope")
        compose.onNodeWithTag("catalog-search").performTextReplacement("FILTER-001")
        compose.waitForTag("catalog-item-demo-product-1")
        compose.onNodeWithTag("catalog-info-demo-product-1").performClick()
        compose.waitForTag("catalog-detail")
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Артикул").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Карточка товара").assertIsDisplayed()
        compose.savePicture("catalog-card.png", dialog = true)
        compose.onNodeWithTag("catalog-detail-close").performClick()
        compose.onNodeWithTag("catalog-item-demo-product-1").assertIsDisplayed()
    }

    @Test fun loadingIsASeparatePageAndListsHaveNoDownloadControls() {
        compose.openDemo()
        compose.onNodeWithText("Загрузка", substring = false).performClick()
        compose.onNodeWithText("Загрузка данных").assertIsDisplayed()
        compose.onNodeWithTag("catalog-sync").assertIsNotEnabled()
        compose.savePicture("catalog-loading.png")
        compose.onNodeWithTag("open-catalogs").performClick()
        compose.waitForTag("catalog-item-demo-scope")
        compose.onNodeWithTag("catalog-sync").assertDoesNotExist()
        compose.onNodeWithText("Последняя успешная загрузка:", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("catalog-search").assertIsDisplayed()
    }
}
