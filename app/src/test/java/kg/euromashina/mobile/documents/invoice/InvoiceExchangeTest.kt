package kg.euromashina.mobile.documents.invoice

import java.math.BigDecimal
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.EMPTY_REF
import kg.euromashina.mobile.catalogs.EXCHANGE_CATALOGS
import kg.euromashina.mobile.common.exchange.ODataResponse
import kg.euromashina.mobile.common.exchange.ODataTransport
import kg.euromashina.mobile.common.money
import kg.euromashina.mobile.documents.workorder.WorkOrder
import kg.euromashina.mobile.documents.workorder.WorkOrderJson
import kg.euromashina.mobile.documents.workorder.WorkOrderLine
import kg.euromashina.mobile.documents.workorder.WorkOrderStatus
import kg.euromashina.mobile.informationregisters.prices.PriceQuote
import kg.euromashina.mobile.metadataFixture
import kg.euromashina.mobile.rowsResponse
import kg.euromashina.mobile.testClient
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class InvoiceExchangeTest {
    private fun id(number: Int) = "20000000-0000-0000-0000-${number.toString().padStart(12, '0')}"
    private val metadata = metadataFixture()

    /** An order as version 0.7 saved it: with tax rates and the price received from 1C. */
    private fun order(): WorkOrder {
        val accounting = InvoiceAccounting(
            organization = id(1),
            warehouse = id(2),
            bank = id(3),
            currency = id(4),
            priceType = id(5),
            vat = id(6),
            goodsTax = id(7),
            serviceTax = id(8),
            vatPercent = "12",
            goodsPercent = "2",
            servicePercent = "2",
        )
        val customer = CatalogItem(id(9), "Покупатель")
        val contract = JSONObject()
            .put("Owner_Key", customer.id)
            .put("Организация_Key", accounting.organization)
            .put("ТипЦен_Key", accounting.priceType)
        val part = CatalogItem(id(11), "Фильтр", attributesJson = """{"Услуга":false}""")
        val service = CatalogItem(id(12), "Диагностика", attributesJson = """{"Услуга":true}""")
        return WorkOrder(
            id = id(20),
            date = "2026-12-10T00:00:00",
            customer = customer,
            contract = CatalogItem(id(10), "Договор", attributesJson = contract.toString()),
            accounting = accounting,
            serialNumber = "288 AR",
            repairDescription = "Ремонт Allison",
            lines = listOf(line(part, "1", "1000.00", accounting)),
            services = listOf(line(service, "2", "2050.00", accounting).copy(workDescription = "Замер давления", hourly = true)),
        )
    }

    private fun line(item: CatalogItem, quantity: String, price: String, accounting: InvoiceAccounting): WorkOrderLine {
        val quote = PriceQuote(
            item = item.id,
            organization = accounting.organization,
            priceType = accounting.priceType,
            period = "2026-12-01T00:00:00",
            sourceCurrency = accounting.currency,
            documentCurrency = accounting.currency,
            sourcePrice = BigDecimal(price),
            price = BigDecimal(price),
            asOfDate = "2026-12-10",
        )
        return WorkOrderLine(item, BigDecimal(quantity), BigDecimal(price), quote = quote)
    }

    private inner class Server : ODataTransport {
        var posts = 0
        var stored: JSONObject? = null
        var timeoutAfterCommit = false
        var searchRefusedAfterPost = false
        var reject = false

        override fun get(target: URI, authorization: String?, accept: String): ODataResponse {
            if (target.path.endsWith("\$metadata")) return ODataResponse(200, metadata)
            if (searchRefusedAfterPost && posts > 0 && target.path.endsWith(INVOICE_ENTITY)) return ODataResponse(403, "")
            if (target.path.endsWith(INVOICE_ENTITY)) return stored?.let { rowsResponse(it) } ?: rowsResponse()
            assertFalse(target.path.contains("Catalog_Ставки"))
            val query = URLDecoder.decode(target.rawQuery, "UTF-8")
            return rowsResponse(row(Regex("Ref_Key eq guid'([^']+)'").find(query)!!.groupValues[1]))
        }

        /** Has the fields of all catalogs at once. */
        private fun row(key: String) = JSONObject()
            .put("Ref_Key", key)
            .put("DeletionMark", false)
            .put("Description", "Элемент")
            .put("Code", "417")
            .put("Owner_Key", id(9))
            .put("Организация_Key", id(1))
            .put("ТипЦен_Key", id(5))
            .put("Owner", id(1))
            .put("Owner_Type", "StandardODATA.Catalog_Организации")
            .put("Услуга", key == id(12))
            .put("ЦенаВключаетНалоги", false)

        override fun post(target: URI, authorization: String, body: String): ODataResponse {
            posts++
            assertTrue(target.path.endsWith(INVOICE_ENTITY))
            val payload = JSONObject(body)
            assertFalse(payload.getBoolean("Posted"))
            assertFalse(payload.has("Ref_Key"))
            if (reject) return ODataResponse(400, "")
            stored = payload.put("Ref_Key", id(30)).put("Number", "EM-0001")
            if (timeoutAfterCommit) throw SocketTimeoutException()
            return ODataResponse(201, stored.toString())
        }

        fun sender(save: (WorkOrder) -> Unit = {}) = InvoiceSender(testClient(transport = this), save)
    }

    private fun JSONObject.amount(field: String) = get(field).toString().toBigDecimal()

    @Test fun sendsBothSectionsAsUnpostedAndConfirmsNumber() {
        val server = Server()
        val saved = mutableListOf<WorkOrder>()
        val result = server.sender { saved += it }.send(order())
        assertEquals(WorkOrderStatus.SENT, result.status)
        assertEquals("EM-0001", result.remoteNumber)
        assertEquals(1, server.posts)
        assertEquals(WorkOrderStatus.SENDING, saved.first().status)
        val payload = server.stored!!
        assertEquals("Фильтр", order().lines.single().item.name)
        assertEquals(1, payload.getJSONArray("Товары").length())
        assertEquals(1, payload.getJSONArray("Услуги").length())
        val service = payload.getJSONArray("Услуги").getJSONObject(0)
        assertEquals("288 AR; Замер давления; 2 ч × 2050.00 KGS/ч", service.getString("ДополнительныеСведения"))
        assertEquals("EMID-${id(20)}\nСерийный номер: 288 AR\nРемонт Allison", payload.getString("Комментарий"))
        assertEquals("5100.00", result.total.money())
        assertEquals(result, WorkOrderJson.decode(WorkOrderJson.encode(result)))
    }

    @Test fun lostReplyIsReconciledWithoutSecondPost() {
        val server = Server().apply { timeoutAfterCommit = true }
        val uncertain = server.sender().send(order())
        assertEquals(WorkOrderStatus.UNCERTAIN, uncertain.status)
        val confirmed = server.sender().send(uncertain)
        assertEquals(WorkOrderStatus.SENT, confirmed.status)
        assertEquals(1, server.posts)
    }

    @Test fun createdInvoiceThatCannotBeCheckedStaysUncertain() {
        val server = Server().apply { searchRefusedAfterPost = true }
        val result = server.sender().send(order())
        assertEquals(WorkOrderStatus.UNCERTAIN, result.status)
        assertEquals(1, server.posts)
    }

    @Test fun restartDuringSendingNeverBlindlyRepeatsPost() {
        val server = Server()
        val result = server.sender().send(order().copy(status = WorkOrderStatus.SENDING))
        assertEquals(WorkOrderStatus.UNCERTAIN, result.status)
        assertEquals(0, server.posts)
    }

    @Test fun conflictingRemoteInvoiceNeverCreatesAnotherDocument() {
        val different = invoicePayload(order()).put("Ref_Key", id(30)).put("СуммаДокумента", 1)
        val server = Server().apply { stored = different }
        assertEquals(WorkOrderStatus.UNCERTAIN, server.sender().send(order()).status)
        assertEquals(0, server.posts)
    }

    @Test fun rejectedRequestHasErrorAndInvalidDraftNeverPosts() {
        val server = Server().apply { reject = true }
        assertEquals(WorkOrderStatus.ERROR, server.sender().send(order()).status)
        assertEquals(1, server.posts)
        assertEquals(WorkOrderStatus.ERROR, server.sender().send(order().copy(serialNumber = "")).status)
        assertEquals(1, server.posts)
    }

    @Test fun totalsIgnoreLegacyTaxSettingsAndSendingDoesNotRequireRates() {
        val original = order()
        assertEquals("5100.00", original.total.money())
        val taxesIncluded = original.accounting.copy(pricesIncludeTax = true)
        assertEquals("5100.00", original.copy(accounting = taxesIncluded).total.money())
        val noRates = original.copy(accounting = original.accounting.copy(
            vat = "", goodsTax = "", serviceTax = "", vatPercent = "", goodsPercent = "", servicePercent = "",
        ))
        val payload = invoicePayload(noRates)
        assertEquals("5100.00", payload.amount("СуммаДокумента").money())
        for (field in listOf("СтавкаНДС_Key", "СтавкаНСП_Key", "СтавкаНСПУслуги_Key")) {
            assertEquals(EMPTY_REF, payload.getString(field))
        }
        for (section in listOf("Товары", "Услуги")) {
            val line = payload.getJSONArray(section).getJSONObject(0)
            assertEquals(0, line.amount("СуммаНДС").signum())
            assertEquals(0, line.amount("СуммаНСП").signum())
            assertEquals(EMPTY_REF, line.getString("СтавкаНСП_Key"))
            assertEquals(line.get("Сумма").toString(), line.get("Всего").toString())
        }
        assertEquals(WorkOrderStatus.SENT, Server().sender().send(noRates).status)
        assertTrue(EXCHANGE_CATALOGS.none { it.contains("Ставки") })
    }

    /** Before 0.8 the request itself was not saved. */
    private fun savedByOldVersion(order: WorkOrder): String =
        JSONObject(WorkOrderJson.encode(order)).apply { remove("exchangePayload") }.toString()

    @Test fun oldUnsentDraftNowUsesOnlyLineAmounts() {
        val draft = WorkOrderJson.decode(savedByOldVersion(order()))
        assertEquals("5100.00", draft.total.money())
        assertEquals("5100.00", invoicePayload(draft).amount("СуммаДокумента").money())
    }

    @Test fun oldSentTotalAndLostReplyCanStillBeReconciled() {
        val sent = WorkOrderJson.decode(savedByOldVersion(order().copy(status = WorkOrderStatus.SENT)))
        assertEquals("5814.00", sent.total.money())
        assertEquals(sent, WorkOrderJson.decode(WorkOrderJson.encode(sent)))
        val remote = buildInvoicePayload(order(), serialNumberLabel = "Госномер").put("Ref_Key", id(30)).put("Number", "OLD-1").put("СуммаДокумента", 5814)
            .put("СтавкаНДС_Key", id(6)).put("СтавкаНСП_Key", id(7)).put("СтавкаНСПУслуги_Key", id(8))
        remote.getJSONArray("Товары").getJSONObject(0)
            .put("СуммаНДС", 120).put("СуммаНСП", 20).put("Всего", 1140).put("СтавкаНСП_Key", id(7))
        remote.getJSONArray("Услуги").getJSONObject(0)
            .put("СуммаНДС", 492).put("СуммаНСП", 82).put("Всего", 4674).put("СтавкаНСП_Key", id(8))
        val server = Server().apply { stored = remote }
        val pending = WorkOrderJson.decode(savedByOldVersion(order().copy(status = WorkOrderStatus.UNCERTAIN)))
        val result = server.sender().send(pending)
        assertEquals(WorkOrderStatus.SENT, result.status)
        assertEquals("5814.00", result.total.money())
        assertEquals(0, server.posts)
    }

    @Test fun manualPricesNeedNoRegisterOrPriceType() {
        val original = order()
        val manual = original.copy(
            accounting = original.accounting.copy(priceType = ""),
            lines = original.lines.map { it.copy(price = BigDecimal("42.50"), quote = null) },
            services = emptyList(),
        )
        assertEquals("42.50", invoicePayload(manual).amount("СуммаДокумента").money())
        val negative = manual.copy(lines = manual.lines.map { it.copy(price = BigDecimal("-1")) })
        assertThrows(IllegalArgumentException::class.java) { invoicePayload(negative) }
    }
}
