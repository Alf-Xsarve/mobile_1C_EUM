package kg.euromashina.mobile.catalogs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kg.euromashina.mobile.AppState
import kg.euromashina.mobile.R
import kg.euromashina.mobile.common.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

fun catalogTime(time: Long): String = if (time == 0L) "ещё не выполнялась" else
    Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))

@Composable
fun CatalogScreen(state: AppState, onOpen: (CatalogKind, CatalogItem) -> Unit) {
    var kindName by rememberSaveable { mutableStateOf(CatalogKind.PRODUCTS.name) }
    val kind = CatalogKind.valueOf(kindName)
    val holder = rememberSaveableStateHolder()
    val productCount = remember(state.products) { state.products.count { !it.isFolder } }
    val customerCount = remember(state.customers) { state.customers.count { !it.isFolder } }
    Column(Modifier.padding(horizontal = Dimens.small).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Dimens.tiny)) {
        SwitchTabs(listOf("Товары ($productCount)" to "catalog-products", "Контрагенты ($customerCount)" to "catalog-customers"),
            if (kind == CatalogKind.PRODUCTS) 0 else 1, { kindName = (if (it == 0) CatalogKind.PRODUCTS else CatalogKind.CUSTOMERS).name })
        holder.SaveableStateProvider(kind.name) {
            CatalogBrowser(kind, if (kind == CatalogKind.PRODUCTS) state.products else state.customers,
                enabled = !state.busy, onOpen = { onOpen(kind, it) }, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun CompactCatalogSearch(kind: CatalogKind, value: String, onChange: (String) -> Unit, onSearch: () -> Unit, modifier: Modifier = Modifier) {
    BasicTextField(value = value, onValueChange = onChange, singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        modifier = modifier.height(42.dp).testTag("catalog-search").semantics { contentDescription = "Поиск по всему справочнику" },
        decorationBox = { inner ->
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerLowest, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                Row(Modifier.fillMaxSize().padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    EuroIcon(R.drawable.ic_search, modifier = Modifier.padding(end = Dimens.small).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty()) Text(if (kind == CatalogKind.PRODUCTS) "Название, код, артикул" else "Название, код, ИНН",
                            style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        inner()
                    }
                    if (value.isNotEmpty()) Box(Modifier.width(Dimens.touch).fillMaxHeight().clickable(role = Role.Button) { onChange("") }
                        .semantics { contentDescription = "Очистить поиск" }, contentAlignment = Alignment.Center) { EuroIcon(R.drawable.ic_close, modifier = Modifier.size(20.dp)) }
                }
            }
        })
}

@Composable
fun CatalogBrowser(
    kind: CatalogKind,
    entries: List<CatalogItem>,
    enabled: Boolean,
    onOpen: (CatalogItem) -> Unit,
    modifier: Modifier = Modifier,
    onPick: ((CatalogItem) -> Unit)? = null,
    emptyText: String? = null,
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var showPath by remember { mutableStateOf(false) }
    var folderId by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var limit by rememberSaveable(folderId, query) { mutableIntStateOf(50) }
    val index by produceState<CatalogIndex?>(null, entries) {
        value = null
        value = withContext(Dispatchers.Default) { CatalogIndex(entries) }
    }
    val page by produceState<CatalogPage?>(null, index, folderId, query, limit) {
        value = null
        val ready = index ?: return@produceState
        if (query.isNotBlank()) delay(120)
        value = withContext(Dispatchers.Default) { ready.page(folderId, query, limit) }
    }
    val path = index?.path(folderId).orEmpty()
    val listState = rememberLazyListState()
    var lastLocation by rememberSaveable { mutableStateOf("$folderId|$query") }
    LaunchedEffect(folderId, query) {
        val key = "$folderId|$query"
        if (lastLocation != key) { lastLocation = key; listState.scrollToItem(0) }
    }
    LaunchedEffect(index) { if (index != null && folderId.isNotBlank() && path.isEmpty()) folderId = "" }
    BackHandler(enabled = folderId.isNotBlank() || query.isNotBlank()) {
        if (query.isNotBlank()) query = "" else folderId = path.dropLast(1).lastOrNull()?.id.orEmpty()
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val current = page
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box {
                IconButton(onClick = { showPath = true }, modifier = Modifier.testTag("catalog-path")) {
                    EuroIcon(R.drawable.ic_folder, "Папки справочника", tint = MaterialTheme.colorScheme.primary)
                }
                DropdownMenu(expanded = showPath, onDismissRequest = { showPath = false }) {
                    DropdownMenuItem(text = { Text("Корень справочника") }, modifier = Modifier.testTag("catalog-root"),
                        onClick = { folderId = ""; query = ""; showPath = false })
                    path.forEach { folder ->
                        DropdownMenuItem(text = { Text(folder.name) }, onClick = { folderId = folder.id; query = ""; showPath = false })
                    }
                    if (current != null) Text("Показано ${current.items.size} из ${current.total}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(Dimens.gap))
                }
            }
            CompactCatalogSearch(kind, query, { query = it }, { focusManager.clearFocus(); keyboard?.hide() }, Modifier.weight(1f))
        }
        // Shows where the list is and leads one folder up, like the system "back".
        if (path.isNotEmpty() && query.isBlank()) Row(Modifier.fillMaxWidth().testTag("catalog-up").clickable(role = Role.Button, onClickLabel = "На папку выше") {
            folderId = path.dropLast(1).lastOrNull()?.id.orEmpty()
        }.heightIn(min = Dimens.touch).padding(horizontal = Dimens.gap), horizontalArrangement = Arrangement.spacedBy(Dimens.gap), verticalAlignment = Alignment.CenterVertically) {
            EuroIcon(R.drawable.ic_back, tint = MaterialTheme.colorScheme.primary)
            Text(path.last().name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (current == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("catalog-list").semantics { contentDescription = if (current == null) "Загрузка списка" else "Показано ${current.items.size} из ${current.total}" }, state = listState,
            contentPadding = PaddingValues(bottom = 8.dp)) {
            if (current != null && current.total == 0) item {
                if (entries.isEmpty()) EmptyNote(R.drawable.ic_download, if (emptyText == null) "Справочник ещё не загружен" else "Список пуст",
                    emptyText ?: "Откройте вкладку «Загрузка» и нажмите «Загрузить из 1С».")
                else if (query.isNotBlank()) EmptyNote(R.drawable.ic_search, "Ничего не найдено", "Поиск идёт по всем папкам. Проверьте название или код.")
                else EmptyNote(R.drawable.ic_folder, "Эта папка пуста", null)
            }
            items(current?.items.orEmpty(), key = { it.id }) { item ->
                Column(Modifier.fillMaxWidth().testTag("catalog-item-${item.id}")
                    .clickable(enabled = enabled) {
                        focusManager.clearFocus(force = true)
                        keyboard?.hide()
                        if (item.isFolder) { folderId = item.id; query = "" }
                        else if (onPick != null) onPick(item) else onOpen(item)
                    }) {
                    Row(Modifier.heightIn(min = 52.dp).padding(start = Dimens.tiny, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (item.isFolder) EuroIcon(R.drawable.ic_folder, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = Dimens.gap).size(24.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.bodyLarge, lineHeight = 20.sp, fontWeight = FontWeight.Medium,
                                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("catalog-name-${item.id}"))
                            val subtitle = listOf(if (item.isFolder) "Папка" else "", item.subtitle).filter { it.isNotBlank() }.joinToString(" · ")
                            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, lineHeight = 17.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box(Modifier.size(Dimens.touch).testTag("catalog-info-${item.id}")
                            .clickable(enabled = enabled, role = Role.Button) { focusManager.clearFocus(force = true); keyboard?.hide(); onOpen(item) }
                            .semantics { contentDescription = "Карточка: ${item.name}" }, contentAlignment = Alignment.Center) {
                            EuroIcon(R.drawable.ic_info, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            if (current != null && current.items.size < current.total) item {
                SecondButton("Показать ещё 50", { limit += 50 }, Modifier.fillMaxWidth().padding(vertical = Dimens.small).testTag("catalog-more"))
            }
        }
    }
}

@Composable
fun CatalogPickerDialog(
    kind: CatalogKind,
    entries: List<CatalogItem>,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onPick: (CatalogItem) -> Unit,
    onInspect: (CatalogKind, CatalogItem, ((CatalogItem) -> Unit)?) -> Unit,
    title: String = if (kind == CatalogKind.PRODUCTS) "Выбор товара" else "Выбор контрагента",
    emptyText: String? = null,
) {
    FullScreenDialog(title, onDismiss) {
        CatalogBrowser(kind, entries, enabled, onOpen = { onInspect(kind, it, onPick) }, onPick = onPick, emptyText = emptyText,
            modifier = Modifier.padding(horizontal = Dimens.small).weight(1f))
    }
}
