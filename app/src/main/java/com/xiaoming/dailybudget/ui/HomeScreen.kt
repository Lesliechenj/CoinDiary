package com.xiaoming.dailybudget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoming.dailybudget.data.BudgetRuleEntity
import com.xiaoming.dailybudget.data.BudgetRuleEntity.Companion.TYPE_DATE
import com.xiaoming.dailybudget.data.BudgetRuleEntity.Companion.TYPE_WEEKDAY
import com.xiaoming.dailybudget.data.TransactionEntity
import com.xiaoming.dailybudget.logic.BudgetCalculator
import com.xiaoming.dailybudget.logic.PiggyBank
import com.xiaoming.dailybudget.util.centsToPlainYuan
import com.xiaoming.dailybudget.util.toChineseDate
import com.xiaoming.dailybudget.util.weekdayText
import java.time.LocalDate
import kotlin.math.abs

/**
 * 首页。整个页面只回答一个问题：今天还能花多少。
 * 所以最大的字只留给那个数字，其余信息按票据分栏排在下面。
 *
 * @param piggyTotal 从记账第一天到今天的存钱罐（预算结余 + 额外攒的 − 心愿花掉的）。
 *                   用总口径而不是本月 —— 攒钱是跨月的事，钱不该在月初消失。
 * @param onAddSaving 点「攒一笔」时通知外面打开弹窗
 * @param onOpenBudget 还没设预算时，点「去设置」跳到预算页
 */
@Composable
fun HomeScreen(
    summary: BudgetCalculator.Summary,
    piggyTotal: PiggyBank.Stat,
    rules: List<BudgetRuleEntity>,
    todayTransactions: List<TransactionEntity>,
    onDelete: (TransactionEntity) -> Unit,
    onEdit: (TransactionEntity) -> Unit,
    onAddSaving: () -> Unit,
    onOpenBudget: () -> Unit,
    modifier: Modifier = Modifier
) {
    val today = LocalDate.now()
    val todayKey = today.toString()
    // 大字只看今天这一天：今日预算 − 今日已花。跨天的累计放在下面的存钱罐里。
    val remaining = summary.todayBalanceCents
    val overspent = remaining < 0L
    val accent = if (overspent) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    // 没设预算时不能画成「全满」—— 那看起来像已经超支了
    val noBudget = summary.todayBudgetCents <= 0L
    val ratio = if (noBudget) {
        0f
    } else {
        (summary.todaySpentCents.toFloat() / summary.todayBudgetCents).coerceIn(0f, 1f)
    }

    // 今日预算从哪条规则来的
    val sourceText = when {
        rules.any { it.type == TYPE_DATE && it.specificDate == todayKey } -> "今天单独设了预算"
        rules.any {
            it.type == TYPE_WEEKDAY && it.weekday == today.dayOfWeek.value && it.effectiveDate <= todayKey
        } -> "按${weekdayText(today.dayOfWeek.value)}的预算"
        else -> "按默认日预算"
    }

    var pendingDelete by remember { mutableStateOf<TransactionEntity?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ---------- 今日票据 ----------
        item {
            TicketCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel(if (overspent) "今日超支" else "今日结余")
                    Spacer(Modifier.weight(1f))
                    if (overspent) {
                        StampChip("超支 " + centsToPlainYuan(-remaining))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "¥",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        color = accent,
                        modifier = Modifier.padding(bottom = 7.dp, end = 5.dp)
                    )
                    MoneyText(
                        text = centsToPlainYuan(remaining),
                        fontSize = 42.sp,
                        color = accent
                    )
                }
                Spacer(Modifier.height(4.dp))
                if (noBudget) {
                    // 第一次用 App 的人，这里必须给一条明确的下一步
                    Text(
                        text = "还没设置日预算",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onOpenBudget,
                        shape = RoundedCornerShape(4.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("去设置每天能花多少", fontSize = 13.sp)
                    }
                } else {
                    Text(
                        text = sourceText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    DashedDivider()
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth()) {
                        MiniStat(
                            label = "今日预算",
                            value = centsToPlainYuan(summary.todayBudgetCents),
                            modifier = Modifier.weight(1f)
                        )
                        MiniStat(
                            label = "今日已花",
                            value = centsToPlainYuan(summary.todaySpentCents),
                            modifier = Modifier.weight(1f)
                        )
                        MiniStat(
                            label = "之前结余",
                            value = centsToPlainYuan(summary.carriedInCents),
                            modifier = Modifier.weight(1f),
                            valueColor = if (summary.carriedInCents < 0L) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.secondary
                            }
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    TicksBar(
                        ratio = ratio,
                        active = if (ratio >= 1f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // ---------- 存钱罐（总口径） ----------
        item {
            TicketCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("存钱罐")
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "自 ${summary.startDate.toChineseDate()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(8.dp))
                MoneyText(
                    text = centsToPlainYuan(piggyTotal.totalCents),
                    fontSize = 28.sp,
                    color = if (piggyTotal.totalCents < 0L) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.secondary
                    }
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "预算 ${centsToPlainYuan(piggyTotal.budgetCents)}" +
                                " − 已花 ${centsToPlainYuan(piggyTotal.spentCents)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (piggyTotal.hasSaving) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "另有额外攒的 ${centsToPlainYuan(piggyTotal.savedCents)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        if (piggyTotal.hasWish) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "已实现心愿花掉 ${centsToPlainYuan(piggyTotal.wishSpentCents)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    SavingButton(onClick = onAddSaving)
                }
                Spacer(Modifier.height(14.dp))
                DashedDivider()
                Spacer(Modifier.height(14.dp))
                WeekBars(summary.days)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("近 7 天结余")
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = if (piggyTotal.totalCents < 0L) "超支" else "有结余",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (piggyTotal.totalCents < 0L) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.secondary
                        }
                    )
                }
            }
        }

        // ---------- 今日花费 ----------
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "今日花费",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.weight(1f))
                SectionLabel("共 ${todayTransactions.size} 笔")
            }
        }

        if (todayTransactions.isEmpty()) {
            item { EmptyHint("今天还没记账，点右下角「记一笔」") }
        } else {
            items(todayTransactions, key = { it.id }) { item ->
                TransactionRow(
                    item = item,
                    onDelete = { pendingDelete = item },
                    onClick = { onEdit(item) }
                )
            }
        }
    }

    pendingDelete?.let { item ->
        DeleteConfirmDialog(
            message = "删除「${item.category} ${centsToPlainYuan(item.amountCents)} 元」这笔记录？",
            onDismiss = { pendingDelete = null },
            onConfirm = {
                onDelete(item)
                pendingDelete = null
            }
        )
    }
}

