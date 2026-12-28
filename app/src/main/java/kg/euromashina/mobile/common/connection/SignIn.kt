package kg.euromashina.mobile.common.connection

import android.content.SharedPreferences
import kg.euromashina.mobile.BuildConfig
import kg.euromashina.mobile.catalogs.CatalogSync
import kg.euromashina.mobile.catalogs.DemoCatalogs
import kg.euromashina.mobile.catalogs.mobileusersettings.mobileSettings
import kg.euromashina.mobile.common.exchange.ODataClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** Sign-in by password, by QR code and into the demo mode. */
class SignIn(
    private val session: AppSession,
    private val preferences: SharedPreferences,
    private val sync: CatalogSync,
    private val clientFactory: (ConnectionSettings, String) -> ODataClient,
) {
    fun login(url: String, username: String, password: String) = session.perform {
        check(!session.mutable.value.loggedIn) { "Сначала выйдите из текущей учётной записи" }
        val sameAddress = url.trim() == session.mutable.value.settings.url
        val canChangeAddress = session.mutable.value.connectionEditorAuthorized && isProgrammerName(username)
        require(sameAddress || canChangeAddress) { "Изменение адреса доступно только Программисту после проверки пароля" }
        signIn(ConnectionSettings(url.trim(), username.trim()), password)
    }

    /** The address in a QR code comes from the person who issued it. A new address needs confirmation before the password is sent. */
    fun loginByQr(text: String) = session.perform {
        check(!session.mutable.value.loggedIn) { "Сначала выйдите из текущей учётной записи" }
        val qr = QrLogin.parse(text, BuildConfig.DEBUG)
        val current = runCatching {
            ODataClient.normalizeUrl(session.mutable.value.settings.url, BuildConfig.DEBUG).toString()
        }.getOrNull()
        if (qr.settings.url == current) signIn(qr.settings, qr.password)
        else session.mutable.update { it.copy(pendingQr = qr) }
    }

    fun confirmQr() {
        val qr = session.mutable.value.pendingQr ?: return
        session.mutable.update { it.copy(pendingQr = null) }
        session.perform { signIn(qr.settings, qr.password) }
    }

    fun cancelQr() {
        session.mutable.update { it.copy(pendingQr = null) }
    }

    private suspend fun signIn(settings: ConnectionSettings, password: String) {
        val client = clientFactory(settings, password)
        val schema = withContext(Dispatchers.IO) { client.authenticate() }
        val personal = withContext(Dispatchers.IO) { client.mobileSettings() }
        session.openStore(client.identity.databaseName)
        withContext(Dispatchers.IO) { session.database().restrictCatalogs(personal) }
        session.client = client
        preferences.edit().putString("url", settings.url).putString("username", settings.username).apply()
        session.mutable.value = session.mutable.value.copy(
            settings = settings,
            account = client.identity,
            demoMode = false,
            invoiceFields = personal.invoiceFields,
            connectionEditorAuthorized = false,
            entityNames = if (client.identity.isProgrammer) schema.fields.keys.sorted() else emptyList(),
        )
        session.reload()
        sync.start()
    }

    fun authorizeConnectionSettings(username: String, password: String) = session.perform {
        session.mutable.update { it.copy(connectionEditorAuthorized = false) }
        check(!session.mutable.value.loggedIn && isProgrammerName(username)) { "Настройки доступны только Программисту" }
        val client = clientFactory(session.mutable.value.settings.copy(username = username.trim()), password)
        withContext(Dispatchers.IO) { client.authenticate() }
        session.mutable.update { it.copy(connectionEditorAuthorized = true) }
    }

    fun lockConnectionSettings() {
        session.mutable.update { it.copy(connectionEditorAuthorized = false) }
    }

    fun checkConnection() = session.perform {
        check(session.mutable.value.canManageConnection) { "Настройки доступны только Программисту" }
        val schema = withContext(Dispatchers.IO) { session.client().authenticate() }
        session.mutable.value = session.mutable.value.copy(
            entityNames = schema.fields.keys.sorted(),
            message = "Учётная запись подтверждена 1С. Доступно объектов OData: ${schema.fields.size}",
        )
    }

    fun openDemo() = session.perform {
        check(!session.mutable.value.loggedIn)
        session.openStore("demo-local.db")
        val database = session.database()
        withContext(Dispatchers.IO) {
            // The id is changed together with the demo data, so that an older set is replaced.
            if (database.catalog("customers").none { it.id == "demo-buyer-group-v7" }) {
                database.replaceCatalogs(DemoCatalogs.products, DemoCatalogs.customers, DemoCatalogs.references)
            }
        }
        session.mutable.value = session.mutable.value.copy(demoMode = true, connectionEditorAuthorized = false)
        session.reload()
    }
}
