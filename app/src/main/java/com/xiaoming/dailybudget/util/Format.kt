package com.xiaoming.dailybudget.util

import java.time.LocalDate
import java.util.Locale

/** 分 → "¥12.34" */
fun centsToYuanText(cents: Long): String =
    String.format(Locale.CHINA, "¥%.2f", cents / 100.0)

/** 分 → "12.34"（不带符号，用于输入框回填） */
fun centsToPlainYuan(cents: Long): String =
    String.format(Locale.CHINA, "%.2f", cents / 100.0)

/**
 * 分 → 日历格子里的紧凑写法。
 * 格子只有 40dp 宽，塞不下 "1234.00"：
 *   2000   → "20"     整元不显示小数
 *   2550   → "25.5"   有角无分时留一位
 *   2565   → "25.7"   四舍五入到角
 *   123400 → "1.2k"   超过千元换成 k，保住可读性
 */
fun centsToCompactYuan(cents: Long): String {
    val yuan = cents / 100.0
    return when {
        yuan >= 10_000 -> String.format(Locale.CHINA, "%.0fk", yuan / 1000)
        yuan >= 1_000 -> String.format(Locale.CHINA, "%.1fk", yuan / 1000)
        cents % 100 == 0L -> (cents / 100).toString()
        else -> String.format(Locale.CHINA, "%.1f", yuan)
    }
}

/** 输入框里的「元」文本 → 分；输错了返回 null */
fun yuanTextToCents(text: String): Long? {
    val value = text.trim().toDoubleOrNull() ?: return null
    if (value < 0) return null
    return Math.round(value * 100)
}

/**
 * 边输边整理金额文本：只留数字和一个小数点，小数最多两位。
 *
 * 以前可以直接敲出 "1.2.3"，按钮变灰也不说为什么，用户只会觉得 App 坏了。
 * 干脆不让这种字符进得来。
 */
fun sanitizeAmount(input: String): String {
    val cleaned = input.filter { it.isDigit() || it == '.' }
    val firstDot = cleaned.indexOf('.')
    if (firstDot < 0) return cleaned.take(9)

    val intPart = cleaned.substring(0, firstDot).take(9)
    val decimals = cleaned.substring(firstDot + 1).filter { it.isDigit() }.take(2)
    return if (intPart.isEmpty()) {
        "0.$decimals"
    } else {
        "$intPart.$decimals"
    }
}

/** 星期几的中文名，1=周一 ... 7=周日 */
fun weekdayText(weekday: Int): String = when (weekday) {
    1 -> "周一"
    2 -> "周二"
    3 -> "周三"
    4 -> "周四"
    5 -> "周五"
    6 -> "周六"
    else -> "周日"
}

/** "10月26日 周一" */
fun LocalDate.toChineseDate(): String =
    "${monthValue}月${dayOfMonth}日 ${weekdayText(dayOfWeek.value)}"

/** 是否今天 */
fun LocalDate.isToday(): Boolean = this == LocalDate.now()
