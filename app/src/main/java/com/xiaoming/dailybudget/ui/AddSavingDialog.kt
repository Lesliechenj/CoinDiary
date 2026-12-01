package com.xiaoming.dailybudget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoming.dailybudget.data.SavingEntity
import com.xiaoming.dailybudget.ui.theme.AppMono
import com.xiaoming.dailybudget.util.centsToPlainYuan
import com.xiaoming.dailybudget.util.sanitizeAmount
import com.xiaoming.dailybudget.util.toChineseDate
import com.xiaoming.dailybudget.util.yuanTextToCents
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * 常用来源，点一下直接填进输入框，不用每个字都打。
 *
 * 注意这里全是**预算之外**多出来的钱：卖掉不用的东西、兼职、红包、退款。
 * 「少喝奶茶」这种省钱不在这里 —— 那笔钱本来就没花，已经自动留在预算结余里了，
 * 再手动记一遍会让存钱罐凭空翻倍。
 */
private val SUGGESTIONS = listOf("卖掉闲置", "兼职外快", "收到红包", "退款回血")

/**
 * 记一笔额外收入：哪来的 + 多少钱 + 哪一天。
 *
 * @param initial 传了就是编辑已有记录，字段自动回填
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSavingDialog(
    initial: SavingEntity? = null,
    onDismiss: () -> Unit,
    onConfirm: (source: String, amountCents: Long, date: LocalDate) -> Unit
) {
    var source by remember { mutableStateOf(initial?.source ?: "") }
    var amountText by remember {
        mutableStateOf(initial?.let { centsToPlainYuan(it.amountCents) } ?: "")
    }
    var date by remember {
        mutableStateOf(
            initial?.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
        )
    }
    var showDatePicker by remember { mutableStateOf(false) }

    val amountCents = yuanTextToCents(amountText)
    val valid = source.isNotBlank() && amountCents != null && amountCents > 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(8.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                if (initial == null) "攒一笔" else "改一笔",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "预算之外多出来的钱，会直接进存钱罐",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = source,
                    onValueChange = { source = it.take(20) },
                    label = { Text("哪来的") },
                    placeholder = { Text("比如：卖掉闲置") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                // 两行四个预设，一个都点不动的时候还能自由输入
                SUGGESTIONS.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        row.forEach { text ->
                            Suggestion(label = text, onClick = { source = text })
                        }
                    }
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { input -> amountText = sanitizeAmount(input) },
                    label = { Text("金额（元）") },
                    placeholder = { Text("50") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = AppMono),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedCard(onClick = { showDatePicker = true }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.DateRange,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (date == LocalDate.now()) {
                                "今天 ${date.toChineseDate()}"
                            } else {
                                date.toChineseDate()
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { amountCents?.let { onConfirm(source, it, date) } },
                enabled = valid
            ) { Text(if (initial == null) "记下" else "保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    showDatePicker = false
                }) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("取消") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

/** 细描边的小方块，点一下把那句话填进输入框 */
@Composable
private fun Suggestion(label: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(scheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = scheme.onSurfaceVariant
        )
    }
}
