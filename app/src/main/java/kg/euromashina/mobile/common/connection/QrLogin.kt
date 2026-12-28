package kg.euromashina.mobile.common.connection

import java.net.URI
import org.json.JSONException
import org.json.JSONObject

/** Login data scanned from a QR code. Lives in memory only; never log or store the scanned text. */
class QrLogin(val settings: ConnectionSettings, val password: String) {
    /** Shown to the user before the password is sent to a new server. */
    val server: String get() = URI(settings.url).let { it.authority + it.path.removeSuffix("/odata/standard.odata/") }
    override fun toString(): String = "QrLogin"

    companion object {
        private const val FORMAT = "QR-код не подходит для входа. Нужен код с адресом OData, логином и паролем"

        fun parse(text: String, allowDevelopmentHttp: Boolean = false): QrLogin {
            // The cause is dropped on purpose: a JSON error quotes the scanned text with the password.
            val json = try { JSONObject(text.trim().removePrefix("\uFEFF")) } catch (_: JSONException) { throw IllegalArgumentException(FORMAT) }
            val values = listOf("url", "login", "password").map { json.opt(it) as? String ?: throw IllegalArgumentException(FORMAT) }
            val url = try { URI(values[0].trim()); values[0] } catch (_: java.net.URISyntaxException) { throw IllegalArgumentException("Некорректный адрес OData в QR-коде") }
            val identity = AccountIdentity.create(ConnectionSettings(url, values[1]), allowDevelopmentHttp)
            return QrLogin(ConnectionSettings(identity.publication, identity.username), values[2])
        }
    }
}
