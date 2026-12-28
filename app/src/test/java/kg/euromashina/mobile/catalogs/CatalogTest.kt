package kg.euromashina.mobile.catalogs

import java.net.URLDecoder
import kg.euromashina.mobile.common.exchange.ODataSchema
import kg.euromashina.mobile.metadataFixture
import kg.euromashina.mobile.rowsResponse
import kg.euromashina.mobile.testClient
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CatalogTest {
    @Test fun rootContainsFoldersAndUnfiledItemsAndChildrenStayInTheirFolder() {
        val index = CatalogIndex(listOf(CatalogItem("a", "Альфа"), CatalogItem("folder", "Ящик", isFolder = true),
            CatalogItem("child", "Вложенный товар", parentId = "folder")))
        assertEquals(listOf("folder", "a"), index.page().items.map { it.id })
        assertEquals(listOf("child"), index.page("folder").items.map { it.id })
        assertEquals(listOf("folder"), index.path("folder").map { it.id })
    }

    @Test fun globalSearchIncludesUnshownPagesNestedGroupsArticlesAndTaxIds() {
        val rows = (1..120).map { CatalogItem("p$it", "Товар $it") } +
            CatalogItem("folder", "Запчасти", isFolder = true) +
            CatalogItem("nested", "Особый фильтр", parentId = "folder", attributesJson = """{"Артикул":"ZX-987"}""") +
            CatalogItem("buyer", "Клиент", attributesJson = """{"ИНН":"123456789"}""")
        val index = CatalogIndex(rows)
        assertEquals(50, index.page().items.size)
        assertTrue(index.page().total > 50)
        assertEquals(listOf("nested"), index.page(query = "ФИЛЬТР ZX-987").items.map { it.id })
        assertEquals(listOf("buyer"), index.page(query = "123456789").items.map { it.id })
        assertEquals(listOf("p120"), index.page(query = "Товар 120").items.map { it.id })
    }

    @Test fun unavailableParentsAndCyclesDoNotHideRowsOrLoopForever() {
        val index = CatalogIndex(listOf(CatalogItem("lost", "Недоступная группа", parentId = "missing"),
            CatalogItem("a", "Папка A", parentId = "b", isFolder = true),
            CatalogItem("b", "Папка B", parentId = "a", isFolder = true)))
        assertEquals(setOf("a", "lost"), index.page().items.map { it.id }.toSet())
        assertEquals(listOf("a", "b"), index.path("b").map { it.id })
    }

    @Test fun catalogDownloadKeepsFoldersAndOnlySelectsPublishedSummaryFields() {
        var requested = ""
        val fields = setOf("Ref_Key", "Description", "Code", "Parent_Key", "IsFolder", "DeletionMark", "Артикул")
        val folder = JSONObject().put("Ref_Key", "folder").put("Description", "Группа").put("Code", "F")
            .put("Parent_Key", EMPTY_REF).put("IsFolder", true)
        val product = JSONObject().put("Ref_Key", "p").put("Description", "Товар").put("Code", "P")
            .put("Parent_Key", "folder").put("IsFolder", false).put("Артикул", "A-1")
        val client = testClient { uri, _, _ ->
            requested = URLDecoder.decode(uri.rawQuery, "UTF-8")
            rowsResponse(folder, product)
        }
        val rows = client.catalog(CatalogKind.PRODUCTS.entity, ODataSchema(mapOf(CatalogKind.PRODUCTS.entity to fields)))
        assertTrue(rows.first().isFolder)
        assertEquals("", rows.first().parentId)
        assertEquals("folder", rows.last().parentId)
        assertEquals("A-1", rows.last().attribute("Артикул"))
        assertTrue(requested.contains("DeletionMark eq false"))
        assertFalse(requested.contains("IsFolder eq false"))
        assertTrue(requested.contains("IsFolder desc,Description,Ref_Key"))
        assertFalse(requested.contains("НаименованиеПолное"))
    }

    @Test fun serviceFlagIsRequestedAndKept() {
        var query = ""
        val service = JSONObject().put("Ref_Key", "service").put("Description", "Ремонт").put("Code", "001").put("Услуга", true)
        val client = testClient { uri, _, _ ->
            query = URLDecoder.decode(uri.rawQuery, "UTF-8")
            rowsResponse(service)
        }
        assertTrue(client.catalog(CatalogKind.PRODUCTS.entity, ODataSchema.parse(metadataFixture())).single().isService)
        assertTrue(query.substringAfter("\$select=").substringBefore("&").split(",").contains("Услуга"))
    }
}
