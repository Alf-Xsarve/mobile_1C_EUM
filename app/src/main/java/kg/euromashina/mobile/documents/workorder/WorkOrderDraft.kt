package kg.euromashina.mobile.documents.workorder

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import java.math.BigDecimal
import java.time.LocalDate
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.documents.invoice.InvoiceAccounting

/** The line open in the editor: a new one has no [index]. Amounts are kept as the user types them. */
class EditedLine(
    val item: CatalogItem,
    val service: Boolean,
    val index: Int? = null,
    val quantity: String = "1",
    val price: String = "",
)

/** What the user has entered in the work order editor. */
@Stable
class WorkOrderDraft(private val initial: WorkOrder) {
    var customer by mutableStateOf(initial.customer.takeIf { it.id.isNotBlank() })
        private set
    var contract by mutableStateOf(initial.contract)
        private set
    var accounting by mutableStateOf(initial.accounting)
    var serialNumber by mutableStateOf(initial.serialNumber)
    var repairDescription by mutableStateOf(initial.repairDescription)
    var date by mutableStateOf(initial.date.take(10))
    var comment by mutableStateOf(initial.comment)
    private var parts by mutableStateOf(initial.lines)
    private var services by mutableStateOf(initial.services)
    var error by mutableStateOf<String?>(null)
        private set

    fun lines(service: Boolean): List<WorkOrderLine> = if (service) services else parts

    private fun changeLines(service: Boolean, lines: List<WorkOrderLine>) {
        if (service) services = lines else parts = lines
    }

    /** The contract and the accounting fields belong to the previous customer, so they are reset. */
    fun chooseCustomer(item: CatalogItem) {
        if (customer?.id != item.id) {
            contract = null
            accounting = InvoiceAccounting()
        }
        customer = item
    }

    /** Another contract may be of another organisation with its own bank accounts. Null means the default one. */
    fun chooseContract(item: CatalogItem?) {
        contract = item
        accounting = accounting.copy(bank = "")
    }

    fun putLine(edited: EditedLine, quantity: BigDecimal, price: BigDecimal) {
        val lines = lines(edited.service)
        // Older drafts keep a description of the work and the "by hours" sign; new lines do not have them.
        val previous = edited.index?.let(lines::getOrNull)
        val line = WorkOrderLine(edited.item, quantity, price, previous?.workDescription.orEmpty(), previous?.hourly == true)
        changeLines(
            edited.service,
            if (edited.index == null) lines + line
            else lines.mapIndexed { index, old -> if (index == edited.index) line else old },
        )
    }

    fun removeLine(service: Boolean, index: Int) = changeLines(service, lines(service).filterIndexed { i, _ -> i != index })

    fun order(): WorkOrder = initial.copy(
        customer = customer ?: CatalogItem("", ""),
        contract = contract,
        accounting = accounting,
        serialNumber = serialNumber.trim(),
        repairDescription = repairDescription.trim(),
        date = "${date}T00:00:00",
        comment = comment,
        lines = parts,
        services = services,
        status = WorkOrderStatus.DRAFT,
        exchangePayload = "",
    )

    /** The order if it may be saved. Otherwise null, and [error] tells what to correct. */
    fun checkedOrder(): WorkOrder? = runCatching {
        LocalDate.parse(date)
        order().also { it.validate() }
    }.onFailure { error = it.message ?: "Проверьте данные" }.getOrNull()

    companion object {
        /** Keeps the entered data when Android recreates the screen. */
        val Saver = Saver<WorkOrderDraft, String>(
            save = { WorkOrderJson.encode(it.order()) },
            restore = { WorkOrderDraft(WorkOrderJson.decode(it)) },
        )

        fun of(existing: WorkOrder?): WorkOrderDraft =
            WorkOrderDraft(existing ?: WorkOrder(customer = CatalogItem("", ""), lines = emptyList()))
    }
}
