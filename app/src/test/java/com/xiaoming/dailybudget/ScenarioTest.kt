package com.xiaoming.dailybudget

import com.xiaoming.dailybudget.data.BudgetRuleEntity
import com.xiaoming.dailybudget.data.BudgetRuleEntity.Companion.TYPE_DATE
import com.xiaoming.dailybudget.data.BudgetRuleEntity.Companion.TYPE_DEFAULT
import com.xiaoming.dailybudget.data.SavingEntity
import com.xiaoming.dailybudget.data.TransactionEntity
import com.xiaoming.dailybudget.logic.BudgetCalculator
import com.xiaoming.dailybudget.logic.PiggyBank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * 真实使用场景测试 —— 每个用例都是一个普通人的真实用法。
 *
 * 这些用例最初是为了「找不合理」写的：先把当前行为钉死，再看数字对不对。
 * 现在它们的作用反过来了：**固定住修好之后的行为**，将来谁改坏了会立刻报错。
 */
class ScenarioTest {

    private fun tx(date: String, yuan: Long, excluded: Boolean = false) = TransactionEntity(
        date = date,
        amountCents = yuan * 100,
        category = if (excluded) "心愿" else "餐饮",
        note = "",
        createdAt = 1L,
        excludedFromDaily = excluded
    )

    private fun defaultRule(yuan: Long, from: String) = BudgetRuleEntity(
        type = TYPE_DEFAULT,
        amountCents = yuan * 100,
        effectiveDate = from,
        createdAt = 1L
    )

    private fun saving(date: String, yuan: Long, source: String = "卖掉闲置") = SavingEntity(
        source = source,
        amountCents = yuan * 100,
        date = date,
        createdAt = 1L
    )

    // ============================================================
    // 场景 1：攒钱只算「预算之外」的钱
    // ============================================================

    /**
     * 日预算 30，两天一分没花，卖掉闲置得了 15。
     *
     * 这 15 是预算之外真多出来的钱，加上去是对的：60 + 15 = 75。
     *
     * 反过来说，「少喝奶茶省下 15」不能记在这里 —— 那笔钱本来就没花，
     * 已经自动留在 60 的预算结余里了，再记一遍会让存钱罐凭空变 75。
     * 所以攒钱弹窗的预设只剩「卖掉闲置 / 兼职 / 红包 / 退款」这几类。
     */
    @Test
    fun `场景1 预算外的收入才加进存钱罐`() {
        val rules = listOf(defaultRule(30, "2026-11-01"))
        val savings = listOf(saving("2026-11-02", 15))
        val today = LocalDate.parse("2026-11-02")

        val piggy = PiggyBank.total(today, emptyList(), rules, savings)

        assertEquals(6000L, piggy.budgetCents)
        assertEquals(0L, piggy.spentCents)
        assertEquals(1500L, piggy.savedCents)
        assertEquals(7500L, piggy.totalCents)
    }

    // ============================================================
    // 场景 2：跨月之后，攒的钱还在不在？
    // ============================================================

    /**
     * 10 月 15 日卖闲置攒了 200，11 月 1 日打开首页。
     *
     * 首页用的是总口径，所以 200 元一分不少地在存钱罐里。
     * 以前首页只算「本月至今」，11 月 1 日会显示成 30 元，用户会以为钱丢了。
     */
    @Test
    fun `场景2 跨月后攒的钱仍然在存钱罐里`() {
        val rules = listOf(defaultRule(30, "2026-10-01"))
        val savings = listOf(saving("2026-10-15", 200))
        val today = LocalDate.parse("2026-11-01")

        val home = PiggyBank.total(today, emptyList(), rules, savings)
        val wish = PiggyBank.total(today, emptyList(), rules, savings)

        // 10/1 到 11/1 共 32 天 × 30 = 960，加攒的 200 = 1160
        assertEquals(96000L, home.budgetCents)
        assertEquals(20000L, home.savedCents)
        assertEquals(116000L, home.totalCents)
        // 首页和心愿单是同一个数，不会再各说各话
        assertEquals(home.totalCents, wish.totalCents)
    }

    // ============================================================
    // 场景 3：首页三个数字之间能加得起来
    // ============================================================

