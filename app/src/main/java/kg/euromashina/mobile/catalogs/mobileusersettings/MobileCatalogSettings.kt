package kg.euromashina.mobile.catalogs.mobileusersettings

import androidx.compose.foundation.lazy.items
import kg.euromashina.mobile.catalogs.EMPTY_REF
import kg.euromashina.mobile.common.exchange.MobileSettingsException
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.documents.workorder.WorkOrder
import org.json.JSONObject

/** WorkOrder fields the user may choose in the app. Hidden ones are filled in by 1C when the work order is closed. */
data class InvoiceFields(val contract: Boolean = false, val warehouse: Boolean = false, val bank: Boolean = false, val organization: String = "")

/** Folders allowed for the current user. Their direct items are read through OData. */
data class MobileCatalogSettings(val settingsId: String, val productGroups: Set<String>, val customerGroups: Set<String>,
    val invoiceFields: InvoiceFields = InvoiceFields()) {
    companion object {
        fun parse(body: String): MobileCatalogSettings {
            val json = JSONObject(body)
            require(json.getInt("schemaVersion") == 3) { "Обновите расширение мобильных настроек до версии 4.1.0" }
            fun id(value: String): String = value.lowercase().also {
                require(ODataClient.GUID.matches(it) && it != EMPTY_REF) { "Некорректная ссылка в мобильных настройках 1С" }
            }
            fun groups(name: String): Set<String> {
                val rows = json.getJSONArray(name)
                require(rows.length() <= 100_000) { "Слишком много папок в мобильных настройках" }
                return (0 until rows.length()).map { id(rows.getString(it)) }.toSet()
            }
            val fields = requireNotNull(json.optJSONObject("invoiceFields")) { "Обновите расширение мобильных настроек до версии 4.1.0" }
            return MobileCatalogSettings(id(json.getString("settingsId")), groups("productGroups"), groups("customerGroups"),
                InvoiceFields(fields.getBoolean("contract"), fields.getBoolean("warehouse"), fields.getBoolean("bank"),
                    fields.optString("organization").takeIf { it.isNotBlank() }?.let(::id).orEmpty()))
        }
    }
}

/** Personal lists are resolved by 1C from the authenticated information-base user. */
fun ODataClient.mobileSettings(): MobileCatalogSettings {
    val anonymous = serviceStatusWithoutUser("settings")
    if (anonymous in 200..299) error("HTTP-сервис настроек разрешает вход без проверки пользователя. Проверьте публикацию 1С")
    if (anonymous != 401 && anonymous != 403) throw MobileSettingsException(anonymous)
    val response = service("settings")
    if (response.status !in 200..299) throw MobileSettingsException(response.status)
    return MobileCatalogSettings.parse(response.body)
}
