package kg.euromashina.mobile.documents.workorder

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import kg.euromashina.mobile.R
import kg.euromashina.mobile.catalogs.mobileusersettings.InvoiceFields
import kg.euromashina.mobile.common.displayDate
import kg.euromashina.mobile.common.displayMoney
import kg.euromashina.mobile.common.theme.*

@Composable
fun WorkOrderDialog(
    order: WorkOrder,
    fields: InvoiceFields,
    busy: Boolean,
    demo: Boolean,
    onDismiss: () -> Unit,
    onEdit: (WorkOrder) -> Unit,
    onClose: (WorkOrder) -> Unit,
    onPdf: (WorkOrder) -> Unit,
) {
    var confirming by remember(order.id) { mutableStateOf(false) }
    FullScreenDialog("Заказ-наряд", onDismiss, actions = {
        if (order.status.editable) TextButton(onClick = { onEdit(order) }, enabled = !busy) { Text("Изменить") }
    }) {
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Dimens.screen, vertical = Dimens.small),
            verticalArrangement = Arrangement.spacedBy(Dimens.screen),
        ) {
            OrderHeader(order)
            if (order.status != WorkOrderStatus.SENT && order.message.isNotBlank()) ErrorNote(order.message)
            if (order.repairDescription.isNotBlank()) OrderText("Описание ремонта", order.repairDescription)
            if (fields.contract) OrderText("Договор", order.contract?.name ?: "По умолчанию")
            OrderLines("Детали для ремонта", order.lines)
            OrderLines("Услуги", order.services)
            if (order.comment.isNotBlank()) OrderText("Комментарий", order.comment)
        }
        BottomPanel {
            OrderTotal(order.total)
            val wide = Modifier.fillMaxWidth()
            when {
                order.status == WorkOrderStatus.SENT ->
                    MainButton("Открыть счёт (PDF)", { onPdf(order) }, wide.testTag("order-pdf"), !busy, R.drawable.ic_orders)
                order.status.editable ->
                    MainButton("Закрыть заказ-наряд", { confirming = true }, wide.testTag("order-close"), !busy && !demo)
                // The request may have reached 1C, so only a search is allowed here, never a second invoice.
                else -> MainButton("Проверить в 1С", { onClose(order) }, wide.testTag("order-check"), !busy, R.drawable.ic_refresh)
            }
            if (demo && order.status.editable) Hint("В учебном режиме счёт в 1С не создаётся.")
        }
    }
    if (confirming) CloseDialog(order, onDismiss = { confirming = false }) {
        confirming = false
        onClose(order)
    }
}

@Composable
private fun OrderHeader(order: WorkOrder) = Column(verticalArrangement = Arrangement.spacedBy(Dimens.small)) {
    Text(order.serialNumber.ifBlank { "Без серийного номера" }, style = MaterialTheme.typography.headlineMedium)
    Text(order.customer.name, style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.gap), verticalAlignment = Alignment.CenterVertically) {
        StatusBadge(order.status)
        Text(displayDate(order.date), style = MaterialTheme.typography.bodyMedium)
    }
    if (order.remoteNumber.isNotBlank()) Text("Счёт 1С № ${order.remoteNumber}", style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun OrderText(title: String, text: String) = Column(verticalArrangement = Arrangement.spacedBy(Dimens.tiny)) {
    Hint(title)
    Text(text, style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun OrderLines(title: String, lines: List<WorkOrderLine>) = Column(verticalArrangement = Arrangement.spacedBy(Dimens.small)) {
    SectionTitle(title)
    if (lines.isEmpty()) {
        Hint("Не добавлены")
    } else {
        Panel {
            lines.forEachIndexed { index, line ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LineRow(line, Modifier.padding(Dimens.gap))
            }
        }
    }
}

@Composable
private fun CloseDialog(order: WorkOrder, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Закрыть заказ-наряд?") },
    text = { Text("В 1С будет создан счёт на ${order.total.displayMoney()}. После закрытия изменить заказ-наряд нельзя.") },
    confirmButton = { TextButton(onConfirm, Modifier.testTag("order-close-confirm")) { Text("Закрыть") } },
    dismissButton = { TextButton(onDismiss) { Text("Отмена") } },
)
