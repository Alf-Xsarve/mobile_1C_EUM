package kg.euromashina.mobile.catalogs.mobileusersettings

import java.net.URLDecoder
import kg.euromashina.mobile.catalogs.CatalogKind
import kg.euromashina.mobile.catalogs.groupItems
import kg.euromashina.mobile.common.exchange.MobileSettingsException
import kg.euromashina.mobile.common.exchange.ODataResponse
import kg.euromashina.mobile.common.exchange.ODataSchema
import kg.euromashina.mobile.metadataFixture
import kg.euromashina.mobile.mobileSettingsJson
import kg.euromashina.mobile.rowsResponse
import kg.euromashina.mobile.testClient
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MobileCatalogSettingsTest {
    private val folder = "30000000-0000-0000-0000-000000000001"
    private val other = "30000000-0000-0000-0000-000000000002"
    private val products = CatalogKind.PRODUCTS.entity
    private val schema = ODataSchema.parse(metadataFixture())
    private val settings = mobileSettingsJson(productGroups = listOf(folder))

    private fun row(id: String, parent: String, folder: Boolean = false, service: Boolean = false) = JSONObject()
        .put("Ref_Key", id)
        .put("Parent_Key", parent)
        .put("IsFolder", folder)
        .put("Description", "Элемент")
        .put("Услуга", service)

    @Test fun serviceUsesSamePublicationAndSessionCredentials() {
        val calls = mutableListOf<Pair<String, String?>>()
        val client = testClient("https://example.test/nested/EM/") { uri, authorization, _ ->
            calls += uri.path to authorization
            if (authorization == null) ODataResponse(401, "") else ODataResponse(200, settings)
        }
        assertEquals(setOf(folder), client.mobileSettings().productGroups)
        assertTrue(calls.all { it.first == "/nested/EM/hs/mobile-settings/settings" })
        assertNull(calls.first().second)
        assertTrue(calls.last().second!!.startsWith("Basic "))
    }

    @Test fun unconfiguredOrUnpublishedServiceFailsWithoutCatalogFallback() {
        for (status in listOf(403, 404, 500, 302)) {
            var calls = 0
            val client = testClient { _, authorization, _ ->
                calls++
                ODataResponse(if (authorization == null) 401 else status, "")
            }
            assertEquals(status, assertThrows(MobileSettingsException::class.java) { client.mobileSettings() }.status)
            assertEquals(2, calls)
        }
    }

    @Test fun anonymousServiceAndOldSchemaAreRejected() {
        val client = testClient { _, _, _ -> ODataResponse(200, settings) }
        assertThrows(IllegalStateException::class.java) { client.mobileSettings() }
        assertThrows(IllegalArgumentException::class.java) {
            MobileCatalogSettings.parse(mobileSettingsJson(productGroups = listOf(folder), schemaVersion = 2))
        }
        assertThrows(IllegalArgumentException::class.java) {
            MobileCatalogSettings.parse(mobileSettingsJson(productGroups = listOf("invalid")))
        }
    }

    @Test fun onlyItemsOfSelectedGroupsAreRequestedAndServiceFlagSurvives() {
        val calls = mutableListOf<String>()
        val client = testClient { uri, _, _ ->
            calls += URLDecoder.decode(uri.rawQuery, "UTF-8")
            rowsResponse(row(other, parent = folder, service = true))
        }
        val item = client.groupItems(products, setOf(folder), schema).single()
        assertTrue(item.isService)
        assertEquals("", item.parentId)
        assertEquals(folder, item.group)
        assertTrue(calls.single().contains("(Parent_Key eq guid'$folder') and DeletionMark eq false"))
        assertFalse(calls.single().contains("ЦеныНоменклатуры"))
    }

    @Test fun itemOutsideSelectedGroupsIsRejectedAndEmptyPermissionsMakeNoRequest() {
        var calls = 0
        val client = testClient { _, _, _ ->
            calls++
            rowsResponse(row(folder, parent = other))
        }
        assertTrue(client.groupItems(products, emptySet(), schema).isEmpty())
        assertEquals(0, calls)
        assertThrows(IllegalStateException::class.java) { client.groupItems(products, setOf(folder), schema) }
    }

    @Test fun nestedGroupsAreFollowedOnceAndKeepTheSelectedGroup() {
        fun guid(number: Int) = "70000000-0000-0000-0000-%012d".format(number)
        // Folder 1 is selected -> 2 -> 3 -> back to 1; folder 4 is deleted.
        val children = mapOf(
            1 to listOf(
                row(guid(2), guid(1), folder = true),
                row(guid(4), guid(1), folder = true).put("DeletionMark", true),
                row(guid(11), guid(1)),
            ),
            2 to listOf(row(guid(3), guid(2), folder = true), row(guid(12), guid(2))),
            3 to listOf(row(guid(1), guid(3), folder = true), row(guid(13), guid(3))),
            4 to listOf(row(guid(14), guid(4))),
        )
        val calls = mutableListOf<String>()
        val client = testClient { uri, _, _ ->
            val query = URLDecoder.decode(uri.rawQuery, "UTF-8")
            calls += query
            rowsResponse(*children.filterKeys { query.contains("guid'${guid(it)}'") }.values.flatten().toTypedArray())
        }
        val items = client.groupItems(products, setOf(guid(1)), schema)
        assertEquals(setOf(guid(11), guid(12), guid(13)), items.map { it.id }.toSet())
        assertTrue(items.all { it.group == guid(1) && it.parentId.isEmpty() && !it.isFolder })
        assertEquals(guid(3), items.single { it.id == guid(13) }.attribute("Parent_Key"))
        assertEquals(3, calls.size)
    }

    @Test fun manyGroupsAreReadInBatchesAndLongFoldersInPages() {
        val groups = (1..21).map { "50000000-0000-0000-0000-%012d".format(it) }
        val calls = mutableListOf<String>()
        val client = testClient { uri, _, _ ->
            val query = URLDecoder.decode(uri.rawQuery, "UTF-8")
            calls += query
            val secondBatch = groups.last() in query
            val numbers = if (secondBatch) 1..1 else if ("skip=0" in query) 2..201 else 202..203
            val parent = if (secondBatch) groups.last() else groups.first()
            rowsResponse(*numbers.map { row("60000000-0000-0000-0000-%012d".format(it), parent) }.toTypedArray())
        }
        assertEquals(203, client.groupItems(products, groups.toSet(), schema).size)
        assertEquals(3, calls.size)
    }
}
