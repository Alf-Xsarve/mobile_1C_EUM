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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import java.math.BigDecimal
import kg.euromashina.mobile.AppState
import kg.euromashina.mobile.R
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.CatalogKind
import kg.euromashina.mobile.catalogs.CatalogPickerDialog
import kg.euromashina.mobile.catalogs.bankaccounts.BankAccountField
import kg.euromashina.mobile.catalogs.contracts.ContractPickerDialog
import kg.euromashina.mobile.catalogs.contracts.ContractState
import kg.euromashina.mobile.catalogs.nomenclature.invoiceCatalog
import kg.euromashina.mobile.catalogs.warehouses.WarehouseField
import kg.euromashina.mobile.common.displayMoney
import kg.euromashina.mobile.common.parseDecimal
import kg.euromashina.mobile.common.theme.*
import kg.euromashina.mobile.documents.invoice.InvoiceAccounting

@Composable
fun WorkOrderEditor(state: AppState, existing: WorkOrder?, onLoadContracts: (CatalogItem) -> Unit,
    onInspect: (CatalogKind,CatalogItem,((CatalogItem)->Unit)?) -> Unit,
    onCancel: () -> Unit, onSave: (WorkOrder) -> Unit) {
    var draft by rememberSaveable { mutableStateOf(WorkOrderJson.encode(existing ?: WorkOrder(customer = CatalogItem("",""),lines = emptyList()))) }
    val initial = remember { WorkOrderJson.decode(draft) }
    var customer by remember { mutableStateOf(initial.customer.takeIf { it.id.isNotBlank() }) }
    var contract by remember { mutableStateOf(initial.contract) }
    var accounting by remember { mutableStateOf(initial.accounting) }
    var vehicle by remember { mutableStateOf(initial.vehiclePlate) }
    var repair by remember { mutableStateOf(initial.repairDescription) }
    var date by remember { mutableStateOf(initial.date.take(10)) }
    var comment by remember { mutableStateOf(initial.comment) }
    var lines by remember { mutableStateOf(initial.lines) }
    var services by remember { mutableStateOf(initial.services) }
    var customerPicker by remember { mutableStateOf(false) }
    var contractPicker by remember { mutableStateOf(false) }
    var productPicker by remember { mutableStateOf(false) }
    var serviceSection by rememberSaveable { mutableStateOf(false) }
    var product by remember { mutableStateOf<CatalogItem?>(null) }
    var editIndex by remember { mutableStateOf<Int?>(null) }
    var manualPrice by rememberSaveable { mutableStateOf("") }
    var quantity by rememberSaveable { mutableStateOf("1") }
    var error by remember { mutableStateOf<String?>(null) }
    fun snapshot() = initial.copy(customer = customer ?: CatalogItem("",""),contract = contract,accounting = accounting,
        vehiclePlate = vehicle.trim(),repairDescription = repair.trim(),date = "${date}T00:00:00",comment = comment,
        lines = lines, services = services, status = WorkOrderStatus.DRAFT, exchangePayload = "")
    LaunchedEffect(customer?.id,state.invoiceFields.contract) { if(state.invoiceFields.contract) customer?.let(onLoadContracts) }
    LaunchedEffect(customer,contract,accounting,vehicle,repair,date,comment,lines,services) { draft = WorkOrderJson.encode(snapshot()) }
    val editingItem = product
    if (editingItem != null) {
        BackHandler { product = null }
        val q = parseDecimal(quantity)
        val enteredPrice = parseDecimal(manualPrice)
        val quantityReady = q != null && q > BigDecimal.ZERO && q.scale() <= 3
        val priceReady = enteredPrice != null && enteredPrice >= BigDecimal.ZERO && enteredPrice.scale() <= 2
        Column(Modifier.fillMaxSize()) {
            ScreenBar(if (serviceSection) "Услуга" else "Деталь для ремонта", { product = null }, closeLabel = "Назад к заказ-наряду", closeIcon = R.drawable.ic_back)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(Dimens.screen), verticalArrangement = Arrangement.spacedBy(Dimens.gap)) {
                Text(editingItem.name, style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(quantity, { quantity = it }, label = { Text("Количество") }, singleLine = true, isError = quantity.isNotBlank() && !quantityReady,
                    supportingText = if (quantity.isNotBlank() && !quantityReady) ({ Text("Больше нуля, не более трёх знаков после запятой") }) else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().testTag("invoice-line-quantity"))
                OutlinedTextField(manualPrice, { manualPrice = it }, label = { Text("Цена, сом") }, singleLine = true, isError = manualPrice.isNotBlank() && !priceReady,
                    supportingText = if (manualPrice.isNotBlank() && !priceReady) ({ Text("Не меньше нуля, не более двух знаков после запятой") }) else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().testTag("invoice-line-price"))
                if (q != null && enteredPrice != null && quantityReady && priceReady) Text("Сумма: ${(q * enteredPrice).displayMoney()}", style = MaterialTheme.typography.titleMedium)
            }
            BottomPanel {
                MainButton(if (editIndex == null) "Добавить" else "Сохранить строку", onClick = {
                    if (q != null && enteredPrice != null) {
                        val index = editIndex
                        // Старые черновики сохраняют описание работы и признак часов, новые строки их не содержат.
                        val previous = index?.let { (if (serviceSection) services else lines).getOrNull(it) }
                        val line = WorkOrderLine(editingItem, q, enteredPrice, previous?.workDescription.orEmpty(), previous?.hourly == true)
                        fun List<WorkOrderLine>.put() = if (index == null) this + line else mapIndexed { i, old -> if (i == index) line else old }
                        if (serviceSection) services = services.put() else lines = lines.put()
                        product = null
                    }
                }, enabled = quantityReady && priceReady, modifier = Modifier.fillMaxWidth())
            }
        }
        return
    }
    val order = snapshot()
    val opened = rememberSaveable { WorkOrderJson.encode(order) }
    var leaving by remember { mutableStateOf(false) }
    val leave = { if (WorkOrderJson.encode(snapshot()) == opened) onCancel() else leaving = true }
    BackHandler(enabled = !state.busy) { leave() }
    if (leaving) AlertDialog(onDismissRequest = { leaving = false }, title = { Text("Выйти без сохранения?") },
        text = { Text("Изменения в заказ-наряде пропадут.") },
        confirmButton = { TextButton(onClick = onCancel, modifier = Modifier.testTag("editor-discard")) { Text("Выйти") } },
        dismissButton = { TextButton(onClick = { leaving = false }) { Text("Остаться") } })
    Column(Modifier.fillMaxSize()) {
        ScreenBar(if (existing == null) "Новый заказ-наряд" else "Изменение заказ-наряда", leave, closeLabel = "Отмена", closeTag = "editor-cancel", enabled = !state.busy)
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Dimens.screen, vertical = Dimens.small),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap)) {
            OutlinedTextField(vehicle, { vehicle = it }, label = { Text("Госномер") }, singleLine = true, textStyle = MaterialTheme.typography.titleLarge,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters), modifier = Modifier.fillMaxWidth().testTag("invoice-vehicle"))
            PickerField("Контрагент", customer?.name ?: "Выбрать контрагента", { customerPicker = true }, enabled = !state.busy, chosen = customer != null)
            if (state.invoiceFields.contract) PickerField("Договор", contract?.name ?: "По умолчанию", { contractPicker = true },
                Modifier.testTag("invoice-contract"), enabled = customer != null && !state.busy)
            OutlinedTextField(repair, { repair = it }, label = { Text("Описание ремонта") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth().testTag("invoice-repair"))
            DateField("Дата", date, { date = it }, Modifier.testTag("invoice-date"), enabled = !state.busy)
            if (state.invoiceFields.warehouse) WarehouseField(accounting.warehouse, state.references) { accounting = accounting.copy(warehouse = it) }
            if (state.invoiceFields.bank) {
                val organization = contract?.takeIf { state.invoiceFields.contract }?.attribute("Организация_Key").orEmpty().ifBlank { state.invoiceFields.organization }
                BankAccountField(accounting.bank, organization, state.references) { accounting = accounting.copy(bank = it) }
            }
            for ((section, rows) in listOf(false to lines, true to services)) {
                SectionTitle(if (section) "Услуги" else "Детали для ремонта", Modifier.padding(top = Dimens.small))
                rows.forEachIndexed { index, line ->
                    Panel {
                        LineRow(line, Modifier.padding(start = Dimens.gap, end = Dimens.gap, top = Dimens.gap))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = {
                                serviceSection = section; editIndex = index; quantity = line.quantity.toPlainString().replace('.', ',')
                                manualPrice = line.price.toPlainString().replace('.', ','); product = line.item
                            }, enabled = !state.busy) { Text("Изменить") }
                            TextButton(onClick = {
                                if (section) services = services.filterIndexed { i, _ -> i != index } else lines = lines.filterIndexed { i, _ -> i != index }
                            }, enabled = !state.busy, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Убрать") }
                        }
                    }
                }
                SecondButton(if (section) "Добавить услугу" else "Добавить деталь", { serviceSection = section; editIndex = null; productPicker = true },
                    Modifier.fillMaxWidth(), !state.busy, R.drawable.ic_add)
            }
            OutlinedTextField(comment, { comment = it }, label = { Text("Комментарий") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth())
            Hint("Когда закончите работу, закройте заказ-наряд: в 1С будет создан счёт на оплату.")
        }
        BottomPanel {
            error?.let { ErrorNote(it) }
            val save = { runCatching { java.time.LocalDate.parse(date); order.validate() }
                .onSuccess { onSave(order) }.onFailure { error = it.message ?: "Проверьте данные" }; Unit }
            // With a large font the sum and the button do not fit in one line.
            if (LocalDensity.current.fontScale > 1.3f) {
                OrderTotal(order.total)
                MainButton("Сохранить", save, Modifier.fillMaxWidth(), !state.busy)
            } else Row(horizontalArrangement = Arrangement.spacedBy(Dimens.gap), verticalAlignment = Alignment.CenterVertically) {
                OrderTotal(order.total, Modifier.weight(1f))
                MainButton("Сохранить", save, Modifier.weight(1f), !state.busy)
            }
        }
    }
    if(customerPicker) CatalogPickerDialog(CatalogKind.CUSTOMERS,state.customers,!state.busy,{customerPicker=false},onPick={
        if(customer?.id!=it.id){contract=null;accounting=InvoiceAccounting()};customer=it;customerPicker=false
    },onInspect=onInspect)
    if(contractPicker) customer?.let { selected -> ContractPickerDialog(selected.name,state.contracts.takeIf{it.customerId==selected.id}?:ContractState(selected.id,loading=true),!state.busy,
        onRefresh={onLoadContracts(selected)},onPick={item->
            contract=item
            accounting=accounting.copy(bank="")
            contractPicker=false
        },onDismiss={contractPicker=false}) }
    if(productPicker) CatalogPickerDialog(CatalogKind.PRODUCTS,remember(state.products,serviceSection){invoiceCatalog(state.products,serviceSection)},!state.busy,{productPicker=false},onPick={
        product=it;quantity="1";manualPrice="";productPicker=false
    },onInspect=onInspect,title=if(serviceSection)"Выбор услуги" else "Выбор детали",
        emptyText=if(serviceSection)"В загруженной папке нет услуг. Обновите справочники." else "В загруженной папке нет деталей. Обновите справочники.")
}
