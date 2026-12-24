package kg.euromashina.mobile.data

import org.json.JSONObject
import java.io.IOException

/** Folders allowed for the current user. Their direct items are read through OData. */
data class MobileCatalogSettings(val settingsId: String, val productGroups: Set<String>, val customerGroups: Set<String>) {
    companion object {
        fun parse(body: String): MobileCatalogSettings {
            val json = JSONObject(body)
            require(json.getInt("schemaVersion") == 3) { "Обновите расширение мобильных настроек до версии 4.0.0" }
            fun id(value: String): String = value.lowercase().also {
                require(ODataClient.GUID.matches(it) && it != EMPTY_REF) { "Некорректная ссылка в мобильных настройках 1С" }
            }
            fun groups(name: String): Set<String> {
                val rows = json.getJSONArray(name)
                require(rows.length() <= 100_000) { "Слишком много папок в мобильных настройках" }
                return (0 until rows.length()).map { id(rows.getString(it)) }.toSet()
            }
            return MobileCatalogSettings(id(json.getString("settingsId")), groups("productGroups"), groups("customerGroups"))
        }
    }
}

class MobileSettingsException(val status: Int) : IOException(when (status) {
    401 -> "1С отклонила учётные данные HTTP-сервиса настроек"
    403 -> "Доступ к мобильным настройкам запрещён. Проверьте пользователя, сохранение настроек и роль в 1С"
    404 -> "HTTP-сервис мобильных настроек не найден. Установите расширение 4.0.0 и опубликуйте его HTTP-сервис"
    in 300..399 -> "HTTP-сервис настроек перенаправляет запрос. Проверьте адрес публикации"
    else -> "Не удалось получить мобильные настройки: HTTP $status"
})
