package kg.euromashina.mobile.catalogs

import org.json.JSONArray
import org.json.JSONObject

private fun attributes(vararg values: Pair<String, Any>): String =
    JSONObject().apply { values.forEach { (name, value) -> put(name, value) } }.toString()

/** Data of the demo mode. Nothing here is ever sent to 1C. */
object DemoCatalogs {
    val products: List<CatalogItem> get() = listOf(
        CatalogItem("demo-scope", "Услуга покупка", isFolder = true),
        CatalogItem(
            "demo-service-1", "Замена масляного фильтра · учебная", "SERVICE-001", parentId = "demo-scope",
            attributesJson = attributes("Услуга" to true),
        ),
        CatalogItem("demo-parts", "Запчасти · учебные", parentId = "demo-scope", isFolder = true),
        CatalogItem("demo-filters", "Фильтры", parentId = "demo-parts", isFolder = true),
        CatalogItem(
            "demo-product-1", "Масляный фильтр · учебный", "DEMO-001", parentId = "demo-filters",
            attributesJson = attributes(
                "Артикул" to "FILTER-001",
                "НаименованиеПолное" to "Масляный фильтр для учебного автомобиля",
                "ЕдиницаИзмерения" to "шт.",
                "Комментарий" to "Учебный товар; в 1С не отправляется",
            ),
        ),
        CatalogItem(
            "demo-product-2", "Тормозные колодки · учебные", "DEMO-002", parentId = "demo-parts",
            attributesJson = attributes("Артикул" to "BRAKE-002", "ЕдиницаИзмерения" to "комплект"),
        ),
        CatalogItem(
            "demo-product-3", "Моторное масло · учебное", "DEMO-003", parentId = "demo-scope",
            attributesJson = attributes("Артикул" to "OIL-003", "ЕдиницаИзмерения" to "л"),
        ),
    )

    val customers: List<CatalogItem> get() = listOf(
        CatalogItem("demo-buyer-group-v7", "Учебная группа", parentId = "demo-buyers", isFolder = true),
        CatalogItem("demo-buyers", "Покупатели", isFolder = true),
        CatalogItem(
            "demo-customer-1", "Учебный покупатель", "DEMO-001", parentId = "demo-buyers",
            attributesJson = attributes(
                "ИНН" to "DEMO-123",
                "НаименованиеПолное" to "Учебный покупатель для проверки приложения",
                "Комментарий" to "Демонстрационная карточка",
                "КонтактнаяИнформация" to
                    JSONArray().put(JSONObject().put("Вид", "Телефон").put("Представление", "Учебный контакт")),
            ),
        ),
        CatalogItem("demo-customer-2", "Второй учебный покупатель", "DEMO-002", parentId = "demo-buyers"),
    )

    fun contracts(customerId: String): List<CatalogItem> {
        val common = arrayOf<Pair<String, Any>>(
            "Owner_Key" to customerId,
            "Организация_Key" to "demo-org",
            "ТипЦен_Key" to "demo-price",
        )
        return listOf(
            CatalogItem(
                "demo-contract-$customerId-1", "Основной договор · учебный", "01",
                attributesJson = attributes(*common, "НомерДоговора" to "01", "ДатаДоговора" to "2026-01-01T00:00:00"),
            ),
            CatalogItem(
                "demo-contract-$customerId-2", "Разовый ремонт · учебный", "02",
                attributesJson = attributes(*common, "НомерДоговора" to "02"),
            ),
        )
    }

    val references: Map<String, List<CatalogItem>> get() = mapOf(
        ORGANIZATIONS_ENTITY to listOf(CatalogItem("demo-org", "Учебная организация")),
        WAREHOUSES_ENTITY to listOf(CatalogItem("demo-store", "Учебный склад")),
        BANK_ACCOUNTS_ENTITY to listOf(
            CatalogItem(
                "demo-bank", "Учебный счёт",
                attributesJson = attributes("Owner" to "demo-org", "Owner_Type" to "StandardODATA.$ORGANIZATIONS_ENTITY"),
            ),
        ),
        CURRENCIES_ENTITY to listOf(CatalogItem("demo-kgs", "Сом", KGS_CODE)),
        "Catalog_ТипыЦенНоменклатуры" to listOf(CatalogItem("demo-price", "Учебная цена")),
        "Catalog_СтавкиНДС" to listOf(CatalogItem("demo-vat", "Без НДС")),
        "Catalog_СтавкиНСП" to listOf(CatalogItem("demo-tax", "Без НСП")),
    )
}
