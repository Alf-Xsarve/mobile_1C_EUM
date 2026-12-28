package kg.euromashina.mobile.catalogs.nomenclature

import kg.euromashina.mobile.catalogs.CatalogItem
import org.junit.Assert.assertEquals
import org.junit.Test

class NomenclatureCatalogTest {
    @Test fun pickersSeparateServicesAndKeepOnlyNecessaryAncestors() {
        val entries = listOf(
            CatalogItem("group", "Группа", isFolder = true),
            CatalogItem("other", "Детали", isFolder = true),
            CatalogItem("service", "Замена фильтра", parentId = "group", attributesJson = """{"Услуга":true}"""),
            CatalogItem("product", "Фильтр", parentId = "other"),
        )
        assertEquals(listOf("group", "service"), invoiceCatalog(entries, services = true).map { it.id })
        assertEquals(listOf("other", "product"), invoiceCatalog(entries, services = false).map { it.id })
    }
}
