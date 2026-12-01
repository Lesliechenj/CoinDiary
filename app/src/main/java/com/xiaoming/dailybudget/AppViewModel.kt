package com.xiaoming.dailybudget

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xiaoming.dailybudget.data.AppDatabase
import com.xiaoming.dailybudget.data.BudgetRuleEntity
import com.xiaoming.dailybudget.data.BudgetRuleEntity.Companion.TYPE_DATE
import com.xiaoming.dailybudget.data.BudgetRuleEntity.Companion.TYPE_DEFAULT
import com.xiaoming.dailybudget.data.BudgetRuleEntity.Companion.TYPE_WEEKDAY
import com.xiaoming.dailybudget.data.SavingEntity
import com.xiaoming.dailybudget.data.TransactionEntity
import com.xiaoming.dailybudget.data.WishEntity
import com.xiaoming.dailybudget.logic.BudgetCalculator
import com.xiaoming.dailybudget.logic.PiggyBank
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

/**
 * 全局状态管理：读数据库、算汇总、写数据。
 * 界面上显示的所有数字都从这里来。
 */
class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val db = AppDatabase.get(app)
    private val transactionDao = db.transactionDao()
    private val budgetRuleDao = db.budgetRuleDao()
    private val wishDao = db.wishDao()
    private val savingDao = db.savingDao()

    /** 全部支出记录（数据库一变，这个流就自动推新值） */
    val transactions: StateFlow<List<TransactionEntity>> = transactionDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 全部预算规则 */
    val rules: StateFlow<List<BudgetRuleEntity>> = budgetRuleDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 全部心愿（未实现在前） */
    val wishes: StateFlow<List<WishEntity>> = wishDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 全部攒钱记录（新的在前） */
    val savings: StateFlow<List<SavingEntity>> = savingDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * 「今天」这个日期本身也是一份状态。
     *
     * 光靠数据库变化驱动计算是不够的：App 一直开着跨过零点，
     * 没有任何数据变化，界面就会一直停在昨天。这里每分钟对一次表，
     * 日期一变，所有依赖它的汇总自动重算。
     */
    private val todayFlow = MutableStateFlow(LocalDate.now())

    init {
        viewModelScope.launch {
            while (true) {
                delay(60_000)
                val now = LocalDate.now()
                if (now != todayFlow.value) todayFlow.value = now
            }
        }
    }

    /** 汇总结果：今日预算、今日已花、结转、总剩余 */
    val summary: StateFlow<BudgetCalculator.Summary> =
        combine(transactions, rules, todayFlow) { txs, rs, today ->
            BudgetCalculator.calculate(today, txs, rs)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            BudgetCalculator.calculate(LocalDate.now(), emptyList(), emptyList())
        )

    /**
     * 本月的统计（整月口径），只用于日历/月视图那种「看整月」的场景。
     */
    val monthStat: StateFlow<BudgetCalculator.MonthStat> =
        combine(transactions, rules, todayFlow) { txs, rs, today ->
            BudgetCalculator.monthStat(YearMonth.from(today), txs, rs)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            BudgetCalculator.monthStat(YearMonth.now(), emptyList(), emptyList())
        )

    /**
     * 「本月 1 号至今」的统计，留给需要按月对照的场景。
     */
    val monthToDateStat: StateFlow<BudgetCalculator.MonthStat> =
        combine(transactions, rules, todayFlow) { txs, rs, today ->
            BudgetCalculator.monthToDateStat(today, txs, rs)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            BudgetCalculator.monthToDateStat(LocalDate.now(), emptyList(), emptyList())
        )

    /**
     * 本月 1 号到今天的存钱罐。
     */
    val piggyMonth: StateFlow<PiggyBank.Stat> =
        combine(transactions, rules, savings, todayFlow) { txs, rs, sv, today ->
            PiggyBank.monthToDate(today, txs, rs, sv)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            PiggyBank.monthToDate(LocalDate.now(), emptyList(), emptyList(), emptyList())
        )

    /**
     * 从记账第一天到今天的总存钱罐 —— 首页和心愿单都用这个。
     * 攒钱是跨月的事，只有总口径才不会让钱在月初消失。
     */
    val piggyTotal: StateFlow<PiggyBank.Stat> =
        combine(transactions, rules, savings, todayFlow) { txs, rs, sv, today ->
            PiggyBank.total(today, txs, rs, sv)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            PiggyBank.total(LocalDate.now(), emptyList(), emptyList(), emptyList())
        )

    /** 记一笔攒钱：方式 + 金额，默认记在今天 */
    fun addSaving(source: String, amountCents: Long, date: LocalDate = LocalDate.now()) {
        val trimmed = source.trim()
        if (trimmed.isEmpty() || amountCents <= 0L) return
        viewModelScope.launch {
            savingDao.insert(
                SavingEntity(
                    source = trimmed,
                    amountCents = amountCents,
                    date = date.toString(),
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun deleteSaving(item: SavingEntity) {
        viewModelScope.launch { savingDao.delete(item) }
    }

    /** 撤销删除：把刚才删掉的那条重新插回去（id 会变，内容不变） */
    fun restoreSaving(item: SavingEntity) {
        viewModelScope.launch { savingDao.insert(item.copy(id = 0)) }
    }

    /** 记一笔支出 */
    fun addExpense(date: LocalDate, amountCents: Long, category: String, note: String) {
        viewModelScope.launch {
            transactionDao.insert(
                TransactionEntity(
                    date = date.toString(),
                    amountCents = amountCents,
                    category = category,
                    note = note.trim(),
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun deleteTransaction(item: TransactionEntity) {
        viewModelScope.launch { transactionDao.delete(item) }
    }

    /**
     * 撤销删除：把刚才删掉的那条重新插回去。
     * id 会变（自增主键），但日期、金额、分类、备注原样保留。
     * 心愿关联的那笔支出不走这里 —— 它的 id 被 wish 表引用着，重插会破坏关联。
     */
    fun restoreTransaction(item: TransactionEntity) {
        viewModelScope.launch { transactionDao.insert(item.copy(id = 0)) }
    }

    /** 改一笔已记下的支出；日期变了也能一并挪动 */
    fun updateExpense(item: TransactionEntity) {
        if (item.amountCents <= 0L) return
        viewModelScope.launch {
            transactionDao.update(item.copy(note = item.note.trim()))
        }
    }

    /** 改一笔攒钱；日期、方式、金额都能调 */
    fun updateSaving(item: SavingEntity) {
        val trimmed = item.source.trim()
        if (trimmed.isEmpty() || item.amountCents <= 0L) return
        viewModelScope.launch {
            savingDao.update(item.copy(source = trimmed))
        }
    }

    /** 改默认日预算：从今天起生效，过去的日期仍按当时的预算算 */
    fun setDefaultBudget(amountCents: Long) {
        viewModelScope.launch {
            budgetRuleDao.insert(
                BudgetRuleEntity(
                    type = TYPE_DEFAULT,
                    amountCents = amountCents,
                    effectiveDate = LocalDate.now().toString(),
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    /** 设置周几的预算：从今天起，每个星期这一天都按这个金额算 */
    fun setWeekdayBudget(weekday: Int, amountCents: Long) {
        viewModelScope.launch {
            budgetRuleDao.insert(
                BudgetRuleEntity(
                    type = TYPE_WEEKDAY,
                    amountCents = amountCents,
                    weekday = weekday,
                    effectiveDate = LocalDate.now().toString(),
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    /** 取消某个星期几的预算，那天回到「跟随默认」 */
    fun clearWeekdayBudget(weekday: Int) {
        viewModelScope.launch { budgetRuleDao.deleteWeekdayRules(weekday) }
    }

    /** 只给某一天单独设预算：优先级最高，只影响那一天 */
    fun setDateBudget(date: LocalDate, amountCents: Long) {
        viewModelScope.launch {
            // 同一天设第二次时，先清掉旧值，否则列表里会并排出现两条同一日期
            budgetRuleDao.deleteDateRules(date.toString())
            budgetRuleDao.insert(
                BudgetRuleEntity(
                    type = TYPE_DATE,
                    amountCents = amountCents,
                    specificDate = date.toString(),
                    effectiveDate = date.toString(),
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    /** 删除一条预算规则（删掉后那天会退回上一级预算） */
    fun deleteRule(rule: BudgetRuleEntity) {
        viewModelScope.launch { budgetRuleDao.delete(rule) }
    }

    // ---------- 心愿单 ----------

    fun addWish(name: String, priceCents: Long, note: String = "") {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || priceCents <= 0L) return
        viewModelScope.launch {
            wishDao.insert(
                WishEntity(
                    name = trimmed,
                    priceCents = priceCents,
                    note = note.trim(),
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    /**
     * 实现心愿：往账本里记一笔支出（标记为「不计入日结余」）→ 存钱罐自动减少。
     *
     * 为什么标记 excludedFromDaily？
     * 心愿是拿存钱罐里跨月攒下的钱买的。如果按普通支出处理，它会整笔压在今天，
     * 今日结余瞬间变成 −899，用户明明买得起却看到一片红。
     * 所以这笔钱只从存钱罐里扣，不进日结余、不进「本月已花」，但在明细里看得到。
     */
    fun achieveWish(item: WishEntity, from: String) {
        if (item.achieved) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val txId = transactionDao.insertReturningId(
                TransactionEntity(
                    date = LocalDate.now().toString(),
                    amountCents = item.priceCents,
                    category = "心愿",
                    note = item.name,
                    createdAt = now,
                    excludedFromDaily = true
                )
            )
            wishDao.update(
                item.copy(
                    achievedAt = now,
                    achievedFrom = from,
                    transactionId = txId
                )
            )
        }
    }

    /** 撤销实现：把那笔支出删掉，心愿回到未实现 */
    fun undoWish(item: WishEntity) {
        viewModelScope.launch {
            item.transactionId?.let { transactionDao.deleteById(it) }
            wishDao.update(item.copy(achievedAt = null, achievedFrom = null, transactionId = null))
        }
    }

    /** 删除心愿（如果已经实现，连带删掉那笔支出） */
    fun deleteWish(item: WishEntity) {
        viewModelScope.launch {
            item.transactionId?.let { transactionDao.deleteById(it) }
            wishDao.delete(item)
        }
    }
}
