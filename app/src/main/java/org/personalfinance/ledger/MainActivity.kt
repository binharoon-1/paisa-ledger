package org.personalfinance.ledger

import android.os.Bundle
import androidx.core.content.edit
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.activity.compose.BackHandler
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.ViewModelProvider
import androidx.activity.compose.ReportDrawnWhen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preferences = getSharedPreferences("appearance", MODE_PRIVATE)
        val factory = viewModelFactory { initializer { LedgerViewModel(applicationContext) } }
        val model = ViewModelProvider(this, factory)[LedgerViewModel::class.java]
        enableEdgeToEdge()
        setContent {
            var appearance by remember {
                mutableStateOf(Appearance.entries.find { it.name == preferences.getString("theme", null) }
                    ?: Appearance.AMOLED)
            }
            var glowEnabled by remember { mutableStateOf(preferences.getBoolean("background_glow", true)) }
            var homeOptions by remember {
                mutableStateOf(HomeOptions(
                    HomePeriod.entries.find { it.name == preferences.getString("home_period", null) } ?: HomePeriod.MONTH,
                    preferences.getBoolean("home_top_transactions", true)))
            }
            var tipsEnabled by remember { mutableStateOf(preferences.getBoolean("startup_tips", true)) }
            var guide by rememberSaveable { mutableStateOf<StartupGuide?>(null) }
            var startupChecked by rememberSaveable { mutableStateOf(false) }
            var tipIndex by rememberSaveable { mutableIntStateOf(0) }
            fun updateTips(enabled: Boolean) {
                tipsEnabled = enabled
                preferences.edit { putBoolean("startup_tips", enabled) }
                if (!enabled && guide == StartupGuide.TIP) guide = null
            }
            LaunchedEffect(Unit) {
                if (!startupChecked) {
                    val opened = model.loadedLedger.filterNotNull().first().settings != null
                    val toured = preferences.getBoolean("tour_seen", false)
                    if (!toured && !opened) guide = StartupGuide.TOUR
                    else if (opened && tipsEnabled) {
                        tipIndex = preferences.getInt("next_tip", 0).mod(startupTips.size)
                        preferences.edit { putInt("next_tip", (tipIndex + 1) % startupTips.size) }
                        guide = StartupGuide.TIP
                    }
                    startupChecked = true
                }
            }
            LaunchedEffect(appearance) {
                val dark = appearance != Appearance.LIGHT
                androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            MaterialTheme(colorScheme = remember(appearance) { financeColors(appearance) }) {
                FinanceApp(model, appearance, glowEnabled, homeOptions,
                    tipsEnabled, ::updateTips, { guide = StartupGuide.TOUR }, onHomeOptions = { options ->
                    homeOptions = options
                    preferences.edit {
                        putString("home_period", options.period.name)
                        putBoolean("home_top_transactions", options.showTopTransactions)
                    }
                }, onAppearance = {
                    appearance = it
                    preferences.edit { putString("theme", it.name) }
                }, onGlow = {
                    glowEnabled = it
                    preferences.edit { putBoolean("background_glow", it) }
                })
                val startupGuide = guide
                if (startupGuide != null) GuideDialog(startupGuide, tipIndex, onHideTips = { updateTips(false) }) {
                    if (startupGuide == StartupGuide.TOUR) preferences.edit { putBoolean("tour_seen", true) }
                    guide = null
                }
            }
        }
    }
}

data class LoadedLedger(
    val repository: LedgerRepository, val settings: LedgerSettings?,
    val accounts: List<AccountBalance>, val loans: List<LoanBalance>
)

class LedgerViewModel(context: android.content.Context) : ViewModel() {
    // Start disk work before the first composition. Never show temporary zero balances.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val loadedLedger = flow {
        val repo = LedgerRepository(LedgerDatabase.open(context))
        emitAll(repo.settings.distinctUntilChanged().flatMapLatest { settings ->
            if (settings == null) flowOf(LoadedLedger(repo, null, emptyList(), emptyList()))
            else combine(repo.accounts, repo.loans) { accounts, loans ->
                LoadedLedger(repo, settings, accounts, loans)
            }
        })
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val repository get() = checkNotNull(loadedLedger.value).repository
    val activityRows by lazy { repository.history.collectForScreen(null) }
    internal val dashboard by lazy { Dashboard(repository, viewModelScope) }
    var draft by mutableStateOf(OpeningDraft())
        private set
    var reviewed by mutableStateOf<OpeningPlan?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var saving by mutableStateOf(false)
        private set

