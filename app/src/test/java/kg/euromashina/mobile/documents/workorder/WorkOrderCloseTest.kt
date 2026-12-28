package kg.euromashina.mobile.documents.workorder

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.math.BigDecimal
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import java.time.LocalDate
import kg.euromashina.mobile.AppViewModel
import kg.euromashina.mobile.HIDDEN_INVOICE_FIELDS
import kg.euromashina.mobile.catalogs.mobileusersettings.InvoiceFields
import kg.euromashina.mobile.common.exchange.BinaryResponse
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.common.exchange.ODataResponse
import kg.euromashina.mobile.common.exchange.ODataTransport
import kg.euromashina.mobile.documents.invoice.INVOICE_ENTITY
import kg.euromashina.mobile.documents.invoice.InvoiceAccounting
import kg.euromashina.mobile.metadataFixture
import kg.euromashina.mobile.mobileSettingsJson
import kg.euromashina.mobile.rowsResponse
import kg.euromashina.mobile.waitFor
import kg.euromashina.mobile.waitUntilIdle
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WorkOrderCloseTest {
    private fun id(n: Int) = "80000000-0000-0000-0000-${n.toString().padStart(12, '0')}"
    private val organization = id(1)
    private val warehouse = id(2)
    private val bank = id(3)
    private val currency = id(4)
    private val customer = id(5)
    private val contract = id(6)
    private val part = id(7)
    private val group = id(8)
    private val remote = id(9)
    private val metadata = metadataFixture()
    private lateinit var model: AppViewModel

    private inner class OneC : ODataTransport {
        var fields = HIDDEN_INVOICE_FIELDS
        var refusal: String? = null
        var warehouseSet = true
        var pdfStatus = 200
        var loseReply = false
        var posts = 0
        var pdfRequests = 0
        var stored: JSONObject? = null
        val detailQueries = mutableListOf<String>()

        override fun get(target: URI, authorization: String?, accept: String): ODataResponse {
            val path = target.path
            val query = URLDecoder.decode(target.rawQuery.orEmpty(), "UTF-8")
            return when {
                path.endsWith("\$metadata") -> ODataResponse(200, metadata)
                authorization == null -> ODataResponse(401, "")
                path.endsWith("/hs/mobile-settings/settings") ->
                    ODataResponse(200, mobileSettingsJson(listOf(group), listOf(group), invoiceFields = fields))
                path.endsWith("/hs/mobile-settings/invoice-details") -> invoiceDetails(target.query)
                "top=0" in query -> rowsResponse()
                path.endsWith(INVOICE_ENTITY) -> stored?.let { rowsResponse(it) } ?: rowsResponse()
                else -> {
                    val requested = Regex("Ref_Key eq guid'([^']+)'").find(query)?.groupValues?.get(1)
                    rowsResponse(row(requested ?: itemOf(path.substringAfterLast('/'))))
                }
            }
        }

        private fun invoiceDetails(query: String): ODataResponse {
            detailQueries += query
            refusal?.let { return ODataResponse(422, JSONObject().put("error", "x").put("message", it).toString()) }
            val details = JSONObject()
                .put("contract", contract)
                .put("organization", organization)
                .put("bank", bank)
                .put("warehouse", if (warehouseSet) warehouse else "")
            return ODataResponse(200, details.toString())
        }

        private fun itemOf(catalog: String) = when (catalog) {
            "Catalog_Номенклатура" -> part
            "Catalog_Контрагенты" -> customer
            "Catalog_Организации" -> organization
            "Catalog_Склады" -> warehouse
            "Catalog_БанковскиеСчета" -> bank
            else -> currency
        }

        /** Has the fields of all catalogs at once. */
        private fun row(id: String) = JSONObject()
            .put("Ref_Key", id)
            .put("Parent_Key", group)
            .put("DeletionMark", false)
            .put("Description", "Элемент")
            .put("Code", "417")
            .put("Owner_Key", customer)
            .put("Организация_Key", organization)
            .put("Owner", organization)
            .put("Owner_Type", "StandardODATA.Catalog_Организации")
            .put("Услуга", false)

        override fun post(target: URI, authorization: String, body: String): ODataResponse {
            posts++
            stored = JSONObject(body).put("Ref_Key", remote).put("Number", "EM-77")
            if (loseReply) throw SocketTimeoutException()
            return ODataResponse(201, stored.toString())
        }

        override fun getBytes(target: URI, authorization: String): BinaryResponse {
            pdfRequests++
            assertTrue(target.path.endsWith("/hs/mobile-settings/invoices/$remote/pdf"))
            val body = if (pdfStatus == 200) "%PDF-1.7 test $pdfRequests" else """{"message":"Форма не настроена"}"""
            return BinaryResponse(pdfStatus, body.toByteArray())
        }
    }

    private fun start(server: OneC, username: String): WorkOrder {
        model = AppViewModel(ApplicationProvider.getApplicationContext<Application>()) { settings, password ->
            ODataClient(settings, password, true, server)
        }
        model.login(model.state.value.settings.url, username, "test")
        model.waitFor { it.lastCatalogSync > 0 && !it.catalogSyncing && !it.busy }
        val order = WorkOrder(
            id = id(50),
            date = "2026-01-10T00:00:00",
            customer = model.state.value.customers.single(),
            lines = listOf(WorkOrderLine(model.state.value.products.single(), BigDecimal.ONE, BigDecimal("150.00"))),
            serialNumber = "288 AR",
            repairDescription = "Ремонт",
        )
        model.saveOrder(order) {}
        model.waitFor { !it.busy && it.workOrders.isNotEmpty() }
        return order
    }

    private fun close(order: WorkOrder) {
        model.closeOrder(order.id)
        model.waitUntilIdle()
    }

    private fun order() = model.state.value.workOrders.single()

    @After fun signOut() {
        if (!::model.isInitialized) return
        model.waitUntilIdle()
        model.logout()
    }

    @Test fun closingFillsHiddenFieldsCreatesOneInvoiceAndShowsPdf() {
        val server = OneC()
        val order = start(server, "close-order-test")
        assertEquals(0, server.posts)
        close(order)
        assertEquals(WorkOrderStatus.SENT, order().status)
        assertEquals("EM-77", order().remoteNumber)
        assertEquals("customer=$customer", server.detailQueries.single())
        val sent = server.stored!!
        assertEquals(contract, sent.getString("ДоговорКонтрагента_Key"))
        assertEquals(warehouse, sent.getString("Склад_Key"))
        assertEquals(bank, sent.getString("БанковскийСчет_Key"))
        val thisYear = LocalDate.now().year.toString()
        assertEquals("The invoice is dated by closing, not by creation", thisYear, sent.getString("Date").take(4))
        assertEquals("2026-01-10T00:00:00", order().date)
        assertTrue(model.state.value.invoicePdf!!.file.readText().startsWith("%PDF"))
        // The saved copy opens without 1C; a refresh replaces it.
        val first = model.state.value.invoicePdf!!.file
        model.closeInvoicePdf()
        model.openInvoicePdf(order.id)
        model.waitUntilIdle()
        assertEquals(1, server.pdfRequests)
        model.openInvoicePdf(order.id, refresh = true)
        model.waitUntilIdle()
        assertEquals(2, server.pdfRequests)
        assertFalse(first.exists())
        close(order)
        assertEquals(1, server.posts)
    }

    @Test fun refusalFromOneCKeepsTheOrderEditableAndPostsNothing() {
        val server = OneC().apply { refusal = "У контрагента несколько договоров" }
        val order = start(server, "refused-order-test")
        close(order)
        assertEquals(WorkOrderStatus.ERROR, order().status)
        assertEquals("У контрагента несколько договоров", order().message)
        assertEquals(0, server.posts)

        server.refusal = null
        server.warehouseSet = false
        close(order)
        assertTrue(order().message.contains("склад"))
        assertEquals(0, server.posts)

        server.warehouseSet = true
        close(order)
        assertEquals(WorkOrderStatus.SENT, order().status)
    }

    @Test fun failedPdfDoesNotReopenTheOrder() {
        val server = OneC().apply { pdfStatus = 500 }
        val order = start(server, "failed-pdf-test")
        close(order)
        assertEquals(WorkOrderStatus.SENT, order().status)
        assertTrue(model.state.value.message.orEmpty().contains("Форма не настроена"))
        assertNull(model.state.value.invoicePdf)
        server.pdfStatus = 200
        model.openInvoicePdf(order.id)
        model.waitUntilIdle()
        assertNotNull(model.state.value.invoicePdf)
    }

    @Test fun lostReplyIsCheckedAndNeverPostedTwice() {
        val server = OneC().apply { loseReply = true }
        val order = start(server, "lost-reply-test")
        close(order)
        assertEquals(WorkOrderStatus.UNCERTAIN, order().status)
        close(order)
        assertEquals(WorkOrderStatus.SENT, order().status)
        assertEquals(1, server.posts)
        assertEquals("Checking must not resolve the fields again", 1, server.detailQueries.size)
    }

    @Test fun accountsAreLimitedToTheOrganizationOfTheContract() {
        val server = OneC().apply { fields = """{"contract":false,"warehouse":false,"bank":true}""" }
        val order = start(server, "bank-organization-test")
        model.loadContracts(order.customer)
        model.waitUntilIdle()
        assertEquals(organization, model.state.value.contracts.organization)
        server.refusal = "У контрагента несколько договоров"
        model.loadContracts(order.customer)
        model.waitUntilIdle()
        assertEquals("", model.state.value.contracts.organization)
        assertNull(model.state.value.message)
    }

    @Test fun onlyPermittedChoicesAreSentToOneC() {
        val server = OneC().apply {
            fields = """{"contract":false,"warehouse":true,"bank":false}"""
        }
        val order = start(server, "permitted-fields-test")
        assertEquals(InvoiceFields(warehouse = true), model.state.value.invoiceFields)
        model.saveOrder(order.copy(accounting = InvoiceAccounting(warehouse = warehouse, bank = bank))) {}
        model.waitUntilIdle()
        close(order)
        assertEquals("customer=$customer&warehouse=$warehouse", server.detailQueries.single())
    }
}
