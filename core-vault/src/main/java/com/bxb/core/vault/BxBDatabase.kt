package com.bxb.core.vault

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        VaultItemEntity::class,
        VaultItemSearchEntity::class,
        VaultItemFtsEntity::class,
        ItemTemplateEntity::class,
        ItemAttachmentEntity::class,
        BinOverrideEntity::class,
        IntruderEventEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class BxBDatabase : RoomDatabase() {
    abstract fun itemDao(): VaultItemDao
    abstract fun templateDao(): TemplateDao
    abstract fun attachmentDao(): AttachmentDao
    abstract fun binOverrideDao(): BinOverrideDao
    abstract fun intruderDao(): IntruderDao

    companion object {
        const val REAL_DB_NAME = "bxb_keep_real.db"
        const val GHOST_DB_NAME = "bxb_keep_ghost.db"

        /**
         * Lossless SQL migration from legacy v1 card-only table (vault_cards)
         * into Universal Item Engine tables + Tier-0 FTS4 shadow docs.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                createV2Tables(db)

                val hasLegacyCards = db.query(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name='vault_cards'"
                ).use { cursor -> cursor.moveToFirst() }

                if (hasLegacyCards) {
                    db.query("SELECT * FROM vault_cards").use { c ->
                        val colId = c.getColumnIndex("id")
                        val colCat = c.getColumnIndex("category")
                        val colBank = c.getColumnIndex("bankName")
                        val colNet = c.getColumnIndex("network")
                        val colNum = c.getColumnIndex("cardNumber")
                        val colHolder = c.getColumnIndex("holderName")
                        val colExp = c.getColumnIndex("expiryMmYy")
                        val colCvv = c.getColumnIndex("cvv")
                        val colSkin = c.getColumnIndex("skinTheme")
                        val colCycle = c.getColumnIndex("billingCycleDay")
                        val colNick = c.getColumnIndex("nickname")
                        val colCreated = c.getColumnIndex("createdAt")
                        val colUpdated = c.getColumnIndex("updatedAt")

                        while (c.moveToNext()) {
                            val id = c.getLong(colId)
                            val cat = c.getString(colCat) ?: "CREDIT"
                            val templateId = if (cat == "DEBIT") "debit_card" else "credit_card"
                            val bank = c.getString(colBank) ?: "Card"
                            val net = c.getString(colNet) ?: "UNKNOWN"
                            val num = c.getString(colNum) ?: ""
                            val holder = c.getString(colHolder) ?: ""
                            val exp = c.getString(colExp) ?: ""
                            val cvv = c.getString(colCvv) ?: ""
                            val skin = c.getString(colSkin) ?: "CARD_GRAPHITE"
                            val cycleDay = if (c.isNull(colCycle)) null else c.getInt(colCycle)
                            val nick = c.getString(colNick) ?: ""
                            val created = c.getLong(colCreated)
                            val updated = c.getLong(colUpdated)

                            val title = nick.ifBlank { bank }
                            val last4 = if (num.length >= 4) "•••• ${num.takeLast(4)}" else ""
                            val payloadJson = buildLegacyEnvelopeJson(net, num, holder, exp, cvv)

                            db.execSQL(
                                """
                                INSERT OR REPLACE INTO vault_items (
                                  id, templateId, templateVersion, category, title, issuer,
                                  maskedSubtitle, tagsJson, expiryMonthYear, billingCycleDay,
                                  helplineNumber, favorite, perItemBiometricRequired, colorToken,
                                  sortOrder, lastUsedAt, createdAt, updatedAt, payloadBlobJson
                                ) VALUES (?, ?, 1, 'CARDS', ?, ?, ?, '[]', ?, ?, '', 0, 0, ?, 0, 0, ?, ?, ?)
                                """.trimIndent(),
                                arrayOf<Any?>(id, templateId, title, bank, last4, exp, cycleDay, skin, created, updated, payloadJson)
                            )
                            db.execSQL(
                                """
                                INSERT OR REPLACE INTO tier0_search_docs (
                                  rowid, title, issuer, templateName, tagsText, expiryMonthYear
                                ) VALUES (?, ?, ?, ?, '', ?)
                                """.trimIndent(),
                                arrayOf<Any?>(id, title, bank, templateId, exp)
                            )
                        }
                    }
                    db.execSQL("INSERT INTO vault_items_fts(vault_items_fts) VALUES('rebuild')")
                    db.execSQL("DROP TABLE IF EXISTS vault_cards")
                }
            }
        }

        /**
         * v2 -> v3 migration adding Archival subsection tagging and local on-device scan OCR search index.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `vault_items` ADD COLUMN `subsection` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `vault_items` ADD COLUMN `ocrText` TEXT NOT NULL DEFAULT ''")
                db.execSQL("DROP TABLE IF EXISTS `vault_items_fts`")
                db.execSQL("ALTER TABLE `tier0_search_docs` ADD COLUMN `ocrText` TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE VIRTUAL TABLE IF NOT EXISTS `vault_items_fts` USING FTS4(
                        `title` TEXT NOT NULL,
                        `issuer` TEXT NOT NULL,
                        `templateName` TEXT NOT NULL,
                        `tagsText` TEXT NOT NULL,
                        `expiryMonthYear` TEXT NOT NULL,
                        `ocrText` TEXT NOT NULL,
                        content=`tier0_search_docs`
                    )
                    """.trimIndent()
                )
                db.execSQL("INSERT INTO `vault_items_fts`(`vault_items_fts`) VALUES('rebuild')")
            }
        }

        fun createV2Tables(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `vault_items` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `templateId` TEXT NOT NULL,
                    `templateVersion` INTEGER NOT NULL,
                    `category` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `issuer` TEXT NOT NULL,
                    `maskedSubtitle` TEXT NOT NULL,
                    `tagsJson` TEXT NOT NULL,
                    `expiryMonthYear` TEXT,
                    `billingCycleDay` INTEGER,
                    `helplineNumber` TEXT NOT NULL,
                    `favorite` INTEGER NOT NULL,
                    `perItemBiometricRequired` INTEGER NOT NULL,
                    `colorToken` TEXT NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `lastUsedAt` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    `payloadBlobJson` TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `tier0_search_docs` (
                    `rowid` INTEGER NOT NULL,
                    `title` TEXT NOT NULL,
                    `issuer` TEXT NOT NULL,
                    `templateName` TEXT NOT NULL,
                    `tagsText` TEXT NOT NULL,
                    `expiryMonthYear` TEXT NOT NULL,
                    PRIMARY KEY(`rowid`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS `vault_items_fts` USING FTS4(
                    `title` TEXT NOT NULL,
                    `issuer` TEXT NOT NULL,
                    `templateName` TEXT NOT NULL,
                    `tagsText` TEXT NOT NULL,
                    `expiryMonthYear` TEXT NOT NULL,
                    content=`tier0_search_docs`
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `item_templates` (
                    `id` TEXT NOT NULL,
                    `version` INTEGER NOT NULL,
                    `name` TEXT NOT NULL,
                    `category` TEXT NOT NULL,
                    `definitionJson` TEXT NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `item_attachments` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `itemId` INTEGER NOT NULL,
                    `uuid` TEXT NOT NULL,
                    `kind` TEXT NOT NULL,
                    `displayName` TEXT NOT NULL,
                    `mimeType` TEXT NOT NULL,
                    `byteSize` INTEGER NOT NULL,
                    `losslessPreserved` INTEGER NOT NULL,
                    `sha256Hex` TEXT NOT NULL,
                    `wrappedFileKeyIvB64` TEXT NOT NULL,
                    `wrappedFileKeyCipherB64` TEXT NOT NULL,
                    `createdAt` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `bin_overrides` (
                    `binPrefix` TEXT NOT NULL,
                    `bankName` TEXT NOT NULL,
                    `cardCategory` TEXT,
                    `updatedAt` INTEGER NOT NULL,
                    PRIMARY KEY(`binPrefix`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `intruder_events` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `timestampEpochMs` INTEGER NOT NULL,
                    `gateStage` TEXT NOT NULL,
                    `detail` TEXT NOT NULL,
                    `photoAttachmentUuid` TEXT
                )
                """.trimIndent()
            )
        }

        private fun buildLegacyEnvelopeJson(
            network: String,
            num: String,
            holder: String,
            exp: String,
            cvv: String
        ): String {
            fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
            return """{"tier0And1":{"network":"${esc(network)}","number":"${esc(num)}","holder":"${esc(holder)}","expiry":"${esc(exp)}"},"sealedTier2":{},"legacyPlainCvv":"${esc(cvv)}"}"""
        }

        fun openEncrypted(context: Context, dbName: String, passphraseKey: ByteArray): BxBDatabase {
            val hexKey = passphraseKey.joinToString("") { "%02x".format(it) }.toByteArray(Charsets.UTF_8)
            val factory = SupportOpenHelperFactory(hexKey)
            return Room.databaseBuilder(
                context.applicationContext,
                BxBDatabase::class.java,
                dbName
            )
                .openHelperFactory(factory)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
        }
    }
}
