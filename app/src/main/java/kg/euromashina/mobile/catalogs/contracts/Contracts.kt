package kg.euromashina.mobile.catalogs.contracts

import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.catalog
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.common.exchange.ODataSchema

const val CONTRACTS_ENTITY = "Catalog_ДоговорыКонтрагентов"

data class ContractState(
    val customerId: String = "",
    val items: List<CatalogItem> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val cached: Boolean = false,
    /** Organisation of the contract that 1C uses when the user has not chosen one. Blank when it is not known. */
    val organization: String = "",
)

fun ODataClient.contracts(customerId: String, schema: ODataSchema = metadata()): List<CatalogItem> {
    require(ODataClient.GUID.matches(customerId)) { "Некорректная ссылка на контрагента" }
    require("Owner_Key" in schema.fields[CONTRACTS_ENTITY].orEmpty()) {
        "Для выбора договора опубликуйте справочник договоров контрагентов и поле Owner_Key"
    }
    val rows = catalog(CONTRACTS_ENTITY, schema, "Owner_Key eq guid'$customerId'")
    check(rows.all { it.attribute("Owner_Key").equals(customerId, ignoreCase = true) }) {
        "Сервер вернул договор другого контрагента"
    }
    return rows.filter { !it.isFolder && !it.attribute("DeletionMark").equals("true", ignoreCase = true) }
}
