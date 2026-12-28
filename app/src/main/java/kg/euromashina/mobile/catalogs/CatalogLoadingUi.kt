package kg.euromashina.mobile.catalogs

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import kg.euromashina.mobile.AppState
import kg.euromashina.mobile.R
import kg.euromashina.mobile.common.theme.*

@Composable
fun CatalogLoadingScreen(state: AppState, onSync: () -> Unit, onOpenCatalogs: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Dimens.screen, vertical = Dimens.small),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap),
        ) {
            Text("Загрузка данных", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Последняя успешная загрузка: ${catalogTime(state.lastCatalogSync)}",
                style = MaterialTheme.typography.bodyMedium,
            )
            CatalogCount("Номенклатура", state.products)
            CatalogCount("Контрагенты", state.customers)
            state.syncError?.let { ErrorNote(it) }
            Hint(
                "Загружаются папки, отмеченные для вас в 1С, вместе с вложенными. " +
                    "Данные обновляются сами при входе и каждые 15 минут, пока приложение открыто.",
            )
        }
        BottomPanel {
            if (state.catalogSyncing) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(state.syncProgress ?: "Выполняется запрос к 1С…", style = MaterialTheme.typography.bodyMedium)
            }
            if (state.demoMode) Hint("Открыт учебный режим. Для загрузки войдите под пользователем 1С.")
            MainButton(
                "Загрузить из 1С",
                onSync,
                Modifier.fillMaxWidth().testTag("catalog-sync"),
                !state.catalogSyncing && !state.demoMode,
                R.drawable.ic_download,
            )
            SecondButton("Открыть списки", onOpenCatalogs, Modifier.fillMaxWidth().testTag("open-catalogs"))
        }
    }
}

@Composable
private fun CatalogCount(title: String, rows: List<CatalogItem>) {
    val (folders, items) = remember(rows) { rows.partition { it.isFolder }.let { it.first.size to it.second.size } }
    Panel {
        Row(
            Modifier.padding(Dimens.screen),
            horizontalArrangement = Arrangement.spacedBy(Dimens.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Hint("Папок: $folders")
            }
            Text("$items", style = MaterialTheme.typography.headlineSmall)
        }
    }
}