    /**
     * 10 月 1 日开始记账，日预算 30，10 月 1 日花了 20，之后没花。11 月 3 日看首页：
     *
     *   大字「今日结余」  = 30（只有今天）
     *   三栏「之前结余」  = 970（从 10 月 1 日一路累计）
     *   存钱罐          = 1000（= 970 + 30）
     *
     * 存钱罐换成总口径之后，三栏相加正好等于存钱罐里的预算部分。
     */
    @Test
    fun `场景3 三栏相加等于存钱罐`() {
        val rules = listOf(defaultRule(30, "2026-10-01"))
        val txs = listOf(tx("2026-10-01", 20))
        val today = LocalDate.parse("2026-11-03")

        val summary = BudgetCalculator.calculate(today, txs, rules)
        val piggy = PiggyBank.total(today, txs, rules, emptyList())

        assertEquals(3000L, summary.todayBalanceCents)
        assertEquals(97000L, summary.carriedInCents)
        assertEquals(100000L, summary.carriedInCents + summary.todayBalanceCents)
        assertEquals(100000L, piggy.totalCents)
    }

    // ============================================================
    // 场景 4：第一次用 App 就补记了一笔上个月的账
    // ============================================================

    /**
     * 今天 11 月 5 日，第一次打开 App，设了日预算 30。
     * 然后把 11 月 3 日花掉的 50 元补记进去。
     *
     * 11 月 3、4 日没有任何预算规则生效（规则 11-05 才生效）。
     * 以前那两天预算算 0，用户一装 App 就背上 −50。
     * 现在只有「账本起点之后、却没有任何规则」的日子，用最早那条默认预算兜底：
     * 11/3 预算 30 花 50 → −20，11/4 预算 30 花 0 → +30，累计 +10。
     */
    @Test
    fun `场景4 补记旧账不再一上来就欠钱`() {
        val rules = listOf(defaultRule(30, "2026-11-05"))
        val txs = listOf(tx("2026-11-03", 50))
        val today = LocalDate.parse("2026-11-05")

        val summary = BudgetCalculator.calculate(today, txs, rules)

        assertEquals(LocalDate.parse("2026-11-03"), summary.startDate)
        // 11/3: 30-50=-20，11/4: 30-0=+30 → 累计 10
        assertEquals(1000L, summary.carriedInCents)
        assertEquals(3000L, summary.todayBalanceCents)
        assertEquals(4000L, summary.totalRemainingCents)
    }

    /** 兜底不能倒灌到账本起点之前：翻到更早的月份不该凭空出现一整月预算 */
    @Test
    fun `场景4b 兜底不影响账本起点之前的月份`() {
        val rules = listOf(defaultRule(30, "2026-11-05"))
        val txs = listOf(tx("2026-11-03", 50))

        val january = BudgetCalculator.monthStat(YearMonth.of(2026, 1), txs, rules)

        assertEquals(0L, january.budgetCents)
        assertEquals(0L, january.spentCents)
    }

    // ============================================================
    // 场景 5：同一天把预算改了两次
    // ============================================================

    /**
     * 同一天设两次单独预算，生效的永远是最新那条。
     * ViewModel 在写入前会先清掉同日旧规则，所以列表里不会并排出现两条。
     */
    @Test
    fun `场景5 同一天以最新预算为准`() {
        val older = BudgetRuleEntity(
            type = TYPE_DATE, amountCents = 5000,
            specificDate = "2026-11-05", effectiveDate = "2026-11-05", createdAt = 1L
        )
        val newer = older.copy(amountCents = 8000, createdAt = 2L)

        assertEquals(
            8000L,
            BudgetCalculator.budgetForDay(LocalDate.parse("2026-11-05"), listOf(older, newer))
        )
    }

    // ============================================================
    // 场景 6：月视图的「消费日均」
    // ============================================================

    /**
     * 11 月只有 2 天花过钱，日均按「有消费的天数」平均，显示 150 元/天。
     * 这是刻意的：只按有花钱的日子算，才看得出「我花钱的那天到底花了多少」。
     */
    @Test
    fun `场景6 日均只按有消费的天数算`() {
        val rules = listOf(defaultRule(30, "2026-11-01"))
        val txs = listOf(tx("2026-11-03", 200), tx("2026-11-10", 100))

        val stat = BudgetCalculator.monthToDateStat(LocalDate.parse("2026-11-10"), txs, rules)

        assertEquals(2, stat.activeDays)
        assertEquals(15000L, stat.dailyAverageCents)
    }

    // ============================================================
    // 场景 7：月中才开始记账
    // ============================================================