    private fun <T> kotlinx.coroutines.flow.Flow<T>.collectForScreen(initial: T) =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    fun update(value: OpeningDraft) {
        draft = value
        reviewed = null
        error = null
    }

    fun review() {
        try {
            reviewed = reviewOpening(draft)
            error = null
        } catch (failure: IllegalArgumentException) {
            error = failure.message
        } catch (_: ArithmeticException) {
            error = "An amount or the opening net worth is out of range."
        }
    }

    fun save() {
        if (saving || reviewed == null) return
        saving = true
        viewModelScope.launch {
            try {
                repository.openLedger(draft)
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                error = "Could not save the opening balances. Try again."
            } finally {
                saving = false
            }
        }
    }
}

@Composable
private fun FinanceApp(
    model: LedgerViewModel, appearance: Appearance, glowEnabled: Boolean, homeOptions: HomeOptions,
    tipsEnabled: Boolean, onTips: (Boolean) -> Unit, onTour: () -> Unit,
    onHomeOptions: (HomeOptions) -> Unit, onAppearance: (Appearance) -> Unit, onGlow: (Boolean) -> Unit
) {
    val loadedLedger by model.loadedLedger.collectAsStateWithLifecycle()
    ReportDrawnWhen { loadedLedger != null }
    val ledger = loadedLedger ?: run {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
            contentAlignment = androidx.compose.ui.Alignment.Center) {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.ic_brand_mark),
                null, Modifier.size(96.dp))
        }
        return
    }
    val settings = ledger.settings
    val accounts = ledger.accounts
    val loans = ledger.loans
    val tabs = remember { listOf("Home", "Transactions", "Accounts", "Loans", "Settings") }
    val loanScroll = rememberLazyListState()
    val activityScroll = rememberLazyListState()
    val settingsScroll = androidx.compose.foundation.rememberScrollState()
    val accountsScroll = androidx.compose.foundation.rememberScrollState()
    val scope = rememberCoroutineScope()
    var settingsError by remember { mutableStateOf(false) }
    var managePeople by rememberSaveable { mutableStateOf(false) }
    var manageAccounts by rememberSaveable { mutableStateOf(false) }
    var showAnalytics by rememberSaveable { mutableStateOf(false) }
    var showCategories by rememberSaveable { mutableStateOf(false) }
    var savedTab by rememberSaveable { mutableStateOf("Home") }
    val tab = savedTab.takeIf { it in tabs } ?: "Home"
    val index = tabs.indexOf(tab)
    val previous = remember { mutableIntStateOf(index) }
    val slide = remember(index) { index.compareTo(previous.intValue) }
    SideEffect { previous.intValue = index }
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    var showBackup by rememberSaveable { mutableStateOf(false) }
    var quickEntry by rememberSaveable { mutableStateOf<TransactionKind?>(null) }
    var showReport by rememberSaveable { mutableStateOf(false) }
    var tabHistory by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var showActions by rememberSaveable { mutableStateOf(false) }
    var showLoanActions by rememberSaveable { mutableStateOf(false) }
    fun back() {
        when {
            quickEntry != null -> quickEntry = null
            showLoanActions -> showLoanActions = false
            showActions -> showActions = false
            showReport -> showReport = false
            showBackup -> showBackup = false
            manageAccounts -> manageAccounts = false
            managePeople -> managePeople = false
            showAnalytics -> showAnalytics = false
            showCategories -> showCategories = false
            tabHistory.isNotEmpty() -> {
                savedTab = tabHistory.last()
                tabHistory = ArrayList(tabHistory.dropLast(1))
            }
            else -> savedTab = "Home"
        }
    }
    BackHandler(enabled = tab != "Home" || tabHistory.isNotEmpty() || showBackup || showReport || showActions || quickEntry != null) { back() }
    val floatingChooser = showActions && (tab == "Transactions" || tab == "Home")
    val detail = showReport || (showActions && !floatingChooser) || quickEntry != null || showCategories || showBackup || manageAccounts || managePeople || showAnalytics
    if (floatingChooser) GlassDialog(onDismissRequest = ::back) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassTransactionActions(showLoanActions, { showLoanActions = !showLoanActions }) { kind ->
                showActions = false
                showLoanActions = false
                quickEntry = kind
            }
        }
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (glowEnabled) GlassBackdrop(appearance)
        Scaffold(containerColor = androidx.compose.ui.graphics.Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface, bottomBar = {
            if (settings != null && !detail) GlassTabs(tabs, tab) {
                quickEntry = null
                showActions = false
                showLoanActions = false
                showCategories = false
                manageAccounts = false
                if (it != tab) tabHistory = (tabHistory - it) + tab
                savedTab = it
            }
        }) { padding ->
            val detailScroll = remember(tab, showBackup, showCategories, showAnalytics, manageAccounts, managePeople, showReport, showActions, showLoanActions, quickEntry) { androidx.compose.foundation.ScrollState(0) }
            val scroll = when {
                !detail && tab == "Settings" -> settingsScroll
                !detail && tab == "Accounts" -> accountsScroll
                else -> detailScroll
            }
            val current = settings
            val home = current != null && tab == "Home" && !detail
            val title = when {
                showBackup -> "Backup and restore"
                current == null -> "Open your ledger"
                showReport -> "Generate report"
                showAnalytics -> "Financial reports"
                quickEntry != null -> "New transaction"
                showLoanActions && !floatingChooser -> "Lendings & Borrowings"
                showActions && !floatingChooser -> "Add transaction"
                manageAccounts -> "Manage accounts"
                managePeople -> "Manage people"
                showCategories -> "Categories"
                tab == "Home" -> "Overview"
                else -> tab
            }
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp)) {
                if (!showReport && !showBackup) PageHeader(title,
                    onBack = if (detail) ::back else null,
                    brand = home, menuOpen = floatingChooser,
                    onAdd = if (!detail && current != null && tab != "Settings") ({ when (tab) { "Accounts" -> manageAccounts = true; "Loans" -> managePeople = true; else -> showActions = true } }) else null)
                Column(
                    Modifier.weight(1f).fillMaxWidth().then(if (showReport) Modifier else Modifier.revealPage(title, direction = when {
                        detail || current == null -> 0
                        rtl -> -slide
                        else -> slide
                    }))
                        .then(if (home || showReport || showBackup || quickEntry != null || (!detail && (tab == "Transactions" || tab == "Loans"))) Modifier else Modifier.verticalScroll(scroll))
                        .padding(top = 6.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (showBackup) {
                        BackupScreen(model.repository, current != null, scroll) { showBackup = false }
                    } else if (current == null) {
                        HomeControl("Restore encrypted backup", Modifier.fillMaxWidth()) { showBackup = true }
                        OpeningScreen(model)
                    } else if (showReport) {
                        ReportBuilderScreen(model.repository, current, scroll, ::back)
                    } else if (showAnalytics) {
                        ReportsScreen(model.repository, current)
                    } else if (quickEntry != null) {
                        TransactionScreen(model.repository, current.date, quickEntry, ::back)
                    } else if (showActions && !floatingChooser) {
                        GlassTransactionActions(showLoanActions, { showLoanActions = !showLoanActions }) { quickEntry = it }
                    } else {
                        when (tab) {
                            "Home" -> HomeScreen(model.dashboard, current, accounts, loans, homeOptions) { showReport = true }
                            "Accounts" -> {
                                if (manageAccounts) LookupScreen(model.repository, LookupGroup.ACCOUNT, showHeading = false)
                                else if (accounts.isEmpty()) EmptyLedgerPanel("Accounts", "No accounts yet",
                                    "Add an account to track a balance.", "Manage accounts") { manageAccounts = true }
                                else AccountTiles(accounts)
                            }
                            "Loans" -> {
                                if (managePeople) LookupScreen(model.repository, LookupGroup.PERSON, showHeading = false)
                                else {
                                    if (loans.isEmpty()) EmptyLedgerPanel("Loans", "No loans yet",
                                        "Add a person here, then record a loan from Home or Transactions.",
                                        "Manage people") { managePeople = true }
                                    val balances = remember(loans) { loanSummaries(loans) }
                                    LazyColumn(Modifier.fillMaxSize(), state = loanScroll,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        items(balances, key = { it.personId }) { LoanTile(it) }
                                    }
                                }
                            }
                            "Transactions" -> TransactionScreen(model.repository, current.date,
                                historyRows = model.activityRows, listState = activityScroll)
                            "Settings" -> if (showCategories) {
                                LookupScreen(model.repository, LookupGroup.CATEGORY, showHeading = false)
                            } else {
                                SettingsContent(appearance, glowEnabled, current.fiscalMonth, homeOptions, onHomeOptions, tipsEnabled, onTips, onTour, onAppearance, onGlow, { month ->
                                    scope.launch {
                                        try {
                                            model.repository.setFiscalMonth(month)
                                            settingsError = false
                                        } catch (failure: CancellationException) {
                                            throw failure
                                        } catch (_: Exception) {
                                            settingsError = true
                                        }
                                    }
                                }, { showCategories = true }, { showBackup = true }, { showAnalytics = true })
                                if (settingsError) Text("Could not update the financial year.", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OpeningScreen(model: LedgerViewModel) {
    val draft = model.draft
    val plan = model.reviewed
    BackHandler(enabled = plan != null) { if (!model.saving) model.update(draft) }
    if (plan == null) {
        OpeningField("Opening date (YYYY-MM-DD)", draft.date) { model.update(draft.copy(date = it)) }
        OpeningField("Financial-year start month (1–12)", draft.fiscalMonth) {
            model.update(draft.copy(fiscalMonth = it))
        }
        Text("Opening accounts", style = MaterialTheme.typography.titleMedium)
        draft.accounts.forEachIndexed { index, account ->
            fun edit(updated: OpeningAccount) {
                model.update(draft.copy(accounts = draft.accounts.mapIndexed { i, item -> if (i == index) updated else item }))
            }
            Column(Modifier.fillMaxWidth().glass().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OpeningField("Account name", account.name) { edit(account.copy(name = it)) }
                Choice("Account type", account.type, LookupGroup.ACCOUNT.types.map {
                    it to it.lowercase().replaceFirstChar(Char::uppercase)
                }) { edit(account.copy(type = it)) }
                OpeningField("Opening balance in PKR", account.amount, money = true) { edit(account.copy(amount = it)) }
                UtilityButton(UtilityIcon.CLEAR, label = "Remove opening account") {
                    model.update(draft.copy(accounts = draft.accounts.filterIndexed { i, _ -> i != index }))
                }
            }
        }
        HomeControl("Add opening account", Modifier.fillMaxWidth()) {
            model.update(draft.copy(accounts = draft.accounts + OpeningAccount()))
        }
        Text("Outstanding loans")
        draft.loans.forEachIndexed { index, loan ->
            fun edit(updated: OpeningLoan) {
                model.update(draft.copy(loans = draft.loans.mapIndexed { i, item ->
                    if (i == index) updated else item
                }))
            }
            OpeningField("Person for loan ${index + 1}", loan.name) { edit(loan.copy(name = it)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeControl("Owed to you", selected = loan.direction == Direction.RECEIVABLE) {
                    edit(loan.copy(direction = Direction.RECEIVABLE))
                }
                HomeControl("You owe", selected = loan.direction == Direction.PAYABLE) {
                    edit(loan.copy(direction = Direction.PAYABLE))
                }
            }
            OpeningField("Remaining principal in PKR", loan.amount, money = true) { edit(loan.copy(amount = it)) }
            HomeControl("Remove loan ${index + 1}") {
                model.update(draft.copy(loans = draft.loans.filterIndexed { i, _ -> i != index }))
            }
        }
        HomeControl("Add opening loan", Modifier.fillMaxWidth()) {
            model.update(draft.copy(loans = draft.loans + OpeningLoan()))
        }
        HomeControl(if (draft.accounts.isEmpty() && draft.loans.isEmpty()) "Review empty ledger" else "Review opening balances",
            Modifier.fillMaxWidth(), selected = true, onClick = model::review)
    } else {
        Text("Balances at the start of ${plan.date}")
        plan.accounts.forEach { Text("${it.name}   PKR ${displayPkr(it.amount)}") }
        plan.loans.forEach {
            val label = if (it.direction == Direction.RECEIVABLE) "Owed to you" else "You owe"
            Text("${it.name} · $label · PKR ${displayPkr(it.amount)}")
        }
        Text("Opening net worth PKR ${displayPkr(plan.netWorth)}")
        HomeControl(if (model.saving) "Saving…" else "Confirm and open ledger",
            Modifier.fillMaxWidth(), enabled = !model.saving, selected = true, onClick = model::save)
        HomeControl("Edit balances", enabled = !model.saving) { model.update(draft) }
    }
    model.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
internal fun OpeningField(label: String, value: String, money: Boolean = false, update: (String) -> Unit) {
    GlassField(label, value, transformation = if (money) moneyGrouping
        else androidx.compose.ui.text.input.VisualTransformation.None, onChange = update)
}
