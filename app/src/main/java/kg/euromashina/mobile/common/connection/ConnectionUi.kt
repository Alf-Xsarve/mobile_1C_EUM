package kg.euromashina.mobile.common.connection

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kg.euromashina.mobile.AppState

@Composable
internal fun ConnectionScreen(state: AppState, onCheck: () -> Unit, onLogout: () -> Unit) {
    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Подключение к 1С", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(if (state.demoMode) "Учебный режим · подключение к 1С не выполнялось" else "Пользователь: ${state.account?.username}")
        if (!state.demoMode) Text(state.account?.publication.orEmpty(), style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = onCheck, enabled = !state.busy && !state.demoMode,
            modifier = Modifier.fillMaxWidth()) { Text("Проверить OData") }
        TextButton(onClick = onLogout, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text(if (state.demoMode) "Войти в 1С" else "Сменить пользователя или сервер") }
        Text("Запросы выполняются под текущим пользователем 1С. Заказ-наряды и справочники разделены по учётным записям и базам.", style = MaterialTheme.typography.bodySmall)
        Text("При закрытии заказ-наряда в 1С создаётся счёт без проведения. Госномер и описание ремонта сохраняются в комментарии, описание работ — в строках услуг.", style = MaterialTheme.typography.bodyMedium)
        if (state.entityNames.isNotEmpty()) {
            Text("Доступные объекты (${state.entityNames.size})", fontWeight = FontWeight.Bold)
            state.entityNames.take(40).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            if (state.entityNames.size > 40) Text("И ещё ${state.entityNames.size - 40}")
        }
    }
}
