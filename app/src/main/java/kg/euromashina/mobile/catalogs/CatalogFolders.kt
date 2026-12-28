package kg.euromashina.mobile.catalogs

fun folderCatalog(entries: List<CatalogItem>, folderName: String): List<CatalogItem> {
    val children = entries.groupBy { it.parentId }
    val queue = java.util.ArrayDeque<String>()
    entries.filter { it.isFolder && it.name.trim().equals(folderName, ignoreCase = true) }.forEach { queue.add(it.id) }
    val included = mutableSetOf<String>()
    while (queue.isNotEmpty()) {
        val id = queue.removeFirst()
        if (!included.add(id)) continue
        children[id].orEmpty().forEach { queue.add(it.id) }
    }
    return entries.filter { it.id in included }.map { if (it.parentId !in included) it.copy(parentId = "") else it }
}
