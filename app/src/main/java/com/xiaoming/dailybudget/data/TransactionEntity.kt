package com.xiaoming.dailybudget.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 一笔支出记录。
 *
 * 金额统一用「分」存（30.50 元 = 3050 分），
 * 因为小数用 Float/Double 存会有精度误差，算钱必须用整数。
 */
@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** 消费日期，格式 yyyy-MM-dd */
    val date: String,
    /** 金额（分） */
    val amountCents: Long,
    /** 分类：餐饮/交通/购物... */
    val category: String,
    /** 备注，可为空字符串 */
    val note: String,
    /** 创建时间戳，用于同一天内排序 */
    val createdAt: Long,
    /**
     * 这笔钱不从当天的日预算里扣。
     *
     * 目前只有「实现心愿」会用到：心愿是拿存钱罐里跨月攒下的钱买的，
     * 把它整笔压在今天，会让今日结余一下子变成 −899，用户明明买得起却看到一片红。
     * 所以这类支出单独记、单独从存钱罐里扣，不参与每日结余与「已花」的统计。
     *
     * 用 false 做默认值，老数据迁移过来一律是 false，行为不变。
     *
     * 这里必须显式写 defaultValue = "0"：迁移语句是
     * `ALTER TABLE ... ADD COLUMN ... NOT NULL DEFAULT 0`，
     * 而 Room 启动时会把这个默认值和实体声明逐字比对，对不上会直接抛异常。
     */
    @ColumnInfo(defaultValue = "0")
    val excludedFromDaily: Boolean = false
)
