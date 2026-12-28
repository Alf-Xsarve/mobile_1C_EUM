package kg.euromashina.mobile.common.theme

import android.content.res.Configuration
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import kg.euromashina.mobile.R
import kg.euromashina.mobile.common.displayDate

private val russian = Locale.forLanguageTag("ru-RU")

/** The calendar is in Russian like the rest of the app, whatever the phone language is. */
@Composable
private fun InRussian(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val localized = remember(context, configuration) {
        context.createConfigurationContext(Configuration(configuration).apply { setLocale(russian) })
    }
    CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        content = content,
    )
}

/** [date] is kept as yyyy-MM-dd and shown as dd.MM.yyyy. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, date: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    var choosing by remember { mutableStateOf(false) }
    PickerField(label, displayDate(date), { choosing = true }, modifier, enabled, icon = R.drawable.ic_calendar)
    if (!choosing) return
    val state = remember { DatePickerState(russian, initialSelectedDateMillis = toMillis(date)) }
    DatePickerDialog(
        onDismissRequest = { choosing = false },
        confirmButton = {
            TextButton(
                onClick = {
                    state.selectedDateMillis?.let { onChange(toDate(it)) }
                    choosing = false
                },
                enabled = state.selectedDateMillis != null,
            ) { Text("Готово") }
        },
        dismissButton = { TextButton(onClick = { choosing = false }) { Text("Отмена") } },
    ) {
        InRussian { DatePicker(state, showModeToggle = false) }
    }
}

// Material counts days in UTC, so the phone time zone must not take part.

private fun toMillis(date: String): Long {
    val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: LocalDate.now()
    return day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
}

private fun toDate(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()
