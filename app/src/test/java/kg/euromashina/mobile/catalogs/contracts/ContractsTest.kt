package kg.euromashina.mobile.catalogs.contracts

import java.net.URLDecoder
import kg.euromashina.mobile.common.exchange.ODataSchema
import kg.euromashina.mobile.metadataFixture
import kg.euromashina.mobile.rowsResponse
import kg.euromashina.mobile.testClient
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ContractsTest {
    private val customer = "10000000-0000-0000-0000-000000000003"
    private val otherCustomer = "10000000-0000-0000-0000-000000000001"
    private val schema = ODataSchema.parse(metadataFixture())

    private fun contract(number: Int, owner: String) = JSONObject()
        .put("Ref_Key", "10000000-0000-0000-0000-00000000001$number")
        .put("Description", "Договор $number")
        .put("Code", "00$number")
        .put("Owner_Key", owner)

    @Test fun contractsAreOwnerFilteredAndRejectForeignRows() {
        val valid = contract(1, customer)
        val deleted = contract(2, customer).put("DeletionMark", true)
        val client = testClient { uri, _, _ ->
            val query = URLDecoder.decode(uri.rawQuery, "UTF-8")
            assertTrue(query.contains("Owner_Key eq guid'$customer'"))
            assertTrue(query.contains("DeletionMark eq false"))
            rowsResponse(valid, deleted)
        }
        assertEquals(valid.getString("Ref_Key"), client.contracts(customer, schema).single().id)
        val wrong = testClient { _, _, _ -> rowsResponse(contract(1, otherCustomer)) }
        assertThrows(IllegalStateException::class.java) { wrong.contracts(customer, schema) }
    }
}
