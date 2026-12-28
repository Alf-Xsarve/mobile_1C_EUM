package kg.euromashina.mobile.common.connection

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class QrLoginTest {
    private fun text(
        url: Any? = "https://example.test/EM/odata/standard.odata/",
        login: Any? = "Механик Тест",
        password: Any? = "п\"а;р:о\\ль",
    ): String = JSONObject().put("url", url).put("login", login).put("password", password).toString()

    @Test fun cyrillicLoginAndPasswordSurviveRealQrCode() {
        val size = 400
        val matrix = QRCodeWriter().encode(text(), BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8"))
        val pixels = IntArray(size * size) { if (matrix.get(it % size, it / size)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val picture = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(size, size, pixels)))
        val decoded = QRCodeReader().decode(picture, mapOf(DecodeHintType.CHARACTER_SET to "UTF-8")).text
        val qr = QrLogin.parse(decoded)
        assertEquals("https://example.test/EM/odata/standard.odata/", qr.settings.url)
        assertEquals("Механик Тест", qr.settings.username)
        assertEquals("п\"а;р:о\\ль", qr.password)
        assertEquals("example.test/EM", qr.server)
    }

    @Test fun shortAddressIsCompletedAndHttpNeedsDebugBuild() {
        assertEquals("https://example.test/EM/odata/standard.odata/", QrLogin.parse(text("https://example.test/EM")).settings.url)
        assertThrows(IllegalArgumentException::class.java) { QrLogin.parse(text("http://example.test/EM")) }
        assertEquals("http://example.test/EM/odata/standard.odata/", QrLogin.parse(text("http://example.test/EM"), true).settings.url)
    }

    @Test fun invalidCodesAreRejectedWithoutRevealingTheirContent() {
        val broken = listOf("https://example.test", "{\"password\":\"secret-value\"", "[]", "", text(password = null), text(url = null),
            text(login = ""), text(login = 5), text(url = "not a url secret-value"), text(url = "https://u:secret-value@example.test/EM"))
        for (value in broken) {
            val error = assertThrows(IllegalArgumentException::class.java) { QrLogin.parse(value, true) }
            assertFalse(error.toString().contains("secret-value"))
            assertNull(error.cause)
        }
        assertFalse(QrLogin.parse(text(password = "secret-value")).toString().contains("secret-value"))
    }
}
