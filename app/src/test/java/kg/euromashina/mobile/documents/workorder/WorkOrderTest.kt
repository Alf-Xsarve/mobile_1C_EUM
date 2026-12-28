package kg.euromashina.mobile.documents.workorder

import java.math.BigDecimal
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.common.money
import kg.euromashina.mobile.common.parseDecimal
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WorkOrderTest {
    private val customer = CatalogItem("customer-guid", "Покупатель", "001")
    private val product = CatalogItem("product-guid", "Фильтр", "002")
    private val service = CatalogItem("service", "Замена фильтра", attributesJson = """{"Услуга":true}""")

    @Test fun totalsUseDecimalArithmeticAndRoundEachLine() {
        val order = WorkOrder(customer = customer, lines = listOf(
            WorkOrderLine(product, BigDecimal("3"), BigDecimal("0.10")),
            WorkOrderLine(product, BigDecimal("1.5"), BigDecimal("100.25")),
        ))
        assertEquals("150.68", order.total.money())
    }

    @Test fun roundTripPreservesReferencesPrecisionAndStatus() {
        val order = WorkOrder(customer = customer, lines = listOf(WorkOrderLine(product, BigDecimal("1.250"), BigDecimal("100.01"))),
            comment = "Тест \"счёта\"\nСтрока 2", status = WorkOrderStatus.ERROR, message = "Нет связи")
        assertEquals(order, WorkOrderJson.decode(WorkOrderJson.encode(order)))
    }

    @Test fun emptyOrderIsRejected() {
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

    @Test fun separateServicesRoundTripAndContributeToTotal() {
        val order = WorkOrder(customer = customer, lines = listOf(WorkOrderLine(product, BigDecimal.ONE, BigDecimal("100.25"))),
            services = listOf(WorkOrderLine(service, BigDecimal("2"), BigDecimal("250"))))
        order.validate()
        assertEquals("600.25", order.total.money())
        assertEquals(order, WorkOrderJson.decode(WorkOrderJson.encode(order)))
        val serviceOnly = order.copy(lines = emptyList())
        serviceOnly.validate()
        assertEquals("500.00", serviceOnly.total.money())
    }

    @Test fun oldDraftsWithoutServicesRemainReadable() {
        val order = WorkOrder(customer = customer, lines = listOf(WorkOrderLine(product, BigDecimal.ONE, BigDecimal.TEN)))
        val old = JSONObject(WorkOrderJson.encode(order)).apply { remove("services") }.toString()
        assertEquals(order, WorkOrderJson.decode(old))
    }

    @Test fun serviceQuantityAndSectionAreValidated() {
        val noQuantity = WorkOrderLine(service, BigDecimal.ZERO, BigDecimal.TEN)
        assertThrows(IllegalArgumentException::class.java) {
            WorkOrder(customer = customer, lines = emptyList(), services = listOf(noQuantity)).validate()
        }
        assertThrows(IllegalArgumentException::class.java) {
            WorkOrder(customer = customer, lines = listOf(WorkOrderLine(service, BigDecimal.ONE, BigDecimal.TEN))).validate()
        }
    }

    @Test fun folderCannotBecomeCustomerOrProduct() {
        val folder = CatalogItem("group", "Группа", isFolder = true)
        assertThrows(IllegalArgumentException::class.java) {
            WorkOrder(customer = folder, lines = listOf(WorkOrderLine(product, BigDecimal.ONE, BigDecimal.ONE))).validate()
        }
        assertThrows(IllegalArgumentException::class.java) {
            WorkOrder(customer = customer, lines = listOf(WorkOrderLine(folder, BigDecimal.ONE, BigDecimal.ONE))).validate()
        }
    }

    @Test fun olderDraftsStillDecodeAndNewDraftsKeepCatalogReferences() {
        val original = WorkOrder(customer = customer, lines = listOf(WorkOrderLine(product, BigDecimal.ONE, BigDecimal.ONE)))
        val old = JSONObject(WorkOrderJson.encode(original))
        listOf("parentId", "isFolder", "attributesJson").forEach(old.getJSONObject("customer")::remove)
        assertEquals("", WorkOrderJson.decode(old.toString()).customer.parentId)
        val rich = original.copy(customer = customer.copy(parentId = "folder", attributesJson = """{"ИНН":"TEST"}"""))
        assertEquals(rich, WorkOrderJson.decode(WorkOrderJson.encode(rich)))
    }

    @Test fun orderKeepsContractAndRejectsAnotherCustomersContract() {
        val contract = CatalogItem("contract", "Договор", attributesJson = """{"Owner_Key":"${customer.id}"}""")
        val order = WorkOrder(
            customer = customer,
            contract = contract,
            lines = listOf(WorkOrderLine(product, BigDecimal.ONE, BigDecimal.TEN)),
        )
        order.validate()
        assertEquals(order, WorkOrderJson.decode(WorkOrderJson.encode(order)))
        val otherCustomer = CatalogItem("other", "Другой клиент")
        assertThrows(IllegalArgumentException::class.java) { order.copy(customer = otherCustomer).validate() }
        val old = JSONObject(WorkOrderJson.encode(order)).apply { remove("contract") }.toString()
        assertNull(WorkOrderJson.decode(old).contract)
    }
}
