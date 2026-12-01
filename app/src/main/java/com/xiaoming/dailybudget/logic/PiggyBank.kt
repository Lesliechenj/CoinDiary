package com.xiaoming.dailybudget.logic

import com.xiaoming.dailybudget.data.BudgetRuleEntity
import com.xiaoming.dailybudget.data.SavingEntity
import com.xiaoming.dailybudget.data.TransactionEntity
import java.time.LocalDate
import java.time.YearMonth

/**
 * 存钱罐。
 *
 * 一句话公式：
 *   存钱罐 = 预算结余 + 攒进去的钱
 *
 * 这两块钱来路不同，必须分开算再相加：
 *   预算结余 —— 每天少花一点，自然留下来的（由 [BudgetCalculator] 管）
 *   攒的钱   —— 主动省下或额外赚到，手动记进来的（[SavingEntity]）
 * 合在一起才是「现在手上能动用多少」，也正是心愿单判断买不买得起的那个数。
 *
 * 攒钱不进支出表，所以它不会让任何一天的结余变好看，
 * 也不会影响月视图、分类占比 —— 那几处看的是「花在哪了」，不是「攒了多少」。
 */
object PiggyBank {

    /**
     * 算某段时间内攒了多少钱，含首尾两天。
     *
     * @param from 起点，传 null 表示不限（从最早的一笔算起）
     * @param until 终点，晚于这一天的记录不计入
     */
    fun savedBetween(
        savings: List<SavingEntity>,
        from: LocalDate?,
        until: LocalDate
    ): Long = savings.sumOf { item ->
        val date = runCatching { LocalDate.parse(item.date) }.getOrNull()
        when {
            date == null -> 0L
            date.isAfter(until) -> 0L
            from != null && date.isBefore(from) -> 0L
            else -> item.amountCents
        }
    }

    /**
     * 一个存钱罐的四个来源。
     * 拆成几个数而不是只留一个总数，是为了界面上能说清「这钱哪来的、去哪了」。
     */
    data class Stat(
        /** 这段时间分到的预算 */
        val budgetCents: Long,
        /** 这段时间花掉的（日常消费，不含心愿） */
        val spentCents: Long,
        /** 这段时间攒进去的（预算之外多出来的钱） */
        val savedCents: Long,
        /** 这段时间实现心愿花掉的（从存钱罐出，不占日预算） */
        val wishSpentCents: Long = 0L
    ) {
        /** 预算结余：预算 − 已花，超支时为负 */
        val budgetBalanceCents: Long get() = budgetCents - spentCents

        /** 存钱罐总额：预算结余 + 额外攒的 − 心愿花掉的 */
        val totalCents: Long get() = budgetBalanceCents + savedCents - wishSpentCents

        /** 攒过钱没有（界面上决定要不要多显示一行「其中攒了」） */
        val hasSaving: Boolean get() = savedCents != 0L

        /** 实现过心愿没有 */
        val hasWish: Boolean get() = wishSpentCents != 0L
    }

    /** 某段时间内实现心愿花掉的钱，含首尾两天 */
    private fun wishSpentBetween(
        transactions: List<TransactionEntity>,
        from: LocalDate,
        until: LocalDate
    ): Long = transactions
        .filter { it.excludedFromDaily }
        .filter { item ->
            val date = runCatching { LocalDate.parse(item.date) }.getOrNull() ?: return@filter false
            !date.isBefore(from) && !date.isAfter(until)
        }
        .sumOf { it.amountCents }

    /**
     * 本月 1 号到今天的存钱罐。
     *
     * 首页已经改成看总存钱罐了，这个口径留给「本月自己攒了多少」的对照场景。
     */
    fun monthToDate(
        today: LocalDate,
        transactions: List<TransactionEntity>,
        rules: List<BudgetRuleEntity>,
        savings: List<SavingEntity>
    ): Stat {
        val month = BudgetCalculator.monthToDateStat(today, transactions, rules)
        val firstDay = YearMonth.from(today).atDay(1)
        return Stat(
            budgetCents = month.budgetCents,
            spentCents = month.spentCents,
            savedCents = savedBetween(savings, firstDay, today),
            wishSpentCents = wishSpentBetween(transactions, firstDay, today)
        )
    }

    /**
     * 从记账第一天到今天的存钱罐 —— 首页那张卡和心愿单都用它。
     *
     * 为什么首页用总口径而不是本月？
     * 「攒钱」这件事本来就是跨月的：10 月攒下的 200，不会因为翻到 11 月就消失。
     * 用「本月」会让用户月初打开 App 发现钱全没了，那是 bug 不是功能。
     */
    fun total(
        today: LocalDate,
        transactions: List<TransactionEntity>,
        rules: List<BudgetRuleEntity>,
        savings: List<SavingEntity>
    ): Stat {
        val summary = BudgetCalculator.calculate(today, transactions, rules)
        return Stat(
            budgetCents = summary.totalBudgetCents,
            spentCents = summary.totalSpentCents,
            savedCents = savedBetween(savings, null, today),
            wishSpentCents = summary.wishSpentCents
        )
    }
}
