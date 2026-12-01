package com.xiaoming.dailybudget

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xiaoming.dailybudget.data.SavingEntity
import com.xiaoming.dailybudget.data.TransactionEntity
import com.xiaoming.dailybudget.ui.AddSavingDialog
import com.xiaoming.dailybudget.ui.AddTransactionDialog
import com.xiaoming.dailybudget.ui.BudgetScreen
import com.xiaoming.dailybudget.ui.CalendarScreen
import com.xiaoming.dailybudget.ui.DashedDivider
import com.xiaoming.dailybudget.ui.DetailScreen
import com.xiaoming.dailybudget.ui.HomeScreen
import com.xiaoming.dailybudget.ui.WishScreen
import com.xiaoming.dailybudget.ui.theme.DailyBudgetTheme
import com.xiaoming.dailybudget.util.toChineseDate
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            DailyBudgetTheme {
                AppRoot()
            }
        }
    }
}

/** 底部五项只要文字，不要图标药丸 —— 票据风格不需要 Material 的胶囊指示器 */
private val TABS = listOf("今天", "日历", "心愿", "明细", "预算")

private val TAB_TITLES = listOf("碎银集", "月视图", "心愿单", "明细", "预算设置")

/** 预算页不需要「记一笔」按钮，其他页都要 */
private const val TAB_BUDGET = 4

/** 心愿页的按钮是「加心愿」，不是「记一笔」 */
private const val TAB_WISH = 2

