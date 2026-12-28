package kg.euromashina.mobile.catalogs

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kg.euromashina.mobile.waitFor
import kg.euromashina.mobile.waitForTag
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class CatalogPagingTest {
    @get:Rule val compose = createComposeRule()

    @Test fun showMoreAddsFiftyAndSearchFindsAnUnshownRow() {
        val entries = (1..120).map { CatalogItem("row-$it", "Товар ${it.toString().padStart(3, '0')}") }
        var selected: CatalogItem? = null
        compose.setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    CatalogBrowser(CatalogKind.PRODUCTS, entries, true, onOpen = { selected = it }, Modifier.fillMaxSize())
                }
            }
        }
        compose.waitFor(hasContentDescription("Показано 50 из 120"))
        compose.onNodeWithTag("catalog-list").performScrollToNode(hasTestTag("catalog-more"))
        compose.onNodeWithTag("catalog-more").performClick()
        compose.waitFor(hasContentDescription("Показано 100 из 120"))
        compose.onNodeWithTag("catalog-search").performTextReplacement("120")
        compose.waitForTag("catalog-item-row-120")
        compose.onNodeWithTag("catalog-item-row-120").performClick()
        compose.runOnIdle { assertEquals("row-120", selected?.id) }
    }
}
