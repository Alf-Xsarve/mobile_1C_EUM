package kg.euromashina.mobile.documents.workorder

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import kg.euromashina.mobile.AppState
import kg.euromashina.mobile.R
import kg.euromashina.mobile.common.displayDate
import kg.euromashina.mobile.common.displayMoney
import kg.euromashina.mobile.common.theme.*

@Composable
fun WorkOrdersScreen(state: AppState, onCreate: () -> Unit, onOpen: (WorkOrder) -> Unit) {
    var showClosed by rememberSaveable { mutableStateOf(false) }
    val (closed, open) = remember(state.workOrders) { state.workOrders.partition { it.status == WorkOrderStatus.SENT } }
    val noCatalogs = state.customers.isEmpty() || state.products.isEmpty()
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.padding(horizontal = Dimens.screen, vertical = Dimens.small),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap),
        ) {
            Text("Заказ-наряды", style = MaterialTheme.typography.headlineSmall)
            SwitchTabs(
                listOf("В работе (${open.size})" to "orders-open", "Закрытые (${closed.size})" to "orders-closed"),
                selected = if (showClosed) 1 else 0,
                onSelect = { showClosed = it == 1 },
            )
        }
        OrderList(if (showClosed) closed else open, showClosed, noCatalogs, onOpen, Modifier.weight(1f))
        BottomPanel {
            if (noCatalogs) Hint("Сначала загрузите справочники на вкладке «Загрузка».")
            val ready = state.customers.any { !it.isFolder } && state.products.any { !it.isFolder }
            MainButton("Создать заказ-наряд", onCreate, Modifier.fillMaxWidth(), !state.busy && ready, R.drawable.ic_add)
        }
    }
}

@Composable
private fun OrderList(
    orders: List<WorkOrder>,
    closed: Boolean,
    noCatalogs: Boolean,
    onOpen: (WorkOrder) -> Unit,
    modifier: Modifier,
) = LazyColumn(
    modifier.testTag("orders-list"),
    contentPadding = PaddingValues(horizontal = Dimens.screen, vertical = Dimens.small),
    verticalArrangement = Arrangement.spacedBy(Dimens.gap),
) {
    if (orders.isEmpty()) item {
        EmptyNote(
            R.drawable.ic_orders,
            if (closed) "Закрытых заказ-нарядов пока нет" else "Нет заказ-нарядов в работе",
            when {
                noCatalogs -> null
                closed -> "Здесь появятся заказ-наряды, по которым создан счёт в 1С."
                else -> "Нажмите кнопку внизу, чтобы создать первый."
            },
        )
    }
    items(orders, key = { it.id }) { order -> OrderPanel(order) { onOpen(order) } }
}

@Composable
private fun OrderPanel(order: WorkOrder, onOpen: () -> Unit) = Panel(onClick = onOpen) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(Dimens.screen), verticalArrangement = Arrangement.spacedBy(Dimens.tiny)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.small), verticalAlignment = Alignment.CenterVertically) {
            Text(
                order.serialNumber.ifBlank { "Без серийного номера" },
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                color = if (order.serialNumber.isBlank()) colors.onSurfaceVariant else colors.onSurface,
            )
            StatusBadge(order.status)
        }
        Text(order.customer.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.small), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Hint(displayDate(order.date))
                if (order.remoteNumber.isNotBlank()) Hint("Счёт № ${order.remoteNumber}")
            }
            Text(order.total.displayMoney(), style = MaterialTheme.typography.titleMedium)
        }
        if (order.status in setOf(WorkOrderStatus.ERROR, WorkOrderStatus.UNCERTAIN) && order.message.isNotBlank()) {
            Text(order.message, style = MaterialTheme.typography.bodySmall, color = colors.error)
        }
    }
}
