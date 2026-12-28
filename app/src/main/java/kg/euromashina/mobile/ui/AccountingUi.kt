package kg.euromashina.mobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kg.euromashina.mobile.data.*

/** Only the fields that 1C lets this user choose. An untouched field gets its default value from 1C. */
@Composable
fun AccountingEditor(value: InvoiceAccounting, fields: InvoiceFields, organization: String, references: Map<String,List<CatalogItem>>, onChange: (InvoiceAccounting)->Unit) {
    var choosing by remember { mutableStateOf("") }
    val visible = listOfNotNull("Catalog_Склады".takeIf { fields.warehouse }, "Catalog_БанковскиеСчета".takeIf { fields.bank })
    visible.forEach { entity ->
        val warehouse = entity == "Catalog_Склады"
        val id = if (warehouse) value.warehouse else value.bank
        val name = if (id.isBlank()) "по умолчанию" else references[entity].orEmpty().firstOrNull { it.id == id }?.name ?: "недоступен"
        OutlinedButton(onClick = { choosing = entity }, modifier = Modifier.fillMaxWidth().testTag(if (warehouse) "invoice-warehouse" else "invoice-bank")) {
            Text("${if (warehouse) "Склад" else "Банковский счёт"}: $name")
        }
    }
    if (choosing.isNotEmpty()) {
        val rows = references[choosing].orEmpty().filter { choosing != "Catalog_БанковскиеСчета" ||
            (it.attribute("Owner_Type").endsWith("Catalog_Организации") && (organization.isBlank() || it.attribute("Owner").equals(organization, true))) }
        ReferencePicker(rows, onDismiss = { choosing = "" }) { selected ->
            onChange(if (choosing == "Catalog_Склады") value.copy(warehouse = selected?.id.orEmpty()) else value.copy(bank = selected?.id.orEmpty()))
            choosing = ""
        }
    }
}

@Composable
private fun ReferencePicker(rows: List<CatalogItem>, onDismiss:()->Unit, onPick:(CatalogItem?)->Unit) {
    var query by rememberSaveable {mutableStateOf("")}
    Dialog(onDismissRequest=onDismiss,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize()) {Column(Modifier.safeDrawingPadding().fillMaxSize().padding(12.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("Выбор из 1С",style=MaterialTheme.typography.titleLarge);TextButton(onClick=onDismiss){Text("Закрыть")}}
            OutlinedTextField(query,{query=it},singleLine=true,label={Text("Поиск")},modifier=Modifier.fillMaxWidth())
            LazyColumn(Modifier.weight(1f)) {
                if(rows.isEmpty())item{Text("Нет доступных элементов. Обновите справочники на вкладке «Загрузка».")}
                item{Text("По умолчанию",modifier=Modifier.fillMaxWidth().clickable{onPick(null)}.padding(vertical=14.dp));HorizontalDivider()}
                items(rows.filter{it.name.contains(query,true)||it.code.contains(query,true)},key={it.id}){row->
                    Text(row.name,modifier=Modifier.fillMaxWidth().clickable{onPick(row)}.padding(vertical=14.dp))
                    HorizontalDivider()
                }
            }
        }}
    }
}