@Composable
private fun AppRoot() {
    val viewModel: AppViewModel = viewModel()

    val summary by viewModel.summary.collectAsStateWithLifecycle()
    // 存钱罐统一用总口径：从记账第一天累计，钱不会在月初凭空消失
    val piggyTotal by viewModel.piggyTotal.collectAsStateWithLifecycle()
    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val rules by viewModel.rules.collectAsStateWithLifecycle()
    val wishes by viewModel.wishes.collectAsStateWithLifecycle()
    val savings by viewModel.savings.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableStateOf(0) }
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    // 攒钱弹窗单独一个，跟「记一笔」不共用：一个花钱一个存钱，别让人看错
    var showSavingDialog by rememberSaveable { mutableStateOf(false) }
    var showWishDialog by rememberSaveable { mutableStateOf(false) }
    // 记一笔时预填的日期（日历页点某天补记），null 表示今天
    var addDateKey by rememberSaveable { mutableStateOf<String?>(null) }
    // 正在编辑的记录；null 表示这次是新增
    var editingTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var editingSaving by remember { mutableStateOf<SavingEntity?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val todayKey = LocalDate.now().toString()
    val todayTransactions = remember(transactions, todayKey) {
        transactions.filter { it.date == todayKey }
    }

    // 删除立刻执行，同时给一次「撤销」的机会 —— 记账 App 最怕手滑
    fun deleteTransaction(item: TransactionEntity) {
        viewModel.deleteTransaction(item)
        // 心愿关联的那笔支出没有撤销：它的 id 被心愿表引用着，重插会打断关联
        if (item.excludedFromDaily) return
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = "已删除 1 笔记录",
                actionLabel = "撤销"
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.restoreTransaction(item)
            }
        }
    }

    fun deleteSaving(item: SavingEntity) {
        viewModel.deleteSaving(item)
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = "已删除 1 笔攒钱",
                actionLabel = "撤销"
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.restoreSaving(item)
            }
        }
    }

    fun openAddFor(date: LocalDate?) {
        editingTx = null
        addDateKey = date?.toString()
        showAddDialog = true
    }

    fun openEdit(item: TransactionEntity) {
        editingTx = item
        addDateKey = null
        showAddDialog = true
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AppHeader(
                title = TAB_TITLES[tab],
                subtitle = LocalDate.now().toChineseDate()
            )
        },
        bottomBar = {
            AppBottomBar(selected = tab, onSelect = { tab = it })
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (tab != TAB_BUDGET) {
                val wishMode = tab == TAB_WISH
                ExtendedFloatingActionButton(
                    onClick = {
                        if (wishMode) {
                            showWishDialog = true
                        } else {
                            openAddFor(null)
                        }
                    },
                    shape = RoundedCornerShape(6.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = {
                        Text(
                            text = if (wishMode) "加心愿" else "记一笔",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (tab) {
                0 -> HomeScreen(
                    summary = summary,
                    piggyTotal = piggyTotal,
                    rules = rules,
                    todayTransactions = todayTransactions,
                    onDelete = ::deleteTransaction,
                    onEdit = ::openEdit,
                    onAddSaving = {
                        editingSaving = null
                        showSavingDialog = true
                    },
                    onOpenBudget = { tab = TAB_BUDGET }
                )
                1 -> CalendarScreen(
                    transactions = transactions,
                    rules = rules,
                    savings = savings,
                    onDelete = ::deleteTransaction,
                    onEdit = ::openEdit,
                    onAddForDate = { date -> openAddFor(date) }
                )
                2 -> WishScreen(
                    wishes = wishes,
                    piggyTotal = piggyTotal,
                    startDate = summary.startDate,
                    showAddDialog = showWishDialog,
                    onShowAddDialog = { showWishDialog = it },
                    onAdd = viewModel::addWish,
                    onAchieve = viewModel::achieveWish,
                    onUndo = viewModel::undoWish,
                    onDelete = viewModel::deleteWish
                )
                3 -> DetailScreen(
                    transactions = transactions,
                    rules = rules,
                    savings = savings,
                    onDelete = ::deleteTransaction,
                    onDeleteSaving = ::deleteSaving,
                    onEdit = ::openEdit,
                    onEditSaving = { item ->
                        editingSaving = item
                        showSavingDialog = true
                    }
                )
                else -> BudgetScreen(
                    rules = rules,
                    onSetDefault = viewModel::setDefaultBudget,
                    onSetWeekday = viewModel::setWeekdayBudget,
                    onClearWeekday = viewModel::clearWeekdayBudget,
                    onSetDate = viewModel::setDateBudget,
                    onDeleteRule = viewModel::deleteRule
                )
            }
        }
    }

    if (showSavingDialog) {
        AddSavingDialog(
            initial = editingSaving,
            onDismiss = {
                showSavingDialog = false
                editingSaving = null
            },
            onConfirm = { source, amountCents, date ->
                val target = editingSaving
                if (target == null) {
                    viewModel.addSaving(source, amountCents, date)
                } else {
                    viewModel.updateSaving(
                        target.copy(source = source, amountCents = amountCents, date = date.toString())
                    )
                }
                showSavingDialog = false
                editingSaving = null
            }
        )
    }

    if (showAddDialog) {
        AddTransactionDialog(
            initial = editingTx,
            initialDate = addDateKey
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: LocalDate.now(),
            onDismiss = {
                showAddDialog = false
                addDateKey = null
                editingTx = null
            },
            onConfirm = { date, amountCents, category, note ->
                val target = editingTx
                if (target == null) {
                    viewModel.addExpense(date, amountCents, category, note)
                } else {
                    viewModel.updateExpense(
                        target.copy(
                            date = date.toString(),
                            amountCents = amountCents,
                            category = category,
                            note = note
                        )
                    )
                }
                showAddDialog = false
                addDateKey = null
                editingTx = null
            }
        )
    }
}

/** 顶部：标题左对齐，日期靠右，下面一条虚线像票据抬头 */
@Composable
private fun AppHeader(title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.weight(1f))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 2.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        DashedDivider()
    }
}

/** 底部：纯文字 + 一条短横线表示选中，安静地待在页面底部 */
@Composable
private fun AppBottomBar(selected: Int, onSelect: (Int) -> Unit) {
    val hairline = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surface
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(surface)
            .drawBehind {
                drawLine(
                    color = hairline,
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = 2f
                )
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
        ) {
            TABS.forEachIndexed { index, label ->
                val active = index == selected
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelect(index) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Spacer(Modifier.height(5.dp))
                    Box(
                        Modifier
                            .width(16.dp)
                            .height(2.dp)
                            .background(
                                color = if (active) MaterialTheme.colorScheme.onSurface else Color.Transparent
                            )
                    )
                }
            }
        }
    }
}
