package kg.euromashina.mobile.catalogs

import java.net.URI
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.common.exchange.ODataSchema
import org.json.JSONObject

val EXCHANGE_CATALOGS = listOf("Catalog_Организации", "Catalog_Склады", "Catalog_БанковскиеСчета", "Catalog_Валюты")

fun ODataClient.catalog(entity: String, schema: ODataSchema, extraFilter: String = "", onProgress: (Int) -> Unit = {}): List<CatalogItem> {
    val fields = schema.fields[entity] ?: error("В OData не опубликован $entity")
    require(fields.containsAll(listOf("Ref_Key", "Description", "Code"))) { "Не подтверждены поля справочника $entity" }
    val filters = buildList {
        if (extraFilter.isNotBlank()) add("($extraFilter)")
        if ("DeletionMark" in fields) add("DeletionMark eq false")
    }
    val select = listOf("Ref_Key", "Description", "Code", "Parent_Key", "IsFolder", "Артикул", "ИНН", "НаименованиеПолное", "КодПоОКПО", "Услуга", "Owner_Key", "НомерДоговора", "ДатаДоговора", "Организация_Key", "ТипЦен_Key", "СтавкаНДС_Key", "СтавкаНСПТовары_Key", "СтавкаНСПУслуги_Key", "СуммаВключаетНалоги").filter { it in fields }
    val order = if ("IsFolder" in fields) "IsFolder desc,Description,Ref_Key" else "Description,Ref_Key"
    val result = linkedMapOf<String, CatalogItem>()
    var skip = 0
    var next: String? = null
    val visited = mutableSetOf<URI>()
    while (true) {
        val query = "\$format=json&\$select=${ODataClient.encode(select.joinToString(","))}&\$orderby=${ODataClient.encode(order)}&\$top=200&\$skip=$skip" +
            if (filters.isEmpty()) "" else "&\$filter=" + ODataClient.encode(filters.joinToString(" and "))
        val path = next ?: "${ODataClient.encode(entity)}?$query"
        check(visited.add(target(path))) { "Сервер повторяет страницу справочника" }
        val json = JSONObject(get(path))
        val rows = json.getJSONArray("value")
        for (index in 0 until rows.length()) {
            val row = rows.getJSONObject(index)
            val item = CatalogItem.fromOData(row)
            result[item.id] = item
        }
        onProgress(result.size)
        check(result.size <= 100_000) { "Справочник слишком большой для первой версии приложения" }
        next = listOf("odata.nextLink", "@odata.nextLink").firstNotNullOfOrNull { key ->
            if (json.isNull(key)) null else json.optString(key).takeIf { it.isNotBlank() }
        }
        if (next == null && rows.length() < 200) break
        skip += rows.length()
        check(skip <= 100_000) { "Превышен предел загрузки справочника" }
    }
    return result.values.toList()
}

