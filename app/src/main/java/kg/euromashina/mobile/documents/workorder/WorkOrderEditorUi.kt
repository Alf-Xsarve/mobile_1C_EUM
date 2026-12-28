package kg.euromashina.mobile.documents.workorder

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import java.math.BigDecimal
import kg.euromashina.mobile.AppState
import kg.euromashina.mobile.R
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.CatalogKind
import kg.euromashina.mobile.catalogs.CatalogPickerDialog
import kg.euromashina.mobile.catalogs.InspectItem
import kg.euromashina.mobile.catalogs.bankaccounts.BankAccountField
import kg.euromashina.mobile.catalogs.contracts.ContractPickerDialog
import kg.euromashina.mobile.catalogs.contracts.ContractState
import kg.euromashina.mobile.catalogs.nomenclature.invoiceCatalog
import kg.euromashina.mobile.catalogs.warehouses.WarehouseField
import kg.euromashina.mobile.common.theme.*

/** The list the user is choosing from over the form. */
private enum class OpenPicker { CUSTOMER, CONTRACT, PART, SERVICE }

@Composable
fun WorkOrderEditor(
    state: AppState,
    existing: WorkOrder?,
    onLoadContracts: (CatalogItem) -> Unit,
    onInspect: InspectItem,
    onCancel: () -> Unit,
    onSave: (WorkOrder) -> Unit,
) {
    val draft = rememberSaveable(saver = WorkOrderDraft.Saver) { WorkOrderDraft.of(existing) }
    val opened = rememberSaveable { WorkOrderJson.encode(draft.order()) }
    var editedLine by remember { mutableStateOf<EditedLine?>(null) }
    val needsContracts = state.invoiceFields.contract || state.invoiceFields.bank
    LaunchedEffect(draft.customer?.id, needsContracts) {
        if (needsContracts) draft.customer?.let(onLoadContracts)
    }
    val line = editedLine
    if (line != null) {
        LineEditor(line, onBack = { editedLine = null }) { quantity, price ->
            draft.putLine(line, quantity, price)
            editedLine = null
        }
        return
    }

    var picker by remember { mutableStateOf<OpenPicker?>(null) }
    var leaving by remember { mutableStateOf(false) }
    val leave = { if (WorkOrderJson.encode(draft.order()) == opened) onCancel() else leaving = true }
    BackHandler(enabled = !state.busy) { leave() }
    if (leaving) LeaveDialog(onLeave = onCancel, onStay = { leaving = false })
    Column(Modifier.fillMaxSize()) {
        ScreenBar(
            if (existing == null) "Новый заказ-наряд" else "Изменение заказ-наряда",
            leave,
            closeLabel = "Отмена",
            closeTag = "editor-cancel",
            enabled = !state.busy,
        )
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Dimens.screen, vertical = Dimens.small),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap),
        ) {
            OrderFields(state, draft, onPick = { picker = it })
            LinesSection(draft, service = false, enabled = !state.busy, onAdd = { picker = OpenPicker.PART }) { editedLine = it }
            LinesSection(draft, service = true, enabled = !state.busy, onAdd = { picker = OpenPicker.SERVICE }) { editedLine = it }
            OrderTextField("Комментарий", draft.comment, { draft.comment = it })
            Hint("Когда закончите работу, закройте заказ-наряд: в 1С будет создан счёт на оплату.")
        }
        SavePanel(draft.order().total, draft.error, enabled = !state.busy) { draft.checkedOrder()?.let(onSave) }
    }
    picker?.let { chosen ->
        PickerDialog(chosen, state, draft, onLoadContracts, onInspect, onDismiss = { picker = null }) { editedLine = it }
    }
}

@Composable
private fun LeaveDialog(onLeave: () -> Unit, onStay: () -> Unit) = AlertDialog(
    onDismissRequest = onStay,
    title = { Text("Выйти без сохранения?") },
    text = { Text("Изменения в заказ-наряде пропадут.") },
    confirmButton = { TextButton(onLeave, Modifier.testTag("editor-discard")) { Text("Выйти") } },
    dismissButton = { TextButton(onStay) { Text("Остаться") } },
)

