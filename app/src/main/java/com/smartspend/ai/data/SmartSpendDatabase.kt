package com.smartspend.ai.data

import android.content.Context
import androidx.room.Database
import androidx.room.migration.Migration
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Transaction::class, Budget::class, Goal::class, MerchantRule::class, CardBill::class,
        ScheduledTxn::class, Iou::class, Loan::class, Asset::class, QuickTemplate::class, DeletedTransaction::class],
    version = 13,
    exportSchema = true
)
abstract class SmartSpendDatabase : RoomDatabase() {
    abstract fun transactions(): TransactionDao
    abstract fun planning(): PlanningDao
    abstract fun money(): MoneyDao
    abstract fun deleted(): DeletedTransactionDao
    companion object {
        @Volatile private var instance: SmartSpendDatabase? = null
        fun get(context: Context): SmartSpendDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, SmartSpendDatabase::class.java, "smartspend.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13)
                .build().also { instance = it }
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) { db.execSQL("ALTER TABLE transactions ADD COLUMN rawBody TEXT") }
        }
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE transactions_new (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, amountPaise INTEGER NOT NULL, type TEXT NOT NULL, category TEXT NOT NULL, merchant TEXT, occurredAt INTEGER NOT NULL, source TEXT NOT NULL, sender TEXT, fingerprint TEXT NOT NULL)")
                db.execSQL("INSERT INTO transactions_new (id, amountPaise, type, category, merchant, occurredAt, source, sender, fingerprint) SELECT id, amountPaise, type, category, merchant, occurredAt, source, sender, fingerprint FROM transactions")
                db.execSQL("DROP TABLE transactions")
                db.execSQL("ALTER TABLE transactions_new RENAME TO transactions")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_transactions_fingerprint ON transactions (fingerprint)")
            }
        }
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN isCreditCard INTEGER NOT NULL DEFAULT 0")
            }
        }
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN refId TEXT")
                db.execSQL("ALTER TABLE transactions ADD COLUMN rawBody TEXT")
                db.execSQL("ALTER TABLE transactions ADD COLUMN notes TEXT")
            }
        }
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN tags TEXT")
            }
        }
private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN customCategory TEXT DEFAULT NULL")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN isTransfer INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE transactions ADD COLUMN transferManual INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE transactions ADD COLUMN paymentMode TEXT")
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS deleted_transactions (fingerprint TEXT NOT NULL, refId TEXT, amountPaise INTEGER NOT NULL, type TEXT NOT NULL, occurredAt INTEGER NOT NULL, deletedAt INTEGER NOT NULL, PRIMARY KEY(fingerprint))")
            }
        }
        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN accountSuffix TEXT")
                db.execSQL("ALTER TABLE merchant_rules ADD COLUMN type TEXT")
            }
        }
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS scheduled_txns (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, label TEXT NOT NULL, amountPaise INTEGER NOT NULL, type TEXT NOT NULL, category TEXT NOT NULL, customCategory TEXT, paymentMode TEXT NOT NULL, dayOfMonth INTEGER NOT NULL, intervalMonths INTEGER NOT NULL, nextDate INTEGER NOT NULL, active INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS ious (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, person TEXT NOT NULL, direction TEXT NOT NULL, amountPaise INTEGER NOT NULL, repaidPaise INTEGER NOT NULL, note TEXT, createdAt INTEGER NOT NULL, dueDate INTEGER)")
                db.execSQL("CREATE TABLE IF NOT EXISTS loans (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, principalPaise INTEGER NOT NULL, annualRateBps INTEGER NOT NULL, tenureMonths INTEGER NOT NULL, firstEmiDate INTEGER NOT NULL, emiPaise INTEGER NOT NULL, prepaidPaise INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS assets (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, kind TEXT NOT NULL, valuePaise INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS quick_templates (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, label TEXT NOT NULL, amountPaise INTEGER NOT NULL, type TEXT NOT NULL, category TEXT NOT NULL, customCategory TEXT, paymentMode TEXT NOT NULL, useCount INTEGER NOT NULL)")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN receiptPath TEXT")
                db.execSQL("ALTER TABLE transactions ADD COLUMN originalCurrency TEXT")
                db.execSQL("ALTER TABLE transactions ADD COLUMN originalAmountMinor INTEGER")
                db.execSQL("CREATE TABLE IF NOT EXISTS budgets (category TEXT NOT NULL, limitPaise INTEGER NOT NULL, PRIMARY KEY(category))")
                db.execSQL("CREATE TABLE IF NOT EXISTS goals (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, targetPaise INTEGER NOT NULL, savedPaise INTEGER NOT NULL, deadline INTEGER, createdAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS merchant_rules (merchantKey TEXT NOT NULL, category TEXT NOT NULL, customCategory TEXT, PRIMARY KEY(merchantKey))")
                db.execSQL("CREATE TABLE IF NOT EXISTS card_bills (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, cardLabel TEXT NOT NULL, amountDuePaise INTEGER NOT NULL, minDuePaise INTEGER, dueDate INTEGER NOT NULL, receivedAt INTEGER NOT NULL, fingerprint TEXT NOT NULL, isPaid INTEGER NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_card_bills_fingerprint ON card_bills (fingerprint)")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN splitInfo TEXT")
            }
        }
    }
}
