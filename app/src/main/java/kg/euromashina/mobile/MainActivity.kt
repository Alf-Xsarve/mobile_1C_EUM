package kg.euromashina.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.journeyapps.barcodescanner.ScanContract
import kg.euromashina.mobile.common.connection.LoginScreen
import kg.euromashina.mobile.common.connection.QrServerDialog
import kg.euromashina.mobile.common.connection.loginScanOptions
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF145A46), secondary = Color(0xFF3B685B))) {
                EuroApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EuroApp(model: AppViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result -> result.contents?.let(model::loginByQr) }
    if (!state.loggedIn) LoginScreen(state, model::login, model::openDemo, model::authorizeConnectionSettings, model::lockConnectionSettings,
        onScanQr = { scanner.launch(loginScanOptions()) })
    else key(state.account?.databaseName ?: "demo") { WorkspaceScreen(state, model) }
    state.pendingQr?.let { qr -> QrServerDialog(qr, model::confirmQr, model::cancelQr) }
    state.message?.let { message ->
        AlertDialog(onDismissRequest = model::dismissMessage, title = { Text("Евромашин") }, text = { Text(message) },
            confirmButton = { TextButton(onClick = model::dismissMessage) { Text("Понятно") } })
    }
}
