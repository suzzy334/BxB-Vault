package com.bxb.core.vault

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultItemDao {
    @Query("SELECT * FROM vault_items ORDER BY sortOrder ASC, updatedAt DESC")
    fun observeAllItems(): Flow<List<VaultItemEntity>>

    @Query("SELECT * FROM vault_items ORDER BY sortOrder ASC, updatedAt DESC")
    suspend fun getAllItemsOnce(): List<VaultItemEntity>

    @Query("SELECT * FROM vault_items WHERE id = :id LIMIT 1")
    suspend fun getItemById(id: Long): VaultItemEntity?

    @Query(
        "SELECT tier0_search_docs.rowid FROM tier0_search_docs " +
            "JOIN vault_items_fts ON tier0_search_docs.rowid = vault_items_fts.rowid " +
            "WHERE vault_items_fts MATCH :ftsQuery"
    )
    suspend fun searchTier0ItemIds(ftsQuery: String): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItem(item: VaultItemEntity): Long

    @Update
    suspend fun updateItem(item: VaultItemEntity)

    @Query("DELETE FROM vault_items WHERE id = :id")
    suspend fun deleteItemById(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchDoc(doc: VaultItemSearchEntity)

    @Query("DELETE FROM tier0_search_docs WHERE rowid = :itemId")
    suspend fun deleteSearchDocById(itemId: Long)

    @Query("UPDATE vault_items SET lastUsedAt = :ts WHERE id = :id")
    suspend fun touchLastUsed(id: Long, ts: Long)

    @Query("UPDATE vault_items SET sortOrder = :order WHERE id = :id")
    suspend fun updateSortOrder(id: Long, order: Int)
}

@Dao
interface TemplateDao {
    @Query("SELECT * FROM item_templates ORDER BY name ASC")
    fun observeCustomTemplates(): Flow<List<ItemTemplateEntity>>

    @Query("SELECT * FROM item_templates ORDER BY name ASC")
    suspend fun getCustomTemplatesOnce(): List<ItemTemplateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTemplate(template: ItemTemplateEntity)

    @Query("DELETE FROM item_templates WHERE id = :id")
    suspend fun deleteTemplate(id: String)
}

@Dao
interface AttachmentDao {
    @Query("SELECT * FROM item_attachments WHERE itemId = :itemId ORDER BY createdAt ASC")
    fun observeForItem(itemId: Long): Flow<List<ItemAttachmentEntity>>

    @Query("SELECT * FROM item_attachments WHERE itemId = :itemId ORDER BY createdAt ASC")
    suspend fun getForItemOnce(itemId: Long): List<ItemAttachmentEntity>

    @Query("SELECT * FROM item_attachments")
    suspend fun getAllOnce(): List<ItemAttachmentEntity>

    @Query("SELECT * FROM item_attachments WHERE uuid = :uuid LIMIT 1")
    suspend fun getByUuid(uuid: String): ItemAttachmentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAttachment(entity: ItemAttachmentEntity): Long

    @Query("DELETE FROM item_attachments WHERE uuid = :uuid")
    suspend fun deleteByUuid(uuid: String)

    @Query("DELETE FROM item_attachments WHERE itemId = :itemId")
    suspend fun deleteByItemId(itemId: Long)
}

@Dao
interface BinOverrideDao {
    @Query("SELECT * FROM bin_overrides")
    fun observeOverrides(): Flow<List<BinOverrideEntity>>

    @Query("SELECT * FROM bin_overrides")
    suspend fun getOverridesOnce(): List<BinOverrideEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOverride(entity: BinOverrideEntity)
}

@Dao
interface IntruderDao {
    @Query("SELECT * FROM intruder_events ORDER BY timestampEpochMs DESC LIMIT 100")
    fun observeEvents(): Flow<List<IntruderEventEntity>>

    @Insert
    suspend fun insertEvent(entity: IntruderEventEntity): Long

    @Query("DELETE FROM intruder_events")
    suspend fun clearEvents()
}
