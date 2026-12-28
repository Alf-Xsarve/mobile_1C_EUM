package kg.euromashina.mobile.catalogs

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kg.euromashina.mobile.AppState

@Composable
fun CatalogLoadingScreen(state: AppState, onSync: () -> Unit, onOpenCatalogs: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Загрузка данных", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Загружаются элементы папок, отмеченных для вас в 1С, вместе с вложенными папками. Обновление автоматически при входе и каждые 15 минут открытого сеанса.")
        Text("Последняя успешная загрузка: ${catalogTime(state.lastCatalogSync)}", style = MaterialTheme.typography.bodySmall)
        listOf("Номенклатура" to state.products, "Контрагенты" to state.customers).forEach { (title, rows) ->
            val counts = remember(rows) { rows.count { !it.isFolder } to rows.count { it.isFolder } }
            OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text("Элементов: ${counts.first} · Папок: ${counts.second}")
            } }
        }
        if (state.demoMode) Text("Открыт учебный режим. Для загрузки войдите под пользователем 1С.")
        state.syncError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (state.catalogSyncing) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(state.syncProgress ?: "Выполняется запрос к 1С…", style = MaterialTheme.typography.bodyMedium)
        }
        Button(onClick = onSync, enabled = !state.catalogSyncing && !state.demoMode, modifier = Modifier.fillMaxWidth().testTag("catalog-sync")) {
            Text("Загрузить справочники из 1С")
        }
        OutlinedButton(onClick = onOpenCatalogs, modifier = Modifier.fillMaxWidth().testTag("open-catalogs")) { Text("Открыть списки") }
    }
}
