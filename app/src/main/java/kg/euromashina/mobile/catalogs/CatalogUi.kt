package kg.euromashina.mobile.catalogs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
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

private const val PAGE = 50

/** Opens the card of an item. With the last argument the card also offers to choose the item. */
typealias InspectItem = (CatalogKind, CatalogItem, ((CatalogItem) -> Unit)?) -> Unit

fun catalogTime(time: Long): String =
    if (time == 0L) "ещё не выполнялась"
    else Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))

@Composable
fun CatalogScreen(state: AppState, onOpen: (CatalogKind, CatalogItem) -> Unit) {
    var kind by rememberSaveable { mutableStateOf(CatalogKind.PRODUCTS) }
    val holder = rememberSaveableStateHolder()
    val productCount = remember(state.products) { state.products.count { !it.isFolder } }
    val customerCount = remember(state.customers) { state.customers.count { !it.isFolder } }
    Column(
        Modifier.padding(horizontal = Dimens.small).fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(Dimens.tiny),
    ) {
        SwitchTabs(
            listOf("Товары ($productCount)" to "catalog-products", "Контрагенты ($customerCount)" to "catalog-customers"),
            selected = if (kind == CatalogKind.PRODUCTS) 0 else 1,
            onSelect = { kind = if (it == 0) CatalogKind.PRODUCTS else CatalogKind.CUSTOMERS },
        )
        holder.SaveableStateProvider(kind.name) {
            CatalogBrowser(
                kind,
                if (kind == CatalogKind.PRODUCTS) state.products else state.customers,
                enabled = !state.busy,
                onOpen = { onOpen(kind, it) },
                modifier = Modifier.weight(1f),
            )
        }
    }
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
    var folderId by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var limit by rememberSaveable(folderId, query) { mutableIntStateOf(PAGE) }
    val index by produceState<CatalogIndex?>(null, entries) {
        value = null
        value = withContext(Dispatchers.Default) { CatalogIndex(entries) }
    }
    val page by produceState<CatalogPage?>(null, index, folderId, query, limit) {
        value = null
        val ready = index ?: return@produceState
        // The search starts when the user stops typing.
        if (query.isNotBlank()) delay(120)
        value = withContext(Dispatchers.Default) { ready.page(folderId, query, limit) }
    }
    val path = index?.path(folderId).orEmpty()
    val parentId = path.dropLast(1).lastOrNull()?.id.orEmpty()
    val openFolder: (String) -> Unit = { id ->
        folderId = id
        query = ""
    }
    LaunchedEffect(index) {
        // The opened folder is no longer in the catalog. The path is asked from this very index: the one of the screen
        // may still be empty when the index is ready, and the user would be thrown to the root.
        val ready = index ?: return@LaunchedEffect
        if (folderId.isNotBlank() && ready.path(folderId).isEmpty()) folderId = ""
    }
    BackHandler(enabled = folderId.isNotBlank() || query.isNotBlank()) {
        if (query.isNotBlank()) query = "" else folderId = parentId
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FolderMenu(path, page, openFolder)
            CompactCatalogSearch(
                kind,
                query,
                { query = it },
                onSearch = {
                    focusManager.clearFocus()
                    keyboard?.hide()
                },
                Modifier.weight(1f),
            )
        }
        if (path.isNotEmpty() && query.isBlank()) UpRow(path.last().name) { folderId = parentId }
        if (page == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        CatalogList(
            page,
            listStateFor(folderId, query),
            enabled,
            onClick = { item ->
                focusManager.clearFocus(force = true)
                keyboard?.hide()
                if (item.isFolder) openFolder(item.id) else (onPick ?: onOpen)(item)
            },
            onInfo = { item ->
                focusManager.clearFocus(force = true)
                keyboard?.hide()
                onOpen(item)
            },
            onMore = { limit += PAGE },
            Modifier.weight(1f),
        ) {
            when {
                entries.isEmpty() -> EmptyNote(
                    R.drawable.ic_download,
                    if (emptyText == null) "Справочник ещё не загружен" else "Список пуст",
                    emptyText ?: "Откройте вкладку «Загрузка» и нажмите «Загрузить из 1С».",
                )
                query.isNotBlank() ->
                    EmptyNote(R.drawable.ic_search, "Ничего не найдено", "Поиск идёт по всем папкам. Проверьте название или код.")
                else -> EmptyNote(R.drawable.ic_folder, "Эта папка пуста", null)
            }
        }
    }
}

/** Another folder or search starts from the top, but a rotated or reopened list stays where it was. */
@Composable
private fun listStateFor(folderId: String, query: String): LazyListState {
    val listState = rememberLazyListState()
    val location = "$folderId|$query"
    var lastLocation by rememberSaveable { mutableStateOf(location) }
    LaunchedEffect(location) {
        if (lastLocation != location) {
            lastLocation = location
            listState.scrollToItem(0)
        }
    }
    return listState
}

/** The way from the root to the opened folder. */
@Composable
private fun FolderMenu(path: List<CatalogItem>, page: CatalogPage?, onOpenFolder: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.testTag("catalog-path")) {
            EuroIcon(R.drawable.ic_folder, "Папки справочника", tint = MaterialTheme.colorScheme.primary)
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            val open: (String) -> Unit = { id ->
                onOpenFolder(id)
                expanded = false
            }
            DropdownMenuItem(
                text = { Text("Корень справочника") },
                modifier = Modifier.testTag("catalog-root"),
                onClick = { open("") },
            )
            path.forEach { folder -> DropdownMenuItem(text = { Text(folder.name) }, onClick = { open(folder.id) }) }
            if (page != null) {
                Text(shownCount(page), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(Dimens.gap))
            }
        }
    }
}

