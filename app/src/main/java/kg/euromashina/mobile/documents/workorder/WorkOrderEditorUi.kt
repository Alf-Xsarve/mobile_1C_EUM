package kg.euromashina.mobile.documents.workorder

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import kg.euromashina.mobile.AppState
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.CatalogKind
import kg.euromashina.mobile.catalogs.CatalogPickerDialog
import kg.euromashina.mobile.catalogs.bankaccounts.BankAccountField
import kg.euromashina.mobile.catalogs.contracts.ContractPickerDialog
import kg.euromashina.mobile.catalogs.contracts.ContractState
import kg.euromashina.mobile.catalogs.nomenclature.invoiceCatalog
import kg.euromashina.mobile.catalogs.warehouses.WarehouseField
import kg.euromashina.mobile.common.money
import kg.euromashina.mobile.common.parseDecimal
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
        androidx.activity.compose.BackHandler { product = null }
        Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (serviceSection) "Работа / услуга" else "Деталь для ремонта",style = MaterialTheme.typography.titleLarge)
            Text(editingItem.name,style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(quantity,{quantity=it},label={Text("Количество")},singleLine=true,
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth().testTag("invoice-line-quantity"))
            OutlinedTextField(manualPrice,{manualPrice=it},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),label={Text("Цена, KGS")},
                modifier=Modifier.fillMaxWidth().testTag("invoice-line-price"))
            val q = parseDecimal(quantity)
            val enteredPrice=parseDecimal(manualPrice)
            if(q!=null && enteredPrice!=null) Text("Сумма: ${(q*enteredPrice).money()} KGS")
            Button(onClick={
                if(q!=null && enteredPrice!=null) {
                    val index=editIndex
                    // Старые черновики сохраняют описание работы и признак часов, новые строки их не содержат.
                    val previous=index?.let { (if(serviceSection)services else lines).getOrNull(it) }
                    val line=WorkOrderLine(editingItem,q,enteredPrice,previous?.workDescription.orEmpty(),previous?.hourly==true)
                    if(serviceSection) services=if(index==null)services+line else services.mapIndexed { i,old->if(i==index)line else old }
                    else lines=if(index==null)lines+line else lines.mapIndexed { i,old->if(i==index)line else old }
                    product=null
                }
            },enabled=q!=null && q>BigDecimal.ZERO && q.scale()<=3 && enteredPrice!=null && enteredPrice>=BigDecimal.ZERO && enteredPrice.scale()<=2,modifier=Modifier.fillMaxWidth()) {Text(if(editIndex==null)"Добавить" else "Сохранить строку")}
            TextButton(onClick={product=null}){Text("Отмена")}
        }
        return
    }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text(if(existing==null)"Новый заказ-наряд" else "Изменение заказ-наряда",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
        OutlinedTextField(date,{date=it},label={Text("Дата, ГГГГ-ММ-ДД")},singleLine=true,modifier=Modifier.fillMaxWidth())
        OutlinedButton(onClick={customerPicker=true},enabled=!state.busy,modifier=Modifier.fillMaxWidth()) {Text(customer?.name?:"Выбрать контрагента")}
        if(state.invoiceFields.contract) OutlinedButton(onClick={contractPicker=true},enabled=customer!=null && !state.busy,modifier=Modifier.fillMaxWidth().testTag("invoice-contract")){Text("Договор: ${contract?.name ?: "по умолчанию"}")}
        OutlinedTextField(vehicle,{vehicle=it},label={Text("Госномер автомобиля")},singleLine=true,modifier=Modifier.fillMaxWidth().testTag("invoice-vehicle"))
        OutlinedTextField(repair,{repair=it},label={Text("Описание ремонта / назначение услуг")},modifier=Modifier.fillMaxWidth().testTag("invoice-repair"))
        if (state.invoiceFields.warehouse) WarehouseField(accounting.warehouse, state.references) { accounting = accounting.copy(warehouse = it) }
        if (state.invoiceFields.bank) {
            val organization = contract?.takeIf { state.invoiceFields.contract }?.attribute("Организация_Key").orEmpty().ifBlank { state.invoiceFields.organization }
            BankAccountField(accounting.bank, organization, state.references) { accounting = accounting.copy(bank = it) }
        }
        for ((section,rows) in listOf(false to lines,true to services)) {
            Text(if(section)"Услуги" else "Детали для ремонта",fontWeight=FontWeight.Bold)
            rows.forEachIndexed { index,line->
                OutlinedCard(Modifier.fillMaxWidth()) {Column(Modifier.padding(10.dp)) {
                    Text(line.workDescription.ifBlank {line.item.name})
                    Text("${line.quantity.toPlainString()} ${if(line.hourly)"ч" else "ед."} × ${line.price.money()} = ${line.total.money()} KGS")
                    Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick={serviceSection=section;editIndex=index;quantity=line.quantity.toPlainString();manualPrice=line.price.toPlainString();product=line.item},enabled=!state.busy){Text("Изменить")}
                        TextButton(onClick={if(section)services=services.filterIndexed{i,_->i!=index} else lines=lines.filterIndexed{i,_->i!=index}},enabled=!state.busy){Text("Убрать")}
                    }
                }}
            }
            OutlinedButton(onClick={serviceSection=section;editIndex=null;productPicker=true},enabled=!state.busy,modifier=Modifier.fillMaxWidth()) {Text(if(section)"Добавить услугу" else "Добавить деталь")}
        }
        OutlinedTextField(comment,{comment=it},label={Text("Комментарий")},modifier=Modifier.fillMaxWidth())
        val invoice=snapshot()
        Text("Итого: ${invoice.total.money()} KGS",style=MaterialTheme.typography.titleLarge)
        Text("Когда закончите работу, закройте заказ-наряд: в 1С будет создан счёт на оплату.",style=MaterialTheme.typography.bodySmall)
        error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
        Button(onClick={runCatching { java.time.LocalDate.parse(date); invoice.validate() }.onSuccess{onSave(invoice)}.onFailure{error=it.message?:"Проверьте данные"}},enabled=!state.busy,modifier=Modifier.fillMaxWidth()){Text("Сохранить")}
        TextButton(onClick=onCancel,enabled=!state.busy,modifier=Modifier.fillMaxWidth()){Text("Отмена")}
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
