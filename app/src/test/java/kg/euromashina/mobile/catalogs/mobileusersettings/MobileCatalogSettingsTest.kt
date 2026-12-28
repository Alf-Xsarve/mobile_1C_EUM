package kg.euromashina.mobile.catalogs.mobileusersettings

import java.net.URLDecoder
import kg.euromashina.mobile.catalogs.CatalogKind
import kg.euromashina.mobile.catalogs.groupItems
import kg.euromashina.mobile.common.connection.ConnectionSettings
import kg.euromashina.mobile.common.exchange.MobileSettingsException
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.common.exchange.ODataResponse
import kg.euromashina.mobile.common.exchange.ODataSchema
import kg.euromashina.mobile.common.exchange.ODataTransport
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MobileCatalogSettingsTest {
    private val id = "30000000-0000-0000-0000-000000000001"
    private val other = "30000000-0000-0000-0000-000000000002"
    private val schema = ODataSchema.parse(javaClass.getResourceAsStream("/fixtures/em-metadata.xml")!!.bufferedReader().readText())
    private fun payload(version: Int = 3) = """{"invoiceFields":{"contract":false,"warehouse":false,"bank":false,"organization":""},"schemaVersion":$version,"settingsId":"$other","productGroups":["$id"],"customerGroups":[]}"""

    @Test fun serviceUsesSamePublicationAndSessionCredentials() {
        val calls = mutableListOf<Pair<String,String?>>()
        val client = ODataClient(ConnectionSettings("https://example.test/nested/EM/", "Менеджер"),"secret",transport=ODataTransport { uri,auth,_->
            calls += uri.path to auth
            ODataResponse(if(auth==null)401 else 200,if(auth==null)"" else payload())
        })
        assertEquals(setOf(id),client.mobileSettings().productGroups)
        assertTrue(calls.all{it.first=="/nested/EM/hs/mobile-settings/settings"})
        assertNull(calls.first().second)
        assertTrue(calls.last().second!!.startsWith("Basic "))
    }
    @Test fun unconfiguredOrUnpublishedServiceFailsWithoutCatalogFallback() {
        for(status in listOf(403,404,500,302)) {
            var calls=0
            val client=ODataClient(ConnectionSettings("https://example.test/EM/","user"),"secret",transport=ODataTransport{_,auth,_->calls++;ODataResponse(if(auth==null)401 else status,"")})
            assertEquals(status,assertThrows(MobileSettingsException::class.java){client.mobileSettings()}.status)
            assertEquals(2,calls)
        }
    }
    @Test fun anonymousServiceAndOldSchemaAreRejected() {
        val client=ODataClient(ConnectionSettings("https://example.test/EM/","user"),"secret",transport=ODataTransport{_,_,_->ODataResponse(200,payload())})
        assertThrows(IllegalStateException::class.java){client.mobileSettings()}
        assertThrows(IllegalArgumentException::class.java){MobileCatalogSettings.parse(payload(2))}
        assertThrows(IllegalArgumentException::class.java){MobileCatalogSettings.parse(payload().replace(id,"invalid"))}
    }
    @Test fun onlyItemsOfSelectedGroupsAreRequestedAndServiceFlagSurvives() {
        val calls=mutableListOf<String>()
        val client=ODataClient(ConnectionSettings("https://example.test/EM/","user"),"secret",transport=ODataTransport{uri,_,_->
            calls+=URLDecoder.decode(uri.rawQuery,"UTF-8")
            ODataResponse(200,"""{"value":[{"Ref_Key":"$other","Parent_Key":"$id","IsFolder":false,"Description":"Работа","Услуга":true}]}""")
        })
        val items=client.groupItems(CatalogKind.PRODUCTS.entity,setOf(id),schema)
        assertTrue(items.single().isService)
        assertEquals("",items.single().parentId)
        assertEquals(id,items.single().group)
        assertTrue(calls.single().contains("(Parent_Key eq guid'$id') and DeletionMark eq false"))
        assertFalse(calls.single().contains("ЦеныНоменклатуры"))
    }
    @Test fun itemOutsideSelectedGroupsIsRejectedAndEmptyPermissionsMakeNoRequest() {
        var calls=0
        val client=ODataClient(ConnectionSettings("https://example.test/EM/","user"),"secret",transport=ODataTransport{_,_,_->calls++;ODataResponse(200,"""{"value":[{"Ref_Key":"$id","Parent_Key":"$other","Description":"Чужой"}]}""")})
        assertTrue(client.groupItems(CatalogKind.PRODUCTS.entity,emptySet(),schema).isEmpty())
        assertEquals(0,calls)
        assertThrows(IllegalStateException::class.java){client.groupItems(CatalogKind.PRODUCTS.entity,setOf(id),schema)}
    }
    @Test fun nestedGroupsAreFollowedOnceAndKeepTheSelectedGroup() {
        fun guid(n:Int)="70000000-0000-0000-0000-%012d".format(n)
        fun row(n:Int,parent:Int,folder:Boolean,deleted:Boolean=false)="""{"Ref_Key":"${guid(n)}","Parent_Key":"${guid(parent)}","IsFolder":$folder,"DeletionMark":$deleted,"Description":"$n","Услуга":false}"""
        // 1 selected -> 2 -> 3 -> back to 1; 4 is deleted.
        val rows=mapOf(1 to listOf(row(2,1,true),row(4,1,true,true),row(11,1,false)),2 to listOf(row(3,2,true),row(12,2,false)),3 to listOf(row(1,3,true),row(13,3,false)),4 to listOf(row(14,4,false)))
        val calls=mutableListOf<String>()
        val client=ODataClient(ConnectionSettings("https://example.test/EM/","user"),"secret",transport=ODataTransport{uri,_,_->
            val query=URLDecoder.decode(uri.rawQuery,"UTF-8");calls+=query
            ODataResponse(200,rows.filterKeys{query.contains("guid'${guid(it)}'")}.values.flatten().joinToString(",","{\"value\":[","]}"))
        })
        val items=client.groupItems(CatalogKind.PRODUCTS.entity,setOf(guid(1)),schema)
        assertEquals(setOf(guid(11),guid(12),guid(13)),items.map{it.id}.toSet())
        assertTrue(items.all{it.group==guid(1) && it.parentId.isEmpty() && !it.isFolder})
        assertEquals(guid(3),items.single{it.id==guid(13)}.attribute("Parent_Key"))
        assertEquals(3,calls.size)
    }
    @Test fun manyGroupsAreReadInBatchesAndLongFoldersInPages() {
        val groups=(1..21).map{"50000000-0000-0000-0000-%012d".format(it)}
        val calls=mutableListOf<String>()
        val client=ODataClient(ConnectionSettings("https://example.test/EM/","user"),"secret",transport=ODataTransport{uri,_,_->
            val query=URLDecoder.decode(uri.rawQuery,"UTF-8");calls+=query
            val rows=when{ groups.last() in query->1..1; "skip=0" in query->2..201; else->202..203 }
            val parent=if(groups.last() in query) groups.last() else groups.first()
            ODataResponse(200,rows.joinToString(",","{\"value\":[","]}"){"""{"Ref_Key":"60000000-0000-0000-0000-%012d","Parent_Key":"$parent","Description":"Деталь $it","Услуга":false}""".format(it)})
        })
        assertEquals(203,client.groupItems(CatalogKind.PRODUCTS.entity,groups.toSet(),schema).size)
        assertEquals(3,calls.size)
    }
}
