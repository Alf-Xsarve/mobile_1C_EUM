package kg.euromashina.mobile.catalogs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogDetailDialog(detail: CatalogDetailState, onDismiss: () -> Unit, onRefresh: () -> Unit, onPick: ((CatalogItem) -> Unit)? = null) {
    var navigation by rememberSaveable(detail.item.id) { mutableStateOf(emptyList<String>()) }
    var query by rememberSaveable(detail.item.id) { mutableStateOf("") }
    val fields = navigation.fold(detail.fields) { rows, key -> rows.firstOrNull { it.key == key }?.children.orEmpty() }
    val visible = fields.filter { (it.title + " " + it.value).contains(query, ignoreCase = true) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            BackHandler(enabled = navigation.isNotEmpty()) { navigation = navigation.dropLast(1); query = "" }
            Column(Modifier.safeDrawingPadding().imePadding().fillMaxSize()) {
                TopAppBar(title = { Text(if (detail.item.isFolder) "Карточка группы" else if (detail.kind == CatalogKind.PRODUCTS) "Карточка товара" else "Карточка контрагента", maxLines = 2) },
                    actions = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("catalog-detail-close")) { Text("Закрыть") } })
                if (detail.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp).testTag("catalog-detail"), verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 20.dp)) {
                    item {
                        Text(detail.item.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        if (detail.item.subtitle.isNotBlank()) Text(detail.item.subtitle, style = MaterialTheme.typography.bodyMedium)
                        if (detail.groupName.isNotBlank()) Text("Группа: ${detail.groupName}", style = MaterialTheme.typography.bodySmall)
                        Text(if (detail.updatedAt == 0L) "Локальные данные" else
                            "${if (detail.cached) "Сохранённая копия" else "Получено из 1С"} · ${catalogTime(detail.updatedAt)}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (detail.error != null) item { Text(detail.error, color = MaterialTheme.colorScheme.error) }
                    detail.issues.forEach { issue -> item { Text(issue, style = MaterialTheme.typography.bodySmall) } }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (navigation.isNotEmpty()) OutlinedButton(onClick = { navigation = navigation.dropLast(1); query = "" }) { Text("Назад к реквизитам") }
                            OutlinedButton(onClick = onRefresh, enabled = !detail.loading) { Text("Обновить карточку") }
                        }
                    }
                    item { OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
                        label = { Text("Поиск по реквизитам") }, modifier = Modifier.fillMaxWidth()) }
                    if (visible.isEmpty() && !detail.loading) item { Text("Дополнительных реквизитов нет или они ещё не загружены.") }
                    items(visible, key = { it.key }) { field ->
                        OutlinedCard(Modifier.fillMaxWidth().then(if (field.children.isNotEmpty()) Modifier.clickable {
                            navigation = navigation + field.key; query = ""
                        } else Modifier)) {
                            Column(Modifier.padding(12.dp)) {
                                Text(field.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                if (field.children.isEmpty()) SelectionContainer { Text(field.value) }
                                else Text("${field.value}  ›", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                if (onPick != null && !detail.item.isFolder) Button(onClick = { onPick(detail.item) }, enabled = !detail.loading,
                    modifier = Modifier.padding(16.dp).fillMaxWidth().testTag("catalog-detail-pick")) { Text(if (detail.kind == CatalogKind.PRODUCTS) "Выбрать товар" else "Выбрать контрагента") }
            }
        }
    }
}
