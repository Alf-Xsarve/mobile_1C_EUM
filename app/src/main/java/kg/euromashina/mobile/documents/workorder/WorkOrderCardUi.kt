package kg.euromashina.mobile.documents.workorder

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kg.euromashina.mobile.catalogs.mobileusersettings.InvoiceFields
import kg.euromashina.mobile.common.money

@Composable
fun WorkOrderDialog(order: WorkOrder, fields: InvoiceFields, busy: Boolean, demo: Boolean, onDismiss: () -> Unit,
    onEdit: (WorkOrder) -> Unit, onClose: (WorkOrder) -> Unit, onPdf: (WorkOrder) -> Unit) {
    var confirming by remember(order.id) { mutableStateOf(false) }
    val editable = order.status in setOf(WorkOrderStatus.DRAFT, WorkOrderStatus.ERROR)
    if (confirming) {
        AlertDialog(onDismissRequest = { confirming = false }, title = { Text("Закрыть заказ-наряд?") },
            text = { Text("В 1С будет создан счёт на ${order.total.money()} KGS. После закрытия изменить заказ-наряд нельзя.") },
            confirmButton = { TextButton(onClick = { confirming = false; onClose(order) }, modifier = Modifier.testTag("order-close-confirm")) { Text("Закрыть") } },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Отмена") } })
        return
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Заказ-наряд ${order.vehiclePlate}".trim()) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(order.customer.name)
            if (fields.contract) Text("Договор: ${order.contract?.name ?: "по умолчанию"}")
            if (order.repairDescription.isNotBlank()) Text(order.repairDescription)
            Text("${order.date.take(10)} · ${order.status.label}")
            if (order.remoteNumber.isNotBlank()) Text("Счёт 1С № ${order.remoteNumber}")
            if (order.status != WorkOrderStatus.SENT && order.message.isNotBlank()) Text(order.message, color = MaterialTheme.colorScheme.error)
            listOf("Детали для ремонта" to order.lines, "Услуги" to order.services).forEach { (title, rows) ->
                Text(title, fontWeight = FontWeight.Bold)
                if (rows.isEmpty()) Text("Не добавлены")
                rows.forEach { line -> Text("${line.workDescription.ifBlank { line.item.name }}\n${line.quantity.toPlainString()} ${if (line.hourly) "ч" else "ед."} × ${line.price.money()} = ${line.total.money()}") }
            }
            Text("Итого: ${order.total.money()} KGS", fontWeight = FontWeight.Bold)
            if (order.comment.isNotBlank()) Text(order.comment)
            when {
                order.status == WorkOrderStatus.SENT -> Button(onClick = { onPdf(order) }, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("order-pdf")) { Text("Открыть счёт (PDF)") }
                editable -> Button(onClick = { confirming = true }, enabled = !busy && !demo, modifier = Modifier.fillMaxWidth().testTag("order-close")) { Text("Закрыть заказ-наряд") }
                // The request may have reached 1C, so only a search is allowed here, never a second invoice.
                else -> Button(onClick = { onClose(order) }, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("order-check")) { Text("Проверить в 1С") }
            }
            if (demo && editable) Text("В учебном режиме счёт в 1С не создаётся.", style = MaterialTheme.typography.bodySmall)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        } },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Назад") } },
        dismissButton = { if (editable) TextButton(onClick = { onEdit(order) }, enabled = !busy) { Text("Изменить") } })
}
