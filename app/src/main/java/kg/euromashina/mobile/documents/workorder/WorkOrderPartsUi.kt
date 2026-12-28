package kg.euromashina.mobile.documents.workorder

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import java.math.BigDecimal
import kg.euromashina.mobile.common.displayAmount
import kg.euromashina.mobile.common.displayMoney
import kg.euromashina.mobile.common.displayQuantity
import kg.euromashina.mobile.common.theme.Badge
import kg.euromashina.mobile.common.theme.Dimens
import kg.euromashina.mobile.common.theme.StatusColors

@Composable
internal fun StatusBadge(status: WorkOrderStatus) = Badge(status.label, when (status) {
    WorkOrderStatus.DRAFT -> StatusColors.working
    WorkOrderStatus.SENDING, WorkOrderStatus.UNCERTAIN -> StatusColors.waiting
    WorkOrderStatus.SENT -> StatusColors.done
    WorkOrderStatus.ERROR -> StatusColors.failed
})

/** Name of a part or a service, how it was counted and its sum. */
@Composable
internal fun LineRow(line: WorkOrderLine, modifier: Modifier = Modifier) = Column(
    modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(Dimens.tiny),
) {
    val unit = if (line.hourly) "ч" else "ед."
    Text(line.workDescription.ifBlank { line.item.name }, style = MaterialTheme.typography.bodyLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.small), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "${line.quantity.displayQuantity()} $unit × ${line.price.displayAmount()}",
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(line.total.displayMoney(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun OrderTotal(total: BigDecimal, modifier: Modifier = Modifier) = Column(modifier) {
    Text("Итого", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(total.displayMoney(), Modifier.testTag("order-total"), style = MaterialTheme.typography.titleLarge)
}