/** 存钱罐卡里的小按钮：细描边、无填充，跟票据的分栏线一个语气 */
@Composable
private fun SavingButton(onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .padding(start = 8.dp)
            .clip(RoundedCornerShape(4.dp))
            .border(1.dp, scheme.outlineVariant, RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = "＋ 攒一笔",
            fontSize = 12.sp,
            color = scheme.onSurface
        )
    }
}

/**
 * 印章样式的小标签，轻微倾斜，像盖在票据上的章。
 * 只有超支时才出现，全 App 就这一处用红色。
 */
@Composable
private fun StampChip(text: String, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.error
    Box(
        modifier = modifier
            .rotate(-4f)
            .border(1.5.dp, color, RoundedCornerShape(2.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
            color = color
        )
    }
}

/**
 * 刻度尺式进度：24 段小刻度，每 4 段一根高的，
 * 比一条平滑进度条更像仪表，扫一眼就知道花了多少。
 */
@Composable
private fun TicksBar(ratio: Float, active: Color) {
    val inactive = MaterialTheme.colorScheme.surfaceVariant
    val filled = (ratio * 24f).toInt().coerceIn(0, 24)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(14.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        repeat(24) { index ->
            val major = index % 4 == 0
            Box(
                Modifier
                    .weight(1f)
                    .height(if (major) 14.dp else 9.dp)
                    .background(
                        color = if (index < filled) active else inactive,
                        shape = RoundedCornerShape(1.dp)
                    )
            )
        }
    }
}

/** 近 7 天柱状图：正数向上用苔绿，超支用印章红，一眼看出滚存走势 */
@Composable
private fun WeekBars(days: List<BudgetCalculator.DayStat>) {
    val last7 = days.take(7).reversed()
    if (last7.isEmpty()) return

    val maxAbs = last7.maxOf { abs(it.balanceCents) }.coerceAtLeast(1L)
    val positive = MaterialTheme.colorScheme.secondary
    val negative = MaterialTheme.colorScheme.error

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        last7.forEach { day ->
            val fraction = (abs(day.balanceCents).toFloat() / maxAbs).coerceIn(0.06f, 1f)
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height((40f * fraction).dp)
                        .background(
                            color = if (day.balanceCents < 0L) negative else positive,
                            shape = RoundedCornerShape(1.dp)
                        )
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    text = weekdayText(day.date.dayOfWeek.value).takeLast(1),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
