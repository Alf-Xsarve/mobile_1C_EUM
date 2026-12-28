package kg.euromashina.mobile.catalogs

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import kg.euromashina.mobile.AppState
import kg.euromashina.mobile.AppViewModel
import kg.euromashina.mobile.WorkspaceScreen
import kg.euromashina.mobile.common.connection.AccountIdentity
import kg.euromashina.mobile.common.theme.EuroTheme
import kg.euromashina.mobile.savePicture
import kg.euromashina.mobile.waitFor
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A long list must leave most of the screen to its rows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CatalogDensityTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun productsUseMostOfTheScreen() = checkDensity(customers = false, "catalog-products-compact.png")

    @Test fun customersUseMostOfTheScreen() = checkDensity(customers = true, "catalog-customers-compact.png")

    private fun numbered(number: Int) = number.toString().padStart(3, '0')

    private val products = (1..120).map {
        CatalogItem("p$it", "Фильтр масляный, позиция ${numbered(it)}", "P-$it", attributesJson = """{"Артикул":"FILTER-$it"}""")
    }

    private val customers = (1..120).map {
        val taxId = "100000000${numbered(it)}"
        CatalogItem("c$it", "ОсОО «Автокомплект ${numbered(it)}»", "K-$it", attributesJson = """{"ИНН":"$taxId"}""")
    }

    private fun checkDensity(customers: Boolean, picture: String) {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val account = AccountIdentity("https://example.test/base", "Тестовый пользователь")
        val state = AppState(products = products, customers = this.customers, account = account)
        val model = AppViewModel(application)
        compose.setContent { EuroTheme { Surface(Modifier.fillMaxSize()) { WorkspaceScreen(state, model) } } }
        compose.onNodeWithText("Подключение", substring = false).assertDoesNotExist()
        compose.onNodeWithText("Справочники", substring = false).performClick()
        if (customers) compose.onNodeWithText("Контрагенты (120)").performClick()
        compose.waitFor(hasContentDescription("Показано 50 из 120"))
        val density = application.resources.displayMetrics.density
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val list = compose.onNodeWithTag("catalog-list").fetchSemanticsNode().boundsInRoot
        val search = compose.onNodeWithTag("catalog-search").fetchSemanticsNode().boundsInRoot
        assertTrue("List must occupy at least 70% of the screen", list.height / screen.height >= 0.70f)
        assertTrue("Search must remain compact", search.height / density <= 42f)
        val isRow = SemanticsMatcher("catalog rows") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("catalog-item-") == true
        }
        val readable = compose.onAllNodes(isRow).fetchSemanticsNodes().map { it.boundsInRoot }.count {
            it.height >= 48f * density && it.top >= list.top && it.bottom <= list.bottom
        }
        assertTrue("At least ten readable rows must fit, but only $readable do", readable >= 10)
        compose.savePicture(picture)
    }
}
