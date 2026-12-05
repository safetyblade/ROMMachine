package com.swordfish.lemuroid.lib.library.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import com.swordfish.lemuroid.lib.library.db.entity.RetiredCartridge

/** Internal recovery records. Destructive removal is reserved for an explicit permanent delete. */
@Dao
interface RetiredCartridgeDao {
    @Query("SELECT * FROM retired_cartridges ORDER BY retiredAt, cartridgeId")
    fun selectAll(): List<RetiredCartridge>

    @Insert
    fun insert(records: List<RetiredCartridge>)

    @Delete
    fun delete(records: List<RetiredCartridge>)

    /**
     * Permanent-delete support: once the owner deletes a cartridge for good,
     * its retired identity must go too, or a later scan of the same source
     * would resurrect the identity the owner explicitly destroyed.
     */
    @Query("DELETE FROM retired_cartridges WHERE cartridgeId = :cartridgeId")
    fun deleteByCartridgeId(cartridgeId: String)
}
