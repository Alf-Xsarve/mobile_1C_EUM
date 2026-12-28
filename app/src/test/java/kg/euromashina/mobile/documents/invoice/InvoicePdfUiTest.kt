package kg.euromashina.mobile.documents.invoice

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.io.File
import kg.euromashina.mobile.common.theme.EuroTheme
import kg.euromashina.mobile.savePicture
import kg.euromashina.mobile.waitFor
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InvoicePdfUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun invoiceScreen() {
        // Robolectric cannot draw a PDF, so the picture shows the screen with a file that did not open.
        val pdf = InvoicePdf("order", "EM-77", File(compose.activity.cacheDir, "missing.pdf"))
        compose.setContent { EuroTheme { InvoicePdfDialog(pdf, busy = false, onRefresh = {}, onDismiss = {}) } }
        compose.waitFor(hasText("Не удалось показать PDF", substring = true))
        compose.onNodeWithTag("invoice-print").assertIsDisplayed()
        compose.savePicture("invoice-pdf.png", dialog = true)
    }
}
