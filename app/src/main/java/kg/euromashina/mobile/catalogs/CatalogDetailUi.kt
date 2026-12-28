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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import kg.euromashina.mobile.R
import kg.euromashina.mobile.common.theme.*

@Composable
fun CatalogDetailDialog(detail: CatalogDetailState, onDismiss: () -> Unit, onRefresh: () -> Unit, onPick: ((CatalogItem) -> Unit)? = null) {
    var navigation by rememberSaveable(detail.item.id) { mutableStateOf(emptyList<String>()) }
    var query by rememberSaveable(detail.item.id) { mutableStateOf("") }
    val fields = navigation.fold(detail.fields) { rows, key -> rows.firstOrNull { it.key == key }?.children.orEmpty() }
    val visible = fields.filter { (it.title + " " + it.value).contains(query, ignoreCase = true) }
    FullScreenDialog(if (detail.item.isFolder) "Карточка группы" else if (detail.kind == CatalogKind.PRODUCTS) "Карточка товара" else "Карточка контрагента",
        onDismiss, closeTag = "catalog-detail-close", actions = {
            IconButton(onClick = onRefresh, enabled = !detail.loading) { EuroIcon(R.drawable.ic_refresh, "Обновить карточку") }
        }) {
        BackHandler(enabled = navigation.isNotEmpty()) { navigation = navigation.dropLast(1); query = "" }
        if (detail.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(Modifier.weight(1f).testTag("catalog-detail"), contentPadding = PaddingValues(bottom = Dimens.screen)) {
            item {
                Column(Modifier.padding(horizontal = Dimens.screen, vertical = Dimens.small), verticalArrangement = Arrangement.spacedBy(Dimens.small)) {
                    Text(detail.item.name, style = MaterialTheme.typography.headlineSmall)
                    if (detail.item.subtitle.isNotBlank()) Text(detail.item.subtitle, style = MaterialTheme.typography.bodyMedium)
                    if (detail.groupName.isNotBlank()) Hint("Группа: ${detail.groupName}")
                    Hint(if (detail.updatedAt == 0L) "Данные из телефона" else
                        "${if (detail.cached) "Сохранённая копия" else "Получено из 1С"} · ${catalogTime(detail.updatedAt)}")
                    detail.error?.let { ErrorNote(it) }
                    detail.issues.forEach { Hint(it) }
                    if (navigation.isNotEmpty()) SecondButton("Назад к реквизитам", { navigation = navigation.dropLast(1); query = "" }, icon = R.drawable.ic_back)
                    OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true, leadingIcon = { EuroIcon(R.drawable.ic_search) },
                        placeholder = { Text("Поиск по реквизитам") }, modifier = Modifier.fillMaxWidth())
                }
            }
            if (visible.isEmpty() && !detail.loading) item {
                if (query.isNotBlank()) EmptyNote(R.drawable.ic_search, "Ничего не найдено", "Измените запрос.")
                else EmptyNote(R.drawable.ic_info, "Других реквизитов нет", "Если их не хватает, обновите карточку.")
            }
            items(visible, key = { it.key }) { field ->
                Row(Modifier.fillMaxWidth().then(if (field.children.isNotEmpty()) Modifier.clickable { navigation = navigation + field.key; query = "" } else Modifier)
                    .heightIn(min = Dimens.mainButton).padding(horizontal = Dimens.screen, vertical = Dimens.small), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Hint(field.title)
                        if (field.children.isEmpty()) SelectionContainer { Text(field.value, style = MaterialTheme.typography.bodyLarge) }
                        else Text(field.value, style = MaterialTheme.typography.bodyLarge)
                    }
                    if (field.children.isNotEmpty()) EuroIcon(R.drawable.ic_chevron_right, tint = MaterialTheme.colorScheme.primary)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        if (onPick != null && !detail.item.isFolder) BottomPanel {
            MainButton(if (detail.kind == CatalogKind.PRODUCTS) "Выбрать товар" else "Выбрать контрагента", { onPick(detail.item) },
                Modifier.fillMaxWidth().testTag("catalog-detail-pick"), !detail.loading)
        }
    }
}
