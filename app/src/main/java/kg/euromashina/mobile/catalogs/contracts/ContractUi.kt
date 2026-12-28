package kg.euromashina.mobile.catalogs.contracts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import kg.euromashina.mobile.R
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.common.displayDate
import kg.euromashina.mobile.common.theme.*

@Composable
fun ContractPickerDialog(
    customerName: String,
    state: ContractState,
    enabled: Boolean,
    onRefresh: () -> Unit,
    onPick: (CatalogItem?) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable(state.customerId) { mutableStateOf("") }
    val rows = remember(state.items, query) {
        state.items.filter {
            (it.name + " " + it.code + " " + it.attribute("НомерДоговора")).contains(query.trim(), ignoreCase = true)
        }
    }
    FullScreenDialog("Договор", onDismiss, Modifier.testTag("contract-picker"), actions = {
        TextButton(onClick = onRefresh, enabled = enabled && !state.loading) { Text("Обновить") }
    }) {
        if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        Column(
            Modifier.padding(horizontal = Dimens.screen, vertical = Dimens.small),
            verticalArrangement = Arrangement.spacedBy(Dimens.small),
        ) {
            Text(customerName, style = MaterialTheme.typography.titleMedium)
            SearchField(query, { query = it }, "Название или номер", Modifier.testTag("contract-search"))
            state.error?.let { ErrorNote(it) }
            if (state.cached && state.items.isNotEmpty()) Hint("Показаны сохранённые договоры")
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("contract-list")) {
            item { ContractRow("По умолчанию", "", enabled) { onPick(null) } }
            if (rows.isEmpty() && !state.loading) item { NoContracts(state.error != null, query) }
            items(rows, key = { it.id }) { contract ->
                ContractRow(contract.name, contractInfo(contract), enabled, Modifier.testTag("contract-item-${contract.id}")) {
                    onPick(contract)
                }
            }
        }
    }
}

@Composable
private fun NoContracts(failed: Boolean, query: String) = when {
    failed -> EmptyNote(
        R.drawable.ic_orders,
        "Договоры не удалось загрузить",
        "Нажмите «Обновить» или оставьте договор по умолчанию.",
    )
    query.isBlank() ->
        EmptyNote(R.drawable.ic_orders, "У контрагента нет доступных договоров", "Оставьте договор по умолчанию.")
    else -> EmptyNote(R.drawable.ic_search, "Ничего не найдено", "Измените запрос.")
}

/** Number and date, each only if filled in. */
private fun contractInfo(contract: CatalogItem): String {
    val number = contract.attribute("НомерДоговора").ifBlank { contract.code }
    val date = contract.attribute("ДатаДоговора").takeUnless { it.startsWith("0001-") }.orEmpty()
    return listOfNotNull(
        number.takeIf { it.isNotBlank() }?.let { "№ $it" },
        date.takeIf { it.isNotBlank() }?.let { "от ${displayDate(it)}" },
    ).joinToString(" ")
}

@Composable
private fun ContractRow(name: String, info: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = Dimens.mainButton)
            .padding(horizontal = Dimens.screen, vertical = Dimens.gap),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(name, style = MaterialTheme.typography.bodyLarge)
        if (info.isNotBlank()) Hint(info)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