/** The vehicle, the customer, the repair and those invoice fields that 1C lets the user choose. */
@Composable
private fun OrderFields(state: AppState, draft: WorkOrderDraft, onPick: (OpenPicker) -> Unit) {
    val enabled = !state.busy
    val permitted = state.invoiceFields
    OrderTextField(
        "Серийный номер",
        draft.serialNumber,
        { draft.serialNumber = it },
        Modifier.testTag("order-serial-number"),
        capitalization = KeyboardCapitalization.Characters,
        singleLine = true,
        textStyle = MaterialTheme.typography.titleLarge,
    )
    PickerField(
        "Контрагент",
        draft.customer?.name ?: "Выбрать контрагента",
        { onPick(OpenPicker.CUSTOMER) },
        enabled = enabled,
        chosen = draft.customer != null,
    )
    if (permitted.contract) PickerField(
        "Договор",
        draft.contract?.name ?: "Основной",
        { onPick(OpenPicker.CONTRACT) },
        Modifier.testTag("invoice-contract"),
        enabled = draft.customer != null && enabled,
    )
    OrderTextField("Описание ремонта", draft.repairDescription, { draft.repairDescription = it }, Modifier.testTag("invoice-repair"))
    DateField("Дата", draft.date, { draft.date = it }, Modifier.testTag("invoice-date"), enabled = enabled)
    if (permitted.warehouse) WarehouseField(draft.accounting.warehouse, state.references) {
        draft.accounting = draft.accounting.copy(warehouse = it)
    }
    if (permitted.bank) {
        val contract = draft.contract.takeIf { permitted.contract }
        val organization = contract?.attribute("Организация_Key")
            ?: state.contracts.takeIf { it.customerId == draft.customer?.id }?.organization.orEmpty()
        BankAccountField(draft.accounting.bank, organization, state.references) {
            draft.accounting = draft.accounting.copy(bank = it)
        }
    }
}

@Composable
private fun OrderTextField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    singleLine: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
) = OutlinedTextField(
    value,
    onChange,
    modifier.fillMaxWidth(),
    textStyle = textStyle,
    label = { Text(label) },
    keyboardOptions = KeyboardOptions(capitalization = capitalization),
    singleLine = singleLine,
)

@Composable
private fun LinesSection(
    draft: WorkOrderDraft,
    service: Boolean,
    enabled: Boolean,
    onAdd: () -> Unit,
    onEdit: (EditedLine) -> Unit,
) {
    SectionTitle(if (service) "Услуги" else "Детали для ремонта", Modifier.padding(top = Dimens.small))
    draft.lines(service).forEachIndexed { index, line ->
        Panel {
            LineRow(line, Modifier.padding(start = Dimens.gap, end = Dimens.gap, top = Dimens.gap))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(
                    onClick = { onEdit(EditedLine(line.item, service, index, line.quantity.toInput(), line.price.toInput())) },
                    enabled = enabled,
                ) { Text("Изменить") }
                TextButton(
                    onClick = { draft.removeLine(service, index) },
                    enabled = enabled,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Убрать") }
            }
        }
    }
    SecondButton(
        if (service) "Добавить услугу" else "Добавить деталь",
        onAdd,
        Modifier.fillMaxWidth(),
        enabled,
        R.drawable.ic_add,
    )
}

private fun BigDecimal.toInput(): String = toPlainString().replace('.', ',')

@Composable
private fun SavePanel(total: BigDecimal, error: String?, enabled: Boolean, onSave: () -> Unit) = BottomPanel {
    error?.let { ErrorNote(it) }
    // With a large font the sum and the button do not fit in one line.
    if (LocalDensity.current.fontScale > 1.3f) {
        OrderTotal(total)
        MainButton("Сохранить", onSave, Modifier.fillMaxWidth(), enabled)
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.gap), verticalAlignment = Alignment.CenterVertically) {
            OrderTotal(total, Modifier.weight(1f))
            MainButton("Сохранить", onSave, Modifier.weight(1f), enabled)
        }
    }
}

@Composable
private fun PickerDialog(
    picker: OpenPicker,
    state: AppState,
    draft: WorkOrderDraft,
    onLoadContracts: (CatalogItem) -> Unit,
    onInspect: InspectItem,
    onDismiss: () -> Unit,
    onAddLine: (EditedLine) -> Unit,
) {
    when (picker) {
        OpenPicker.CUSTOMER -> CatalogPickerDialog(
            CatalogKind.CUSTOMERS,
            state.customers,
            !state.busy,
            onDismiss,
            onPick = {
                draft.chooseCustomer(it)
                onDismiss()
            },
            onInspect = onInspect,
        )
        OpenPicker.CONTRACT -> draft.customer?.let { customer ->
            ContractPickerDialog(
                customer.name,
                state.contracts.takeIf { it.customerId == customer.id } ?: ContractState(customer.id, loading = true),
                !state.busy,
                onRefresh = { onLoadContracts(customer) },
                onPick = {
                    draft.chooseContract(it)
                    onDismiss()
                },
                onDismiss = onDismiss,
            )
        }
        OpenPicker.PART, OpenPicker.SERVICE -> {
            val service = picker == OpenPicker.SERVICE
            CatalogPickerDialog(
                CatalogKind.PRODUCTS,
                remember(state.products, service) { invoiceCatalog(state.products, service) },
                !state.busy,
                onDismiss,
                onPick = {
                    onAddLine(EditedLine(it, service))
                    onDismiss()
                },
                onInspect = onInspect,
                title = if (service) "Выбор услуги" else "Выбор детали",
                emptyText =
                    if (service) "В загруженной папке нет услуг. Обновите справочники."
                    else "В загруженной папке нет деталей. Обновите справочники.",
            )
        }
    }
}
