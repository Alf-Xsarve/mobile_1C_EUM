package kg.euromashina.mobile.common.connection

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.zxing.client.android.Intents
import com.journeyapps.barcodescanner.ScanOptions
import kg.euromashina.mobile.AppState

@Composable
internal fun LoginScreen(state: AppState, onLogin: (String, String, String) -> Unit, onDemo: () -> Unit,
    onAuthorizeSettings: (String, String) -> Unit, onLockSettings: () -> Unit, onScanQr: () -> Unit = {}) {
    var url by rememberSaveable { mutableStateOf(state.settings.url) }
    var username by rememberSaveable { mutableStateOf(state.settings.username) }
    var password by remember { mutableStateOf("") }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().imePadding().padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Spacer(Modifier.height(32.dp))
            Text("Евромашин", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text("Вход в 1С", style = MaterialTheme.typography.titleLarge)
            Button(onClick = onScanQr, enabled = !state.busy, modifier = Modifier.fillMaxWidth().testTag("scan-qr")) { Text("Войти по QR-коду") }
            Text("Или введите логин и пароль от базы 1С.")
            if (state.connectionEditorAuthorized && isProgrammerName(username)) OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Адрес базы") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), singleLine = true, enabled = !state.busy, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = username, onValueChange = { username = it; url = state.settings.url; onLockSettings() }, label = { Text("Логин 1С") },
                singleLine = true, enabled = !state.busy, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Пароль 1С") },
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true, enabled = !state.busy, modifier = Modifier.fillMaxWidth())
            if (isProgrammerName(username) && !state.connectionEditorAuthorized) TextButton(
                onClick = { onAuthorizeSettings(username, password) }, enabled = !state.busy,
                modifier = Modifier.fillMaxWidth()) { Text("Настроить адрес базы") }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Button(onClick = { val secret = password; password = ""; onLogin(if (state.connectionEditorAuthorized && isProgrammerName(username)) url else state.settings.url, username, secret) },
                enabled = !state.busy && url.isNotBlank() && username.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Войти с паролем") }
            Text("Пароль действует до выхода или закрытия приложения и не сохраняется на устройстве.", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onDemo, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Посмотреть учебный режим") }
        }
    }
}

@Composable
internal fun QrServerDialog(qr: QrLogin, onConfirm: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(onDismissRequest = onCancel, title = { Text("Войти на этот сервер?") },
        text = { Text("Сервер: ${qr.server}\nЛогин: ${qr.settings.username}\n\nПродолжайте, если QR-код выдал ваш администратор.") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Войти") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Отмена") } })
}

internal fun loginScanOptions() = ScanOptions()
    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
    .setPrompt("Наведите камеру на QR-код для входа")
    .setBeepEnabled(false)
    .setOrientationLocked(false)
    .addExtra(Intents.Scan.CHARACTER_SET, "UTF-8")
    // The library reads the message only together with this flag.
    .addExtra(Intents.Scan.SHOW_MISSING_CAMERA_PERMISSION_DIALOG, true)
    .addExtra(Intents.Scan.MISSING_CAMERA_PERMISSION_DIALOG_MESSAGE, "Для входа по QR-коду разрешите приложению доступ к камере в настройках телефона.")
