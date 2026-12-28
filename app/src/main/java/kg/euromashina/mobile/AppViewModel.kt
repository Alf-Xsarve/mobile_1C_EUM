package kg.euromashina.mobile

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kg.euromashina.mobile.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.io.File

data class CatalogDetailState(
    val kind: CatalogKind,
    val item: CatalogItem,
    val fields: List<DetailField> = emptyList(),
    val loading: Boolean = true,
    val cached: Boolean = true,
    val updatedAt: Long = 0,
    val error: String? = null,
    val issues: List<String> = emptyList(),
    val groupName: String = "",
)

data class ContractState(
    val customerId: String = "",
    val items: List<CatalogItem> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val cached: Boolean = false,
)


data class InvoicePdf(val orderId: String, val number: String, val file: File)

data class AppState(
    val invoices: List<Invoice> = emptyList(),
    val products: List<CatalogItem> = emptyList(),
    val customers: List<CatalogItem> = emptyList(),
    val invoiceFields: InvoiceFields = InvoiceFields(),
    val invoicePdf: InvoicePdf? = null,
    val settings: ConnectionSettings = ConnectionSettings(),
    val account: AccountIdentity? = null,
    val demoMode: Boolean = false,
    val connectionEditorAuthorized: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
    val entityNames: List<String> = emptyList(),
    val lastCatalogSync: Long = 0,
    val syncProgress: String? = null,
    val catalogDetail: CatalogDetailState? = null,
    val contracts: ContractState = ContractState(),
    val references: Map<String,List<CatalogItem>> = emptyMap(),
    val catalogSyncing: Boolean = false,
    val syncError: String? = null,
    val pendingQr: QrLogin? = null,
) {
    val canManageConnection: Boolean get() = !demoMode && account?.isProgrammer == true
    val loggedIn: Boolean get() = account != null || demoMode
}

