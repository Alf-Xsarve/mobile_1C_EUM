package kg.euromashina.mobile.documents.workorder

import java.math.BigDecimal
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.nomenclature.invoiceCatalog
import kg.euromashina.mobile.common.money
import kg.euromashina.mobile.common.parseDecimal
import org.junit.Assert.*
import org.junit.Test

class WorkOrderTest {
    private val customer = CatalogItem("customer-guid", "Покупатель", "001")
    private val product = CatalogItem("product-guid", "Фильтр", "002")

    @Test fun totalsUseDecimalArithmeticAndRoundEachLine() {
        val invoice = WorkOrder(customer = customer, lines = listOf(
            WorkOrderLine(product, BigDecimal("3"), BigDecimal("0.10")),
            WorkOrderLine(product, BigDecimal("1.5"), BigDecimal("100.25")),
        ))
        assertEquals("150.68", invoice.total.money())
    }

    @Test fun roundTripPreservesReferencesPrecisionAndStatus() {
        val invoice = WorkOrder(customer = customer, lines = listOf(WorkOrderLine(product, BigDecimal("1.250"), BigDecimal("100.01"))),
            comment = "Тест \"счёта\"\nСтрока 2", status = WorkOrderStatus.ERROR, message = "Нет связи")
        assertEquals(invoice, WorkOrderJson.decode(WorkOrderJson.encode(invoice)))
    }

    @Test fun emptyInvoiceIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { WorkOrder(customer = customer, lines = emptyList()).validate() }
    }

    @Test fun zeroQuantityAndNegativePriceAreRejected() {
        for ((quantity, price) in listOf("0" to "10", "-1" to "10", "1" to "-0.01")) {
            assertThrows(IllegalArgumentException::class.java) {
                WorkOrder(customer = customer, lines = listOf(WorkOrderLine(product, BigDecimal(quantity), BigDecimal(price)))).validate()
            }
        }
    }

    @Test fun acceptsRussianDecimalSeparator() {
        assertEquals(BigDecimal("1.25"), parseDecimal(" 1,25 "))
        assertNull(parseDecimal("1,2,3"))
    }

    private val service = CatalogItem("service", "Замена фильтра", attributesJson = """{"Услуга":true}""")

    @Test fun separateServicesRoundTripAndContributeToTotal() {
        val invoice = WorkOrder(customer = customer, lines = listOf(WorkOrderLine(product, BigDecimal.ONE, BigDecimal("100.25"))),
            services = listOf(WorkOrderLine(service, BigDecimal("2"), BigDecimal("250"))))
        invoice.validate()
        assertEquals("600.25", invoice.total.money())
        assertEquals(invoice, WorkOrderJson.decode(WorkOrderJson.encode(invoice)))
        val serviceOnly = invoice.copy(lines = emptyList())
        serviceOnly.validate()
        assertEquals("500.00", serviceOnly.total.money())
    }

    @Test fun oldDraftsWithoutServicesRemainReadable() {
        val invoice = WorkOrder(customer = customer, lines = listOf(WorkOrderLine(product, BigDecimal.ONE, BigDecimal.TEN)))
        val old = org.json.JSONObject(WorkOrderJson.encode(invoice)).apply { remove("services") }.toString()
        assertEquals(invoice, WorkOrderJson.decode(old))
    }

    @Test fun serviceQuantityAndSectionAreValidated() {
        assertThrows(IllegalArgumentException::class.java) {
            WorkOrder(customer = customer, lines = emptyList(), services = listOf(WorkOrderLine(service, BigDecimal.ZERO, BigDecimal.TEN))).validate()
        }
        assertThrows(IllegalArgumentException::class.java) {
            WorkOrder(customer = customer, lines = listOf(WorkOrderLine(service, BigDecimal.ONE, BigDecimal.TEN))).validate()
        }
    }

    @Test fun pickersSeparateServicesAndKeepOnlyNecessaryAncestors() {
        val group = CatalogItem("group", "Группа", isFolder = true)
        val other = CatalogItem("other", "Детали", isFolder = true)
        val entries = listOf(group, other, service.copy(parentId = group.id), product.copy(parentId = other.id))
        assertEquals(listOf(group.id, service.id), invoiceCatalog(entries, true).map { it.id })
        assertEquals(listOf(other.id, product.id), invoiceCatalog(entries, false).map { it.id })
    }
}
