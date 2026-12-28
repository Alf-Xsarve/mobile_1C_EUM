package kg.euromashina.mobile.common.connection

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kg.euromashina.mobile.AppState
import kg.euromashina.mobile.R
import kg.euromashina.mobile.common.theme.*

private const val SHOWN_OBJECTS = 40

@Composable
internal fun ConnectionScreen(state: AppState, onCheck: () -> Unit, onLogout: () -> Unit) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Dimens.screen, vertical = Dimens.small),
        verticalArrangement = Arrangement.spacedBy(Dimens.gap),
    ) {
        Text("Подключение к 1С", style = MaterialTheme.typography.headlineSmall)
        Text("Пользователь: ${state.account?.username}")
        Text(state.account?.publication.orEmpty(), style = MaterialTheme.typography.bodySmall)
        MainButton("Проверить подключение", onCheck, Modifier.fillMaxWidth(), !state.busy, R.drawable.ic_refresh)
        SecondButton("Сменить пользователя или сервер", onLogout, Modifier.fillMaxWidth(), !state.busy)
        Hint(
            "Запросы выполняются под текущим пользователем 1С. " +
                "Заказ-наряды и справочники разделены по учётным записям и базам.",
        )
        Hint(
            "При закрытии заказ-наряда в 1С создаётся счёт без проведения. " +
                "Серийный номер и описание ремонта сохраняются в комментарии, описание работ — в строках услуг.",
        )
        if (state.entityNames.isNotEmpty()) {
            SectionTitle("Доступные объекты (${state.entityNames.size})")
            state.entityNames.take(SHOWN_OBJECTS).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            if (state.entityNames.size > SHOWN_OBJECTS) Text("И ещё ${state.entityNames.size - SHOWN_OBJECTS}")
        }
    }
}
