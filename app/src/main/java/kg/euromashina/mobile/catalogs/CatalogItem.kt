package kg.euromashina.mobile.catalogs

import org.json.JSONObject

const val EMPTY_REF = "00000000-0000-0000-0000-000000000000"

/** Local attribute, hidden in item cards because of the @ sign. */
const val GRANTED_BY = "@settingsGroup"

enum class CatalogKind(val entity: String, val title: String, val singular: String) {
    PRODUCTS("Catalog_Номенклатура", "Номенклатура", "Товар"),
    CUSTOMERS("Catalog_Контрагенты", "Контрагенты", "Контрагент"),
}

data class CatalogItem(
    val id: String,
    val name: String,
    val code: String = "",
    val parentId: String = "",
    val isFolder: Boolean = false,
    val attributesJson: String = "{}",
) {
    fun attribute(name: String): String = runCatching {
        JSONObject(attributesJson).optString(name).takeUnless { it == "null" }.orEmpty()
    }.getOrDefault("")

    /** Folder selected in 1C settings that granted this item; the item itself may lie in a nested folder. */
    val group: String get() = attribute(GRANTED_BY).ifBlank { attribute("Parent_Key") }.lowercase()

    val isService: Boolean get() = attribute("Услуга").equals("true", ignoreCase = true)

    val subtitle: String get() = listOfNotNull(
        attribute("Артикул").takeIf { it.isNotBlank() }?.let { "Арт. $it" },
        attribute("ИНН").takeIf { it.isNotBlank() }?.let { "ИНН $it" },
        code.takeIf { it.isNotBlank() }?.let { "Код $it" },
    ).joinToString(" · ")

    companion object {
        fun fromOData(row: JSONObject): CatalogItem = CatalogItem(
            id = row.getString("Ref_Key"),
            name = row.optString("Description").ifBlank { row.optString("Code", "Без названия") },
            code = row.optString("Code"),
            parentId = row.optString("Parent_Key").takeUnless { it == EMPTY_REF || it == "null" }.orEmpty(),
            isFolder = row.optBoolean("IsFolder"),
            attributesJson = row.toString(),
        )
    }
}