    /**
     * 用户 11 月 20 日才第一次装 App 设预算。
     * 11 月 1–19 日没有生效的预算规则，也不在账本起点之后（起点就是 11-20），
     * 所以那些天的预算都是 0，存钱罐不会虚高成「20 天 × 30」。
     */
    @Test
    fun `场景7 月中才开始记账时前几天预算为0`() {
        val rules = listOf(defaultRule(30, "2026-11-20"))
        val today = LocalDate.parse("2026-11-20")

        val piggy = PiggyBank.total(today, emptyList(), rules, emptyList())

        assertEquals(3000L, piggy.budgetCents)
        assertEquals(3000L, piggy.totalCents)
    }

    @Test
    fun `场景7b 老用户月初正常累计`() {
        val rules = listOf(defaultRule(30, "2026-10-01"))
        val today = LocalDate.parse("2026-11-05")

        val piggy = PiggyBank.total(today, emptyList(), rules, emptyList())

        assertEquals(108000L, piggy.totalCents)  // 10/1 到 11/5 共 36 天 × 30
    }

    // ============================================================
    // 场景 8：实现心愿，会不会把今天打穿？
    // ============================================================

    /**
     * 攒了 1080 元（10 月 1 日起 36 天 × 30），今天实现一个 899 元的心愿。
     *
     * 这笔钱标记为「不计入日结余」：
     *   今日结余   = 30（今天自己的预算，一点没动）
     *   今日已花   = 0（心愿不占日预算）
     *   总存钱罐   = 1080 − 899 = 181（钱确实少了，但没把人打成负数）
     *
     * 以前它是一笔普通支出，今日结余会显示 −869，首页存钱罐 −749，
     * 用户明明买得起却看到一片红。
     */
    @Test
    fun `场景8 实现心愿不占日结余 只扣存钱罐`() {
        val rules = listOf(defaultRule(30, "2026-10-01"))
        val txs = listOf(tx("2026-11-05", 899, excluded = true))
        val today = LocalDate.parse("2026-11-05")

        val summary = BudgetCalculator.calculate(today, txs, rules)
        val piggy = PiggyBank.total(today, txs, rules, emptyList())

        assertEquals(3000L, summary.todayBudgetCents)
        assertEquals(0L, summary.todaySpentCents)
        assertEquals(3000L, summary.todayBalanceCents)
        assertEquals(89900L, summary.wishSpentCents)

        // 36 天 × 30 = 1080，减掉心愿 899 = 181
        assertEquals(108000L, piggy.budgetCents)
        assertEquals(0L, piggy.spentCents)
        assertEquals(89900L, piggy.wishSpentCents)
        assertEquals(18100L, piggy.totalCents)
        assertTrue(piggy.hasWish)
    }

    /** 心愿扣款不能进月视图的「已花」，否则那个月看起来像被买爆了 */
    @Test
    fun `场景8b 心愿不污染月视图已花`() {
        val rules = listOf(defaultRule(30, "2026-11-01"))
        val txs = listOf(
            tx("2026-11-02", 20),
            tx("2026-11-03", 899, excluded = true)
        )

        val stat = BudgetCalculator.monthStat(YearMonth.of(2026, 11), txs, rules)

        assertEquals(2000L, stat.spentCents)
        assertEquals(89900L, stat.wishSpentCents)
        // 分类占比里也不该出现「心愿」
        assertFalse(
            BudgetCalculator.monthCategoryTotals(YearMonth.of(2026, 11), txs)
                .any { it.first == "心愿" }
        )
    }

    // ============================================================
    // 场景 9：明细「累计攒了」和首页「额外攒的」是同一个数
    // ============================================================

    /**
     * 10 月攒 200、11 月攒 60。
     *
     * 明细页「攒钱」标签顶部：累计攒了 260（全时段）
     * 首页存钱罐那行：另有额外攒的 260（全时段）
     *
     * 以前首页只算本月，显示 60，两个地方对不上。
     */
    @Test
    fun `场景9 明细累计和首页额外攒的一致`() {
        val rules = listOf(defaultRule(30, "2026-10-01"))
        val savings = listOf(
            saving("2026-10-15", 200),
            saving("2026-11-02", 60, source = "兼职外快")
        )
        val today = LocalDate.parse("2026-11-05")

        val allTime = savings.sumOf { it.amountCents }
        assertEquals(26000L, allTime)

        val home = PiggyBank.total(today, emptyList(), rules, savings)
        assertEquals(26000L, home.savedCents)
    }
}