class AppViewModel @JvmOverloads constructor(application: Application,
    private val clientFactory: (ConnectionSettings, String) -> ODataClient = { settings, password -> ODataClient(settings, password, BuildConfig.DEBUG) }) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("connection", 0)
    private val mutable = MutableStateFlow(AppState(settings = ConnectionSettings(
        savedUrl(),
        preferences.getString("username", "").orEmpty(),
    )))
    val state = mutable.asStateFlow()
    // Passwords and Basic headers live only in the active client's memory.
    @Volatile private var sessionClient: ODataClient? = null
    private var store: LocalStore? = null
    private var autoSyncJob: Job? = null
    private var syncJob: Job? = null
    private val syncMutex = Mutex()

    /** An address saved before the built-in one was set or changed is replaced once; later choices are kept. */
    private fun savedUrl(): String {
        val builtIn = AccountIdentity.DEVELOPMENT_URL
        if (preferences.getString("built_in_url", null) != builtIn)
            preferences.edit().putString("built_in_url", builtIn).putString("url", builtIn).apply()
        return preferences.getString("url", builtIn).orEmpty()
    }

    fun dismissMessage() { mutable.value = mutable.value.copy(message = null) }

    fun login(url: String, username: String, password: String) = perform {
        check(!mutable.value.loggedIn) { "Сначала выйдите из текущей учётной записи" }
        require(url.trim() == mutable.value.settings.url ||
            (mutable.value.connectionEditorAuthorized && isProgrammerName(username))) { "Изменение адреса доступно только Программисту после проверки пароля" }
        signIn(ConnectionSettings(url.trim(), username.trim()), password)
    }

    /** The address in a QR code comes from the person who issued it. A new address needs confirmation before the password is sent. */
    fun loginByQr(text: String) = perform {
        check(!mutable.value.loggedIn) { "Сначала выйдите из текущей учётной записи" }
        val qr = QrLogin.parse(text, BuildConfig.DEBUG)
        val current = runCatching { ODataClient.normalizeUrl(mutable.value.settings.url, BuildConfig.DEBUG).toString() }.getOrNull()
        if (qr.settings.url == current) signIn(qr.settings, qr.password) else mutable.update { it.copy(pendingQr = qr) }
    }

    fun confirmQr() {
        val qr = mutable.value.pendingQr ?: return
        mutable.update { it.copy(pendingQr = null) }
        perform { signIn(qr.settings, qr.password) }
    }

    fun cancelQr() { mutable.update { it.copy(pendingQr = null) } }

    private suspend fun signIn(settings: ConnectionSettings, password: String) {
        val client = clientFactory(settings, password)
        val schema = withContext(Dispatchers.IO) { client.authenticate() }
        val personal = withContext(Dispatchers.IO) { client.mobileSettings() }
        openStore(client.identity.databaseName)
        withContext(Dispatchers.IO) { database().restrictCatalogs(personal) }
        sessionClient = client
        preferences.edit().putString("url", settings.url).putString("username", settings.username).apply()
        mutable.value = mutable.value.copy(settings = settings, account = client.identity, demoMode = false, invoiceFields = personal.invoiceFields,
            connectionEditorAuthorized = false, entityNames = if (client.identity.isProgrammer) schema.fields.keys.sorted() else emptyList())
        reload()
        startAutoSync()
    }

    fun authorizeConnectionSettings(username: String, password: String) = perform {
        mutable.update { it.copy(connectionEditorAuthorized = false) }
        check(!mutable.value.loggedIn && isProgrammerName(username)) { "Настройки доступны только Программисту" }
        val client = clientFactory(mutable.value.settings.copy(username = username.trim()), password)
        withContext(Dispatchers.IO) { client.authenticate() }
        mutable.update { it.copy(connectionEditorAuthorized = true) }
    }

    fun lockConnectionSettings() { mutable.update { it.copy(connectionEditorAuthorized = false) } }

    fun logout() {
        if (mutable.value.busy) return
        endSession()
    }

    private fun endSession() {
        autoSyncJob?.cancel(); syncJob?.cancel()
        sessionClient = null
        store?.close()
        store = null
        // Wipe visible catalogs, documents, selections and metadata when switching accounts.
        mutable.value = AppState(settings = mutable.value.settings)
    }

    fun checkConnection() = perform {
        check(mutable.value.canManageConnection) { "Настройки доступны только Программисту" }
        val schema = withContext(Dispatchers.IO) { client().authenticate() }
        mutable.value = mutable.value.copy(entityNames = schema.fields.keys.sorted(),
            message = "Учётная запись подтверждена 1С. Доступно объектов OData: ${schema.fields.size}")
    }

    private fun startAutoSync() {
        autoSyncJob?.cancel()
        autoSyncJob = viewModelScope.launch {
            while (mutable.value.account != null) { synchronize(); delay(15 * 60_000L) }
        }
    }

    fun syncCatalogs() { if (mutable.value.catalogSyncing) return; syncJob = viewModelScope.launch { synchronize() } }

    private suspend fun synchronize() {
        if (mutable.value.demoMode || !mutable.value.loggedIn) return
        syncMutex.lock()
        val active = sessionClient ?: run { syncMutex.unlock(); return }
        val database = database()
        mutable.update { it.copy(catalogSyncing = true, syncError = null) }
        try {
            withContext(Dispatchers.IO) {
                val schema = active.metadata(refresh = true)
                val personal = active.mobileSettings()
                ensureActive()
                if (sessionClient !== active) return@withContext
                database.restrictCatalogs(personal)
                mutable.update { state -> if (sessionClient === active) state.copy(invoiceFields = personal.invoiceFields,
                    products = state.products.filter { it.group in personal.productGroups },
                    customers = state.customers.filter { it.group in personal.customerGroups }) else state }
                val products = active.groupItems(CatalogKind.PRODUCTS.entity,personal.productGroups,schema) { count -> if (sessionClient === active) mutable.update { it.copy(syncProgress = "Номенклатура: $count") } }
                val customers = active.groupItems(CatalogKind.CUSTOMERS.entity,personal.customerGroups,schema) { count -> if (sessionClient === active) mutable.update { it.copy(syncProgress = "Контрагенты: $count") } }
                val references = EXCHANGE_CATALOGS.associateWith { active.references(it,schema) }
                ensureActive()
                database.replaceCatalogs(products,customers,references,emptyList())
            }
            if (sessionClient === active) reload()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (sessionClient === active) {
                if (isSignInRejected(error)) { endSession(); mutable.update { it.copy(message = readableError(error)) } }
                else mutable.update { it.copy(syncError = readableError(error)) }
            }
        } finally {
            if (sessionClient === active) mutable.update { it.copy(catalogSyncing = false, syncProgress = null) }
            syncMutex.unlock()
        }
    }

    fun saveInvoice(invoice: Invoice, onSaved: () -> Unit) = perform {
        val database = database()
        val old = withContext(Dispatchers.IO) { database.invoices().firstOrNull { it.id == invoice.id } }
        check(old == null || old.status in setOf(InvoiceStatus.DRAFT,InvoiceStatus.ERROR)) { "Закрытый или неподтверждённый заказ-наряд нельзя изменить" }
        invoice.validate()
        withContext(Dispatchers.IO) { database.save(invoice.copy(status = InvoiceStatus.DRAFT, message = "", exchangePayload = "")) }
        reload(); onSaved()
    }

    fun loadContracts(customer: CatalogItem) = perform {
        require(mutable.value.loggedIn && !customer.isFolder)
        val database = database()
        val demo = mutable.value.demoMode
        mutable.update { it.copy(contracts = ContractState(customerId = customer.id, loading = true)) }
        val cached = withContext(Dispatchers.IO) { database.contracts(customer.id) }
        mutable.update { it.copy(contracts = ContractState(customer.id, cached, loading = true, cached = true)) }
        try {
            val rows = withContext(Dispatchers.IO) {
                val loaded = if (demo) DemoCatalogs.contracts(customer.id) else client().contracts(customer.id)
                database.replaceContracts(customer.id, loaded)
                loaded
            }
            mutable.update { it.copy(contracts = ContractState(customer.id, rows)) }
        } catch (error: Exception) {
            if (error is CancellationException || (error is ODataException && error.status == 401)) throw error
            mutable.update { it.copy(contracts = ContractState(customer.id, cached, error = readableError(error), cached = true)) }
        }
    }

    /** Closes the work order: creates the invoice in 1C and downloads its print form. Also re-checks an unconfirmed one. */
    fun closeOrder(id: String) = perform {
        check(!mutable.value.demoMode) { "В учебном режиме заказ-наряд нельзя закрыть: счёт создаётся в 1С" }
        val active = client()
        val database = database()
        val order = checkNotNull(withContext(Dispatchers.IO) { database.invoices().firstOrNull { it.id == id } }) { "Заказ-наряд не найден" }
        check(order.status != InvoiceStatus.SENT) { "Заказ-наряд уже закрыт" }
        val fields = mutable.value.invoiceFields
        fun store(invoice: Invoice) {
            database.save(invoice)
            mutable.update { state -> if (sessionClient === active) state.copy(invoices = state.invoices.map { if (it.id == invoice.id) invoice else it }) else state }
        }
        val result = withContext(Dispatchers.IO) {
            val ready = if (order.status in setOf(InvoiceStatus.SENDING, InvoiceStatus.UNCERTAIN)) order else try {
                val currency = database.references()["Catalog_Валюты"].orEmpty().firstOrNull { it.code == "417" }?.id
                completeWorkOrder(active, order, fields, checkNotNull(currency) { "Не загружена валюта KGS (417). Обновите справочники на вкладке «Загрузка»" })
            } catch (error: Exception) {
                if (error !is CancellationException) store(order.copy(status = InvoiceStatus.ERROR, message = readableError(error)))
                throw error
            }
            val sent = InvoiceSender(active, ::store).send(ready)
            // A rejected order keeps only what the user entered, so corrected 1C defaults apply next time.
            if (sent.status == InvoiceStatus.ERROR) order.copy(status = sent.status, message = sent.message).also(::store) else sent
        }
        reload()
        if (result.status != InvoiceStatus.SENT) error(result.message)
        try { showPdf(result, refresh = true) }
        catch (error: Exception) {
            if (error is CancellationException || isSignInRejected(error)) throw error
            mutable.update { it.copy(message = "Заказ-наряд закрыт, создан счёт № ${result.remoteNumber}. PDF получить не удалось: ${readableError(error)}. Попробуйте ещё раз из карточки заказ-наряда.") }
        }
    }

    /** Opens the saved print form, or downloads it when there is none or a fresh copy is requested. */
    fun openInvoicePdf(id: String, refresh: Boolean = false) = perform {
        showPdf(checkNotNull(mutable.value.invoices.firstOrNull { it.id == id && it.status == InvoiceStatus.SENT }) { "Сначала закройте заказ-наряд" }, refresh)
    }

    fun closeInvoicePdf() { mutable.update { it.copy(invoicePdf = null) } }

    private suspend fun showPdf(invoice: Invoice, refresh: Boolean) {
        val active = client()
        val file = withContext(Dispatchers.IO) {
            val folder = File(getApplication<Application>().filesDir, "invoices/${active.identity.databaseName.removeSuffix(".db")}/${invoice.id}")
            // A new name for every copy: the preview must not keep showing a replaced file.
            val saved = folder.listFiles { entry -> entry.extension == "pdf" }?.maxByOrNull { it.lastModified() }
            if (saved != null && !refresh) saved else {
                val bytes = active.invoicePdf(invoice.remoteId)
                check(folder.isDirectory || folder.mkdirs()) { "Не удалось сохранить PDF на телефоне" }
                val number = invoice.remoteNumber.replace(Regex("[^\\p{L}\\p{N}-]"), "_").ifBlank { invoice.id.take(8) }
                val part = File(folder, "download.part").apply { writeBytes(bytes) }
                val target = File(folder, "Счет_${number}_${System.currentTimeMillis()}.pdf")
                check(part.renameTo(target)) { "Не удалось сохранить PDF на телефоне" }
                folder.listFiles { entry -> entry.extension == "pdf" && entry != target }?.forEach { it.delete() }
                target
            }
        }
        mutable.update { state -> if (sessionClient === active) state.copy(invoicePdf = InvoicePdf(invoice.id, invoice.remoteNumber, file)) else state }
    }

    fun closeCatalogDetail() { mutable.update { it.copy(catalogDetail = null) } }

    fun openCatalogDetail(kind: CatalogKind, item: CatalogItem) {
        if (mutable.value.busy || !mutable.value.loggedIn) return
        mutable.update { it.copy(catalogDetail = CatalogDetailState(kind, item)) }
        perform {
            val database = database()
            val demo = mutable.value.demoMode
            val active = if (demo) null else client()
            fun publish(detail: CatalogDetailState) {
                if (mutable.value.catalogDetail?.let { it.kind == kind && it.item.id == item.id } == true) {
                    val entries = if (kind == CatalogKind.PRODUCTS) mutable.value.products else mutable.value.customers
                    val group = if (detail.item.parentId.isBlank()) "Корень справочника" else
                        entries.firstOrNull { it.id == detail.item.parentId }?.name ?: "Группа недоступна"
                    mutable.update { it.copy(catalogDetail = detail.copy(groupName = group)) }
                }
            }
            val schema = withContext(Dispatchers.IO) { active?.metadata() ?: ODataSchema(emptyMap()) }
            val cached = withContext(Dispatchers.IO) { database.details(kind.entity, item.id) }
            val preview = runCatching { JSONObject(cached?.rawJson ?: item.attributesJson) }.getOrDefault(JSONObject())
            val initial = withContext(Dispatchers.IO) { presentRecord(preview, kind, schema, database, null) }
            publish(CatalogDetailState(kind, item, initial.first, loading = !demo, updatedAt = cached?.updatedAt ?: 0, issues = initial.second))
            if (demo) return@perform
            try {
                val detail = withContext(Dispatchers.IO) {
                    val raw = checkNotNull(active).record(kind.entity, item.id, schema)
                    database.saveDetails(kind.entity, item.id, raw.toString())
                    val shown = presentRecord(raw, kind, schema, database, active)
                    CatalogDetailState(kind, CatalogItem.fromOData(raw), shown.first, loading = false, cached = false,
                        updatedAt = System.currentTimeMillis(), issues = shown.second)
                }
                publish(detail)
            } catch (error: Exception) {
                if (error is CancellationException || (error is ODataException && error.status == 401)) throw error
                publish(CatalogDetailState(kind, item, initial.first, loading = false, updatedAt = cached?.updatedAt ?: 0,
                    error = "Не удалось обновить карточку. Показаны сохранённые данные. ${readableError(error)}", issues = initial.second))
            }
        }
    }

    private fun presentRecord(raw: JSONObject, kind: CatalogKind, schema: ODataSchema, database: LocalStore, active: ODataClient?): Pair<List<DetailField>, List<String>> {
        val outline = CatalogPresentation.outline(raw, kind.entity, schema)
        val references = CatalogPresentation.references(outline)
        val labels = mutableMapOf<ReferenceKey, String>()
        val pending = mutableListOf<ReferenceKey>()
        val issues = mutableSetOf<String>()
        references.take(100).forEach { reference ->
            val local = database.catalogName(reference.collection, reference.id)
            val cached = if (local == null) database.label(reference.collection, reference.id) else null
            if (local != null) labels[reference] = local
            else {
                if (cached != null) labels[reference] = cached.label
                if (active != null && (cached == null || System.currentTimeMillis() - cached.updatedAt >= 300_000)) pending += reference
            }
        }
        pending.groupBy { it.collection }.forEach { (collection, keys) ->
            keys.chunked(20).forEach { batch ->
                try {
                    val loaded = checkNotNull(active).labels(collection, batch.map { it.id }, schema).mapKeys { it.key.lowercase(java.util.Locale.ROOT) }
                    database.saveLabels(collection, loaded)
                    loaded.forEach { (id, label) -> labels[ReferenceKey(collection, id)] = label }
                } catch (error: Exception) {
                    if (error is ODataException && error.status == 401) throw error
                    issues += "Часть связанных данных недоступна. Проверьте подключение и права в 1С."
                }
            }
        }
        if (references.any { it !in labels }) issues += "Некоторые названия связанных объектов ещё не загружены или недоступны."
        return CatalogPresentation.resolve(outline, labels) to issues.toList()
    }

    fun openDemo() = perform {
        check(!mutable.value.loggedIn)
        openStore("demo-local.db")
        val database = database()
        withContext(Dispatchers.IO) {
            if (database.catalog("customers").none { it.id == "demo-buyer-group-v7" }) {
                database.replaceCatalogs(DemoCatalogs.products, DemoCatalogs.customers, DemoCatalogs.references)
            }
        }
        mutable.value = mutable.value.copy(demoMode = true, connectionEditorAuthorized = false)
        reload()
    }

    private suspend fun openStore(name: String) {
        val opened = withContext(Dispatchers.IO) {
            LocalStore(getApplication(), name).also { database ->
                try { database.writableDatabase; database.recoverSending() } catch (error: Exception) { database.close(); throw error }
            }
        }
        store?.close()
        store = opened
    }

    private fun client() = checkNotNull(sessionClient) { "Войдите под пользователем 1С" }
    private fun database() = checkNotNull(store) { "Сначала войдите в приложение" }

    private suspend fun reload() {
        val database = database()
        val (snapshot, updatedAt) = withContext(Dispatchers.IO) { Triple(database.invoices(), database.catalog("products"), database.catalog("customers")) to database.lastCatalogSync() }
        val references = withContext(Dispatchers.IO) { database.references() }
        mutable.update { it.copy(invoices = snapshot.first, products = snapshot.second, customers = snapshot.third, lastCatalogSync = updatedAt, references = references) }
    }

    private fun isSignInRejected(error: Exception) =
        (error is ODataException && error.status == 401) || (error is MobileSettingsException && error.status in setOf(401, 403))

    private fun perform(action: suspend () -> Unit) {
        if (mutable.value.busy) return
        mutable.value = mutable.value.copy(busy = true, message = null)
        viewModelScope.launch {
            try { action() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (isSignInRejected(error)) endSession()
                mutable.value = mutable.value.copy(message = readableError(error))
            } finally { mutable.value = mutable.value.copy(busy = false, syncProgress = null) }
        }
    }

    private fun readableError(error: Exception): String = when (error) {
        is javax.net.ssl.SSLException -> "Ошибка защищённого соединения. Проверьте HTTPS-сертификат сервера"
        is java.net.SocketTimeoutException -> "Сервер не ответил вовремя. Проверьте сеть или VPN"
        is java.net.ConnectException -> "Нет соединения с сервером 1С. Проверьте сеть и доступность порта"
        is java.net.UnknownHostException -> "Сервер не найден. Проверьте адрес, интернет или VPN"
        else -> error.message ?: "Не удалось выполнить операцию"
    }

    override fun onCleared() { autoSyncJob?.cancel(); syncJob?.cancel(); sessionClient = null; store?.close() }
}
