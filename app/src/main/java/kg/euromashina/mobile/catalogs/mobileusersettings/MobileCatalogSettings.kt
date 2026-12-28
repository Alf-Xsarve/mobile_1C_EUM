package kg.euromashina.mobile.catalogs.mobileusersettings

import kg.euromashina.mobile.catalogs.EMPTY_REF
import kg.euromashina.mobile.common.exchange.MobileSettingsException
import kg.euromashina.mobile.common.exchange.ODataClient
import org.json.JSONObject

private const val SCHEMA_VERSION = 3
private const val OUTDATED_EXTENSION = "Обновите расширение мобильных настроек до версии 4.1.0"

/** Invoice fields the user may choose in the app. Hidden ones are filled in by 1C when the work order is closed. */
data class InvoiceFields(
    val contract: Boolean = false,
    val warehouse: Boolean = false,
    val bank: Boolean = false,
    val organization: String = "",
)

/** Folders allowed for the current user. The items in them are read through OData. */
data class MobileCatalogSettings(
    val settingsId: String,
    val productGroups: Set<String>,
    val customerGroups: Set<String>,
    val invoiceFields: InvoiceFields = InvoiceFields(),
) {
    companion object {
        fun parse(body: String): MobileCatalogSettings {
            val json = JSONObject(body)
            require(json.getInt("schemaVersion") == SCHEMA_VERSION) { OUTDATED_EXTENSION }
            val fields = requireNotNull(json.optJSONObject("invoiceFields")) { OUTDATED_EXTENSION }
            return MobileCatalogSettings(
                settingsId = reference(json.getString("settingsId")),
                productGroups = groups(json, "productGroups"),
                customerGroups = groups(json, "customerGroups"),
                invoiceFields = InvoiceFields(
                    contract = fields.getBoolean("contract"),
                    warehouse = fields.getBoolean("warehouse"),
                    bank = fields.getBoolean("bank"),
                    organization = fields.optString("organization").takeIf { it.isNotBlank() }?.let(::reference).orEmpty(),
                ),
            )
        }

        private fun reference(value: String): String = value.lowercase().also {
            require(ODataClient.GUID.matches(it) && it != EMPTY_REF) { "Некорректная ссылка в мобильных настройках 1С" }
        }

        private fun groups(json: JSONObject, name: String): Set<String> {
            val rows = json.getJSONArray(name)
            require(rows.length() <= ODataClient.MAX_ROWS) { "Слишком много папок в мобильных настройках" }
            return (0 until rows.length()).map { reference(rows.getString(it)) }.toSet()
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
