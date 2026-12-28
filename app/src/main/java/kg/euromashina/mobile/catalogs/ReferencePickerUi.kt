package kg.euromashina.mobile.catalogs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import kg.euromashina.mobile.R
import kg.euromashina.mobile.common.theme.*

/** A field with the chosen item. An empty [id] means the default value from 1C. */
@Composable
fun ReferenceField(
    label: String,
    id: String,
    all: List<CatalogItem>,
    available: List<CatalogItem>,
    tag: String,
    emptyLabel: String,
    onChange: (String) -> Unit,
) {
    var choosing by remember { mutableStateOf(false) }
    val name =
        if (id.isBlank()) emptyLabel
        else all.firstOrNull { it.id == id }?.name ?: "Недоступен, выберите другой"
    PickerField(label, name, { choosing = true }, Modifier.testTag(tag))
    if (choosing) ReferencePicker(label, emptyLabel, available, onDismiss = { choosing = false }) { selected ->
        onChange(selected?.id.orEmpty())
        choosing = false
    }
}

@Composable
private fun ReferencePicker(title: String, emptyLabel: String, rows: List<CatalogItem>, onDismiss: () -> Unit, onPick: (CatalogItem?) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val found = rows.filter { it.name.contains(query, ignoreCase = true) || it.code.contains(query, ignoreCase = true) }
    FullScreenDialog(title, onDismiss) {
        SearchField(
            query,
            { query = it },
            "Название или код",
            Modifier.padding(horizontal = Dimens.screen, vertical = Dimens.small),
        )
        LazyColumn(Modifier.weight(1f)) {
            item { ReferenceRow(emptyLabel) { onPick(null) } }
            items(found, key = { it.id }) { row -> ReferenceRow(row.name) { onPick(row) } }
            if (found.isEmpty()) item {
                if (rows.isEmpty()) {
                    EmptyNote(R.drawable.ic_catalog, "Выбирать пока не из чего", "Обновите справочники на вкладке «Загрузка».")
                } else {
                    EmptyNote(R.drawable.ic_search, "Ничего не найдено", "Измените запрос.")
                }
            }
        }
    }
}

@Composable
private fun ReferenceRow(name: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = Dimens.mainButton)
            .padding(horizontal = Dimens.screen, vertical = Dimens.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) { Text(name, style = MaterialTheme.typography.bodyLarge) }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
