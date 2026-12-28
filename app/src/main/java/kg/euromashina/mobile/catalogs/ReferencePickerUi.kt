package kg.euromashina.mobile.catalogs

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

/** A button with the chosen item. An empty [id] means the default value from 1C. */
@Composable
fun ReferenceField(label: String, id: String, all: List<CatalogItem>, available: List<CatalogItem>, tag: String, onChange: (String) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    val name = if (id.isBlank()) "по умолчанию" else all.firstOrNull { it.id == id }?.name ?: "недоступен"
    OutlinedButton(onClick = { choosing = true }, modifier = Modifier.fillMaxWidth().testTag(tag)) { Text("$label: $name") }
    if (choosing) ReferencePicker(available, onDismiss = { choosing = false }) { selected ->
        onChange(selected?.id.orEmpty())
        choosing = false
    }
}
