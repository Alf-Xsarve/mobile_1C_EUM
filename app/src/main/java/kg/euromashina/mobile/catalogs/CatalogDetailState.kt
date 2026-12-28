package kg.euromashina.mobile.catalogs

data class CatalogDetailState(
    val kind: CatalogKind,
    val item: CatalogItem,
    val fields: List<DetailField> = emptyList(),
    val loading: Boolean = true,
    val cached: Boolean = true,
    val updatedAt: Long = 0,
    val error: String? = null,
    val issues: List<String> = emptyList(),
    val groupName: String = "",
)
