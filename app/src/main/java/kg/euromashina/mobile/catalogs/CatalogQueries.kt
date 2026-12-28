package kg.euromashina.mobile.catalogs

import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.common.exchange.ODataSchema

const val ORGANIZATIONS_ENTITY = "Catalog_Организации"
const val WAREHOUSES_ENTITY = "Catalog_Склады"
const val BANK_ACCOUNTS_ENTITY = "Catalog_БанковскиеСчета"
const val CURRENCIES_ENTITY = "Catalog_Валюты"

/** Code of the som in 1C. Invoices are issued only in it. */
const val KGS_CODE = "417"

/** Small catalogs that are loaded whole for the invoice fields. */
val EXCHANGE_CATALOGS = listOf(ORGANIZATIONS_ENTITY, WAREHOUSES_ENTITY, BANK_ACCOUNTS_ENTITY, CURRENCIES_ENTITY)

private const val BATCH_SIZE = 20

private val CATALOG_FIELDS = listOf(
    "Ref_Key", "Description", "Code", "Parent_Key", "IsFolder", "Артикул", "ИНН", "НаименованиеПолное", "КодПоОКПО", "Услуга",
    "Owner_Key", "НомерДоговора", "ДатаДоговора", "Организация_Key", "ТипЦен_Key",
    "СтавкаНДС_Key", "СтавкаНСПТовары_Key", "СтавкаНСПУслуги_Key", "СуммаВключаетНалоги",
)

private val GROUP_ITEM_FIELDS = listOf(
    "Ref_Key", "Description", "Code", "Parent_Key", "IsFolder", "DeletionMark",
    "Артикул", "ИНН", "НаименованиеПолное", "КодПоОКПО", "Услуга",
)

private val REFERENCE_FIELDS = listOf(
    "Ref_Key", "Description", "Code", "IsFolder", "DeletionMark",
    "Owner", "Owner_Type", "Owner_Key", "PredefinedDataName", "ВалютаЦены_Key", "ЦенаВключаетНалоги",
)

/** Items and folders of one catalog, without those marked for deletion. */
fun ODataClient.catalog(
    entity: String,
    schema: ODataSchema,
    extraFilter: String = "",
    onProgress: (Int) -> Unit = {},
): List<CatalogItem> {
    val fields = schema.fields[entity] ?: error("В OData не опубликован $entity")
    require(fields.containsAll(listOf("Ref_Key", "Description", "Code"))) { "Не подтверждены поля справочника $entity" }
    val filter = buildList {
        if (extraFilter.isNotBlank()) add("($extraFilter)")
        if ("DeletionMark" in fields) add("DeletionMark eq false")
    }.joinToString(" and ")
    val result = linkedMapOf<String, CatalogItem>()
    readPages(entity, title = "справочника", parameters = { skip ->
        buildMap {
            put("\$format", "json")
            put("\$select", CATALOG_FIELDS.filter { it in fields }.joinToString(","))
            put("\$orderby", if ("IsFolder" in fields) "IsFolder desc,Description,Ref_Key" else "Description,Ref_Key")
            put("\$top", "${ODataClient.PAGE_SIZE}")
            put("\$skip", "$skip")
            if (filter.isNotEmpty()) put("\$filter", filter)
        }
    }) { rows ->
        rows.map(CatalogItem::fromOData).associateByTo(result) { it.id }
        onProgress(result.size)
        check(result.size <= ODataClient.MAX_ROWS) { "Справочник слишком большой для первой версии приложения" }
    }
    return result.values.toList()
}

/** Items of the allowed folders and of all folders nested in them. */
fun ODataClient.groupItems(
    entity: String,
    groups: Set<String>,
    schema: ODataSchema,
    onProgress: (Int) -> Unit = {},
): List<CatalogItem> {
    require(entity in setOf(CatalogKind.PRODUCTS.entity, CatalogKind.CUSTOMERS.entity))
    require(groups.size <= ODataClient.MAX_ROWS && groups.all { ODataClient.GUID.matches(it) && it != EMPTY_REF })
    val fields = groupItemFields(entity, schema)
    val select = GROUP_ITEM_FIELDS.filter { it in fields }
    val undeleted = if ("DeletionMark" in fields) " and DeletionMark eq false" else ""
    val result = linkedMapOf<String, CatalogItem>()
    // Folder to the selected folder that granted it; also protects from cycles.
    val granted = groups.map { it.lowercase() }.associateWithTo(mutableMapOf()) { it }
    var pending = granted.keys.toList()
    while (pending.isNotEmpty()) {
        val nested = mutableListOf<String>()
        for (batch in pending.chunked(BATCH_SIZE)) {
            val filter = batch.joinToString(" or ", "(", ")") { "Parent_Key eq guid'$it'" } + undeleted
            for (row in pagedRows(entity, select, filter, "Description,Ref_Key")) {
                val item = CatalogItem.fromOData(row)
                val id = item.id.lowercase()
                val parent = item.parentId.lowercase()
                check(parent in batch) { "1С вернула элемент вне выбранных папок" }
                val group = granted.getValue(parent)
                if (item.attribute("DeletionMark").equals("true", ignoreCase = true)) continue
                if (!item.isFolder) {
                    // The list is flat; the selected folder is kept so that a revoked one can be pruned from the cache.
                    result[id] = item.copy(parentId = "", attributesJson = row.put(GRANTED_BY, group).toString())
                } else if (id !in granted) {
                    granted[id] = group
                    nested += id
                }
            }
            check(result.size <= ODataClient.MAX_ROWS && granted.size <= ODataClient.MAX_ROWS) {
                "Слишком много элементов в выбранных папках"
            }
            onProgress(result.size)
        }
        pending = nested
    }
    return result.values.toList()
}

private fun groupItemFields(entity: String, schema: ODataSchema): Set<String> {
    val fields = schema.fields[entity] ?: error("В OData не опубликован $entity")
    require(fields.containsAll(listOf("Ref_Key", "Description", "Parent_Key", "IsFolder"))) {
        "Опубликуйте Parent_Key и IsFolder для $entity: по ним загружаются элементы выбранных папок"
    }
    require(entity != CatalogKind.PRODUCTS.entity || "Услуга" in fields) {
        "Опубликуйте признак Услуга номенклатуры для разделения деталей и работ"
    }
    return fields
}

fun ODataClient.references(entity: String, schema: ODataSchema = metadata()): List<CatalogItem> {
    require(entity in EXCHANGE_CATALOGS && entity in schema.fields) { "В OData не опубликован $entity" }
    val fields = schema.fields.getValue(entity)
    val filter = if ("DeletionMark" in fields) "DeletionMark eq false" else ""
    return pagedRows(entity, REFERENCE_FIELDS.filter { it in fields }, filter, "Description,Ref_Key")
        .map(CatalogItem::fromOData)
        .filter { !it.isFolder }
}