/** Items of the allowed folders and of all folders nested in them. */
fun ODataClient.groupItems(entity: String, groups: Set<String>, schema: ODataSchema, onProgress: (Int) -> Unit = {}): List<CatalogItem> {
    require(entity in setOf(CatalogKind.PRODUCTS.entity, CatalogKind.CUSTOMERS.entity))
    require(groups.size <= 100_000 && groups.all { ODataClient.GUID.matches(it) && it != EMPTY_REF })
    val fields = schema.fields[entity] ?: error("В OData не опубликован $entity")
    require(fields.containsAll(listOf("Ref_Key", "Description", "Parent_Key", "IsFolder"))) { "Опубликуйте Parent_Key и IsFolder для $entity: по ним загружаются элементы выбранных папок" }
    if (entity == CatalogKind.PRODUCTS.entity) require("Услуга" in fields) { "Опубликуйте признак Услуга номенклатуры для разделения деталей и работ" }
    val select = listOf("Ref_Key", "Description", "Code", "Parent_Key", "IsFolder", "DeletionMark", "Артикул", "ИНН", "НаименованиеПолное", "КодПоОКПО", "Услуга").filter { it in fields }
    val result = linkedMapOf<String, CatalogItem>()
    // Folder to the selected folder that granted it; also protects from cycles.
    val granted = groups.map { it.lowercase() }.associateWithTo(mutableMapOf()) { it }
    var pending = granted.keys.toList()
    while (pending.isNotEmpty()) {
        val nested = mutableListOf<String>()
        for (batch in pending.chunked(20)) {
            val allowed = batch.toSet()
            val filter = batch.joinToString(" or ", "(", ")") { "Parent_Key eq guid'$it'" } + if ("DeletionMark" in fields) " and DeletionMark eq false" else ""
            for (raw in pagedRows(entity, select, filter, "Description,Ref_Key")) {
                val item = CatalogItem.fromOData(raw)
                val parent = item.parentId.lowercase()
                check(parent in allowed) { "1С вернула элемент вне выбранных папок" }
                if (item.attribute("DeletionMark").equals("true", true)) continue
                val id = item.id.lowercase()
                if (item.isFolder) {
                    if (id !in granted) { granted[id] = granted.getValue(parent); nested += id }
                } else {
                    // The list is flat; the selected folder is kept so that a revoked one can be pruned from the cache.
                    raw.put(GRANTED_BY, granted.getValue(parent))
                    result[id] = item.copy(parentId = "", attributesJson = raw.toString())
                }
            }
            check(result.size <= 100_000 && granted.size <= 100_000) { "Слишком много элементов в выбранных папках" }
            onProgress(result.size)
        }
        pending = nested
    }
    return result.values.toList()
}

fun ODataClient.folderTree(entity: String, folderName: String, schema: ODataSchema, onProgress: (Int) -> Unit = {}): List<CatalogItem> {
    require(schema.fields[entity].orEmpty().containsAll(listOf("Parent_Key", "IsFolder"))) {
        "Для загрузки покупателей опубликуйте Parent_Key и IsFolder контрагентов"
    }
    val roots = catalog(entity, schema, "IsFolder eq true and Description eq '${folderName.replace("'", "''")}'")
        .filter { it.isFolder && it.name.trim().equals(folderName, ignoreCase = true) }
    check(roots.isNotEmpty()) { "Папка «$folderName» не найдена или недоступна. Прежние справочники сохранены" }
    val result = roots.associateByTo(linkedMapOf()) { it.id }
    val visited = mutableSetOf<String>()
    var pending = roots.map { it.id }
    while (pending.isNotEmpty()) {
        val folders = pending.filter { visited.add(it) }
        pending = emptyList()
        folders.chunked(20).forEach { batch ->
            require(batch.all { ODataClient.GUID.matches(it) }) { "Некорректная ссылка на папку покупателей" }
            val filter = batch.joinToString(" or ") { "Parent_Key eq guid'$it'" }
            val rows = catalog(entity, schema, filter)
            check(rows.all { it.parentId in batch }) { "Сервер вернул контрагентов вне выбранной папки" }
            rows.forEach { result[it.id] = it }
            pending = pending + rows.filter { it.isFolder && it.id !in visited }.map { it.id }
            check(result.size <= 100_000) { "Слишком много покупателей" }
            onProgress(result.size)
        }
    }
    return folderCatalog(result.values.toList(), folderName)
}

fun ODataClient.references(entity: String, schema: ODataSchema = metadata()): List<CatalogItem> {
    require(entity in EXCHANGE_CATALOGS && entity in schema.fields) { "В OData не опубликован $entity" }
    val fields = schema.fields.getValue(entity)
    val select = listOf("Ref_Key","Description","Code","IsFolder","DeletionMark","Owner","Owner_Type","Owner_Key","PredefinedDataName","ВалютаЦены_Key","ЦенаВключаетНалоги").filter { it in fields }
    val rows = pagedRows(entity, select, if ("DeletionMark" in fields) "DeletionMark eq false" else "", "Description,Ref_Key")
    return rows.map(CatalogItem::fromOData).filter { !it.isFolder }
}
