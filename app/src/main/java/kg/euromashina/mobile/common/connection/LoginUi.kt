package kg.euromashina.mobile.common.connection

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.zxing.client.android.Intents
import com.journeyapps.barcodescanner.ScanOptions
import kg.euromashina.mobile.AppState
import kg.euromashina.mobile.R
import kg.euromashina.mobile.common.theme.*

@Composable
internal fun LoginScreen(
    state: AppState,
    onLogin: (url: String, username: String, password: String) -> Unit,
    onDemo: () -> Unit,
    onAuthorizeSettings: (username: String, password: String) -> Unit,
    onLockSettings: () -> Unit,
    onScanQr: () -> Unit = {},
) {
    var url by rememberSaveable { mutableStateOf(state.settings.url) }
    var username by rememberSaveable { mutableStateOf(state.settings.username) }
    var password by remember { mutableStateOf("") }
    val enabled = !state.busy
    val programmer = isProgrammerName(username)
    val editsAddress = state.connectionEditorAuthorized && programmer
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap),
        ) {
            LoginHeader()
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            MainButton("Войти по QR-коду", onScanQr, Modifier.fillMaxWidth().testTag("scan-qr"), enabled, R.drawable.ic_qr)
            Hint("QR-код выдаёт администратор. Или введите логин и пароль от 1С.", Modifier.padding(top = Dimens.small))
            if (editsAddress) OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("Адрес базы") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                singleLine = true,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = username,
                onValueChange = {
                    // The right to change the address was given to the previous name.
                    username = it
                    url = state.settings.url
                    onLockSettings()
                },
                label = { Text("Логин 1С") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                singleLine = true,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Пароль 1С") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                supportingText = { Text("Пароль не сохраняется в телефоне") },
                singleLine = true,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )
            if (programmer && !state.connectionEditorAuthorized) TextButton(
                onClick = { onAuthorizeSettings(username, password) },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Настроить адрес базы") }
            SecondButton(
                "Войти с паролем",
                {
                    val entered = password
                    password = ""
                    onLogin(if (editsAddress) url else state.settings.url, username, entered)
                },
                Modifier.fillMaxWidth(),
                enabled && url.isNotBlank() && username.isNotBlank(),
            )
            TextButton(onClick = onDemo, enabled = enabled, modifier = Modifier.fillMaxWidth().padding(top = Dimens.gap)) {
                Text("Посмотреть учебный режим")
            }
        }
    }
}

@Composable
private fun LoginHeader() = Row(
    Modifier.padding(top = Dimens.screen, bottom = Dimens.small),
    horizontalArrangement = Arrangement.spacedBy(Dimens.screen),
    verticalAlignment = Alignment.CenterVertically,
) {
    Image(painterResource(R.drawable.ic_launcher), null, Modifier.size(64.dp).clip(MaterialTheme.shapes.large))
    Column {
        Text("Евромашин", style = MaterialTheme.typography.headlineMedium)
        Text("Вход в 1С", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun QrServerDialog(qr: QrLogin, onConfirm: () -> Unit, onCancel: () -> Unit) = AlertDialog(
    onDismissRequest = onCancel,
    title = { Text("Войти на этот сервер?") },
    text = {
        Text("Сервер: ${qr.server}\nЛогин: ${qr.settings.username}\n\nПродолжайте, если QR-код выдал ваш администратор.")
    },
    confirmButton = { TextButton(onClick = onConfirm) { Text("Войти") } },
    dismissButton = { TextButton(onClick = onCancel) { Text("Отмена") } },
)

internal fun loginScanOptions() = ScanOptions()
    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
    .setPrompt("Наведите камеру на QR-код для входа")
    .setBeepEnabled(false)
    .setOrientationLocked(false)
    .addExtra(Intents.Scan.CHARACTER_SET, "UTF-8")
    // The library reads the message only together with this flag.
    .addExtra(Intents.Scan.SHOW_MISSING_CAMERA_PERMISSION_DIALOG, true)
    .addExtra(
        Intents.Scan.MISSING_CAMERA_PERMISSION_DIALOG_MESSAGE,
        "Для входа по QR-коду разрешите приложению доступ к камере в настройках телефона.",
    )
