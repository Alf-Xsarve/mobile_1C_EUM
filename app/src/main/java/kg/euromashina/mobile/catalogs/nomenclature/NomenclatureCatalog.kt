package kg.euromashina.mobile.catalogs.nomenclature

import kg.euromashina.mobile.catalogs.CatalogItem

/** Keep only matching entries and their ancestors, so service selection has no empty goods groups. */
fun invoiceCatalog(entries: List<CatalogItem>, services: Boolean): List<CatalogItem> {
    val byId = entries.associateBy { it.id }
    val keep = mutableSetOf<String>()
    entries.filter { !it.isFolder && it.isService == services }.forEach { item ->
        keep += item.id
        var parent = item.parentId
        val visited = mutableSetOf<String>()
        while (parent.isNotBlank() && visited.add(parent)) {
            val folder = byId[parent]?.takeIf { it.isFolder } ?: break
            keep += folder.id
            parent = folder.parentId
        }
    }
    return entries.filter { it.id in keep }
}