private fun shownCount(page: CatalogPage): String = "Показано ${page.items.size} из ${page.total}"

@Composable
private fun CompactCatalogSearch(
    kind: CatalogKind,
    value: String,
    onChange: (String) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        modifier = modifier
            .height(42.dp)
            .testTag("catalog-search")
            .semantics { contentDescription = "Поиск по всему справочнику" },
    ) { input ->
        Surface(
            shape = MaterialTheme.shapes.small,
            color = colors.surfaceContainerLowest,
            border = BorderStroke(1.dp, colors.outline),
        ) {
            Row(Modifier.fillMaxSize().padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                EuroIcon(
                    R.drawable.ic_search,
                    modifier = Modifier.padding(end = Dimens.small).size(20.dp),
                    tint = colors.onSurfaceVariant,
                )
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(
                        if (kind == CatalogKind.PRODUCTS) "Название, код, артикул" else "Название, код, ИНН",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = colors.onSurfaceVariant,
                    )
                    input()
                }
                if (value.isNotEmpty()) ClearSearch { onChange("") }
            }
        }
    }
}

@Composable
private fun ClearSearch(onClick: () -> Unit) = Box(
    Modifier
        .width(Dimens.touch)
        .fillMaxHeight()
        .clickable(role = Role.Button, onClick = onClick)
        .semantics { contentDescription = "Очистить поиск" },
    contentAlignment = Alignment.Center,
) {
    EuroIcon(R.drawable.ic_close, modifier = Modifier.size(20.dp))
}

/** Shows where the list is and leads one folder up, like the system "back". */
@Composable
private fun UpRow(folderName: String, onClick: () -> Unit) = Row(
    Modifier
        .fillMaxWidth()
        .testTag("catalog-up")
        .clickable(role = Role.Button, onClickLabel = "На папку выше", onClick = onClick)
        .heightIn(min = Dimens.touch)
        .padding(horizontal = Dimens.gap),
    horizontalArrangement = Arrangement.spacedBy(Dimens.gap),
    verticalAlignment = Alignment.CenterVertically,
) {
    EuroIcon(R.drawable.ic_back, tint = MaterialTheme.colorScheme.primary)
    Text(folderName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** [page] is null while the list is being prepared; [empty] is shown instead of a list without rows. */
@Composable
private fun CatalogList(
    page: CatalogPage?,
    listState: LazyListState,
    enabled: Boolean,
    onClick: (CatalogItem) -> Unit,
    onInfo: (CatalogItem) -> Unit,
    onMore: () -> Unit,
    modifier: Modifier,
    empty: @Composable () -> Unit,
) = LazyColumn(
    modifier
        .fillMaxWidth()
        .testTag("catalog-list")
        .semantics { contentDescription = if (page == null) "Загрузка списка" else shownCount(page) },
    state = listState,
    contentPadding = PaddingValues(bottom = 8.dp),
) {
    if (page == null) return@LazyColumn
    if (page.total == 0) item { empty() }
    items(page.items, key = { it.id }) { item -> CatalogRow(item, enabled, { onClick(item) }, { onInfo(item) }) }
    if (page.items.size < page.total) item {
        SecondButton(
            "Показать ещё $PAGE",
            onMore,
            Modifier.fillMaxWidth().padding(vertical = Dimens.small).testTag("catalog-more"),
        )
    }
}

@Composable
private fun CatalogRow(item: CatalogItem, enabled: Boolean, onClick: () -> Unit, onInfo: () -> Unit) = Column(
    Modifier.fillMaxWidth().testTag("catalog-item-${item.id}").clickable(enabled = enabled, onClick = onClick),
) {
    Row(
        Modifier.heightIn(min = 52.dp).padding(start = Dimens.tiny, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (item.isFolder) EuroIcon(
            R.drawable.ic_folder,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(end = Dimens.gap).size(24.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                item.name,
                style = MaterialTheme.typography.bodyLarge,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("catalog-name-${item.id}"),
            )
            val subtitle = listOf(if (item.isFolder) "Папка" else "", item.subtitle).filter { it.isNotBlank() }.joinToString(" · ")
            if (subtitle.isNotBlank()) Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                lineHeight = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(
            Modifier
                .size(Dimens.touch)
                .testTag("catalog-info-${item.id}")
                .clickable(enabled = enabled, role = Role.Button, onClick = onInfo)
                .semantics { contentDescription = "Карточка: ${item.name}" },
            contentAlignment = Alignment.Center,
        ) {
            EuroIcon(R.drawable.ic_info, tint = MaterialTheme.colorScheme.primary)
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
fun CatalogPickerDialog(
    kind: CatalogKind,
    entries: List<CatalogItem>,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onPick: (CatalogItem) -> Unit,
    onInspect: InspectItem,
    title: String = if (kind == CatalogKind.PRODUCTS) "Выбор товара" else "Выбор контрагента",
    emptyText: String? = null,
) {
    FullScreenDialog(title, onDismiss) {
        CatalogBrowser(
            kind,
            entries,
            enabled,
            onOpen = { onInspect(kind, it, onPick) },
            onPick = onPick,
            emptyText = emptyText,
            modifier = Modifier.padding(horizontal = Dimens.small).weight(1f),
        )
    }
}
