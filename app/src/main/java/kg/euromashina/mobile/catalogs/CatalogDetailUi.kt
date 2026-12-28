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
fun CatalogDetailDialog(
    detail: CatalogDetailState,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onPick: ((CatalogItem) -> Unit)? = null,
) {
    // Keys of the opened table parts and rows, from the outer one to the inner one.
    var navigation by rememberSaveable(detail.item.id) { mutableStateOf(emptyList<String>()) }
    var query by rememberSaveable(detail.item.id) { mutableStateOf("") }
    val fields = navigation.fold(detail.fields) { rows, key -> rows.firstOrNull { it.key == key }?.children.orEmpty() }
    val visible = fields.filter { (it.title + " " + it.value).contains(query, ignoreCase = true) }
    val open: (List<String>) -> Unit = { keys ->
        navigation = keys
        query = ""
    }
    val title = when {
        detail.item.isFolder -> "Карточка группы"
        detail.kind == CatalogKind.PRODUCTS -> "Карточка товара"
        else -> "Карточка контрагента"
    }
    FullScreenDialog(title, onDismiss, closeTag = "catalog-detail-close", actions = {
        IconButton(onClick = onRefresh, enabled = !detail.loading) { EuroIcon(R.drawable.ic_refresh, "Обновить карточку") }
    }) {
        BackHandler(enabled = navigation.isNotEmpty()) { open(navigation.dropLast(1)) }
        if (detail.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(
            Modifier.weight(1f).testTag("catalog-detail"),
            contentPadding = PaddingValues(bottom = Dimens.screen),
        ) {
            item {
                Column(
                    Modifier.padding(horizontal = Dimens.screen, vertical = Dimens.small),
                    verticalArrangement = Arrangement.spacedBy(Dimens.small),
                ) {
                    DetailHeader(detail)
                    if (navigation.isNotEmpty()) {
                        SecondButton("Назад к реквизитам", { open(navigation.dropLast(1)) }, icon = R.drawable.ic_back)
                    }
                    SearchField(query, { query = it }, "Поиск по реквизитам")
                }
            }
            if (visible.isEmpty() && !detail.loading) item {
                if (query.isNotBlank()) EmptyNote(R.drawable.ic_search, "Ничего не найдено", "Измените запрос.")
                else EmptyNote(R.drawable.ic_info, "Других реквизитов нет", "Если их не хватает, обновите карточку.")
            }
            items(visible, key = { it.key }) { field -> DetailRow(field) { open(navigation + field.key) } }
        }
        if (onPick != null && !detail.item.isFolder) BottomPanel {
            MainButton(
                if (detail.kind == CatalogKind.PRODUCTS) "Выбрать товар" else "Выбрать контрагента",
                { onPick(detail.item) },
                Modifier.fillMaxWidth().testTag("catalog-detail-pick"),
                !detail.loading,
            )
        }
    }
}

@Composable
private fun DetailHeader(detail: CatalogDetailState) {
    val source = when {
        detail.updatedAt == 0L -> "Данные из телефона"
        detail.cached -> "Сохранённая копия · ${catalogTime(detail.updatedAt)}"
        else -> "Получено из 1С · ${catalogTime(detail.updatedAt)}"
    }
    Text(detail.item.name, style = MaterialTheme.typography.headlineSmall)
    if (detail.item.subtitle.isNotBlank()) Text(detail.item.subtitle, style = MaterialTheme.typography.bodyMedium)
    if (detail.groupName.isNotBlank()) Hint("Группа: ${detail.groupName}")
    Hint(source)
    detail.error?.let { ErrorNote(it) }
    detail.issues.forEach { Hint(it) }
}

/** A field with nested data opens them, any other value can be selected and copied. */
@Composable
private fun DetailRow(field: DetailField, onOpen: () -> Unit) {
    val nested = field.children.isNotEmpty()
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (nested) Modifier.clickable(onClick = onOpen) else Modifier)
            .heightIn(min = Dimens.mainButton)
            .padding(horizontal = Dimens.screen, vertical = Dimens.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Hint(field.title)
            if (nested) Text(field.value, style = MaterialTheme.typography.bodyLarge)
            else SelectionContainer { Text(field.value, style = MaterialTheme.typography.bodyLarge) }
        }
        if (nested) EuroIcon(R.drawable.ic_chevron_right, tint = MaterialTheme.colorScheme.primary)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
