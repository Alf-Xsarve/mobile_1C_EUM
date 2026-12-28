package kg.euromashina.mobile.documents.workorder

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import java.math.BigDecimal
import java.net.URI
import java.net.URLDecoder
import kg.euromashina.mobile.AppViewModel
import kg.euromashina.mobile.catalogs.mobileusersettings.InvoiceFields
import kg.euromashina.mobile.common.exchange.BinaryResponse
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.common.exchange.ODataResponse
import kg.euromashina.mobile.common.exchange.ODataTransport
import kg.euromashina.mobile.documents.invoice.INVOICE_ENTITY
import kg.euromashina.mobile.documents.invoice.InvoiceAccounting
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WorkOrderCloseTest {
    private fun id(n: Int) = "80000000-0000-0000-0000-${n.toString().padStart(12, '0')}"
    private val organization = id(1); private val warehouse = id(2); private val bank = id(3); private val currency = id(4)
    private val customer = id(5); private val contract = id(6); private val part = id(7); private val group = id(8); private val remote = id(9)
    private val metadata = javaClass.getResourceAsStream("/fixtures/em-metadata.xml")!!.bufferedReader().readText()
    private lateinit var model: AppViewModel

    private inner class OneC : ODataTransport {
        var fields = """{"contract":false,"warehouse":false,"bank":false,"organization":""}"""
        var refusal: String? = null
        var warehouseSet = true
        var pdfStatus = 200
        var loseReply = false
        var posts = 0; var pdfRequests = 0
        var stored: JSONObject? = null
        val detailQueries = mutableListOf<String>()
        private fun rows(vararg row: JSONObject) = ODataResponse(200, JSONObject().put("value", JSONArray(row.toList())).toString())

        override fun get(target: URI, authorization: String?, accept: String): ODataResponse {
            val path = target.path
            if (path.endsWith("\$metadata")) return ODataResponse(200, metadata)
            if (authorization == null) return ODataResponse(401, "")
            if (path.endsWith("/hs/mobile-settings/settings")) return ODataResponse(200, """{"schemaVersion":3,"settingsId":"${id(99)}","productGroups":["$group"],"customerGroups":["$group"],"invoiceFields":$fields}""")
            if (path.endsWith("/hs/mobile-settings/invoice-details")) {
                detailQueries += target.query
                refusal?.let { return ODataResponse(422, JSONObject().put("error", "x").put("message", it).toString()) }
                return ODataResponse(200, JSONObject().put("contract", contract).put("organization", organization).put("bank", bank).put("warehouse", if (warehouseSet) warehouse else "").toString())
            }
            val query = URLDecoder.decode(target.rawQuery.orEmpty(), "UTF-8")
            if ("top=0" in query) return rows()
            if (path.endsWith(INVOICE_ENTITY)) return stored?.let { rows(it) } ?: rows()
            fun row(id: String) = JSONObject().put("Ref_Key", id).put("Parent_Key", group).put("DeletionMark", false).put("Description", "Элемент").put("Code", "417")
                .put("Owner_Key", customer).put("Организация_Key", organization).put("Owner", organization).put("Owner_Type", "StandardODATA.Catalog_Организации").put("Услуга", false)
            Regex("Ref_Key eq guid'([^']+)'").find(query)?.let { return rows(row(it.groupValues[1])) }
            return rows(row(when (path.substringAfterLast('/')) {
                "Catalog_Номенклатура" -> part; "Catalog_Контрагенты" -> customer; "Catalog_Организации" -> organization
                "Catalog_Склады" -> warehouse; "Catalog_БанковскиеСчета" -> bank; else -> currency
            }))
        }
        override fun post(target: URI, authorization: String, body: String): ODataResponse {
            posts++
            stored = JSONObject(body).put("Ref_Key", remote).put("Number", "EM-77")
            if (loseReply) throw java.net.SocketTimeoutException()
            return ODataResponse(201, stored.toString())
        }
        override fun getBytes(target: URI, authorization: String): BinaryResponse {
            pdfRequests++
            assertTrue(target.path.endsWith("/hs/mobile-settings/invoices/$remote/pdf"))
            return if (pdfStatus == 200) BinaryResponse(200, "%PDF-1.7 test $pdfRequests".toByteArray()) else BinaryResponse(pdfStatus, """{"message":"Форма не настроена"}""".toByteArray())
        }
    }

    private fun waitFor(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 15_000_000_000L
        while (!condition() && System.nanoTime() < deadline) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }
        assertTrue("Timed out: ${model.state.value.message}", condition())
    }
    private fun idle() = waitFor { !model.state.value.busy }

    private fun start(server: OneC, username: String): WorkOrder {
        model = AppViewModel(ApplicationProvider.getApplicationContext<Application>()) { settings, password -> ODataClient(settings, password, true, server) }
        model.login(model.state.value.settings.url, username, "test")
        waitFor { model.state.value.lastCatalogSync > 0 && !model.state.value.catalogSyncing && !model.state.value.busy }
        val order = WorkOrder(id = id(50), date = "2026-01-10T00:00:00", customer = model.state.value.customers.single(),
            lines = listOf(WorkOrderLine(model.state.value.products.single(), BigDecimal.ONE, BigDecimal("150.00"))), vehiclePlate = "288 AR", repairDescription = "Ремонт")
        model.saveOrder(order) {}
        waitFor { !model.state.value.busy && model.state.value.workOrders.isNotEmpty() }
        return order
    }
    private fun order() = model.state.value.workOrders.single()

    @After fun signOut() { if (::model.isInitialized) { idle(); model.logout() } }

    @Test fun closingFillsHiddenFieldsCreatesOneInvoiceAndShowsPdf() {
        val server = OneC()
        val order = start(server, "close-order-test")
        assertEquals(0, server.posts)
        model.closeOrder(order.id); waitFor { model.state.value.invoicePdf != null }; idle()
        assertEquals(WorkOrderStatus.SENT, order().status)
        assertEquals("EM-77", order().remoteNumber)
        assertEquals("customer=$customer", server.detailQueries.single())
        val sent = server.stored!!
        assertEquals(contract, sent.getString("ДоговорКонтрагента_Key"))
        assertEquals(warehouse, sent.getString("Склад_Key"))
        assertEquals(bank, sent.getString("БанковскийСчет_Key"))
        assertEquals("The invoice is dated by closing, not by creation", java.time.LocalDate.now().toString().take(4), sent.getString("Date").take(4))
        assertEquals("2026-01-10T00:00:00", order().date)
        assertTrue(model.state.value.invoicePdf!!.file.readText().startsWith("%PDF"))
        // The saved copy opens without 1C; a refresh replaces it.
        val first = model.state.value.invoicePdf!!.file
        model.closeInvoicePdf(); model.openInvoicePdf(order.id); idle()
        assertEquals(1, server.pdfRequests)
        model.openInvoicePdf(order.id, refresh = true); idle()
        assertEquals(2, server.pdfRequests)
        assertFalse(first.exists())
        model.closeOrder(order.id); idle()
        assertEquals(1, server.posts)
    }

    @Test fun refusalFromOneCKeepsTheOrderEditableAndPostsNothing() {
        val server = OneC().apply { refusal = "У контрагента несколько договоров" }
        val order = start(server, "refused-order-test")
        model.closeOrder(order.id); idle()
        assertEquals(WorkOrderStatus.ERROR, order().status)
        assertEquals("У контрагента несколько договоров", order().message)
        assertEquals(0, server.posts)
        server.refusal = null; server.warehouseSet = false
        model.closeOrder(order.id); idle()
        assertTrue(order().message.contains("склад"))
        assertEquals(0, server.posts)
        server.warehouseSet = true
        model.closeOrder(order.id); idle()
        assertEquals(WorkOrderStatus.SENT, order().status)
    }

    @Test fun failedPdfDoesNotReopenTheOrder() {
        val server = OneC().apply { pdfStatus = 500 }
        val order = start(server, "failed-pdf-test")
        model.closeOrder(order.id); idle()
        assertEquals(WorkOrderStatus.SENT, order().status)
        assertTrue(model.state.value.message.orEmpty().contains("Форма не настроена"))
        assertNull(model.state.value.invoicePdf)
        server.pdfStatus = 200
        model.openInvoicePdf(order.id); idle()
        assertNotNull(model.state.value.invoicePdf)
    }

    @Test fun lostReplyIsCheckedAndNeverPostedTwice() {
        val server = OneC().apply { loseReply = true }
        val order = start(server, "lost-reply-test")
        model.closeOrder(order.id); idle()
        assertEquals(WorkOrderStatus.UNCERTAIN, order().status)
        model.closeOrder(order.id); idle()
        assertEquals(WorkOrderStatus.SENT, order().status)
        assertEquals(1, server.posts)
        assertEquals("Checking must not resolve the fields again", 1, server.detailQueries.size)
    }

    @Test fun onlyPermittedChoicesAreSentToOneC() {
        val server = OneC().apply { fields = """{"contract":false,"warehouse":true,"bank":false,"organization":"$organization"}""" }
        val order = start(server, "permitted-fields-test")
        assertEquals(InvoiceFields(warehouse = true, organization = organization), model.state.value.invoiceFields)
        model.saveOrder(order.copy(accounting = InvoiceAccounting(warehouse = warehouse, bank = bank))) {}; idle()
        model.closeOrder(order.id); idle()
        assertEquals("customer=$customer&warehouse=$warehouse", server.detailQueries.single())
    }
}
