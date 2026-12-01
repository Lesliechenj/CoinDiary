package com.xiaoming.dailybudget.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 本地数据库。数据文件存在手机内部存储，不上传任何服务器。
 *
 * 版本历史：
 * 1 → 支出记录 + 预算规则
 * 2 → 增加心愿单表（wish）
 * 3 → 增加攒钱表（saving）
 * 4 → 支出表增加 excludedFromDaily（心愿扣款不参与日结余）
 */
@Database(
    entities = [
        TransactionEntity::class,
        BudgetRuleEntity::class,
        WishEntity::class,
        SavingEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun transactionDao(): TransactionDao
    abstract fun budgetRuleDao(): BudgetRuleDao
    abstract fun wishDao(): WishDao
    abstract fun savingDao(): SavingDao

    companion object {
        /**
         * 1 → 2：只新增一张表，不动老数据。
         * 这里刻意写手写 SQL 而不是清库重建 —— 升级不能把已经记的账弄丢。
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `wish` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `priceCents` INTEGER NOT NULL,
                        `note` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `achievedAt` INTEGER,
                        `achievedFrom` TEXT,
                        `transactionId` INTEGER
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * 2 → 3：同样只新增一张表（攒钱记录），不动老数据。
         * 老用户升级后账本、预算、心愿全都在，攒钱从 0 开始。
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saving` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `source` TEXT NOT NULL,
                        `amountCents` INTEGER NOT NULL,
                        `date` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * 3 → 4：给支出表补一列，只加列不改数据。
         * 老记录一律补成 0（false），也就是「照常从当天预算里扣」，
         * 升级前后每一笔历史支出的算法结果完全一致。
         */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `transactions` ADD COLUMN `excludedFromDaily` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "daily_budget.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
