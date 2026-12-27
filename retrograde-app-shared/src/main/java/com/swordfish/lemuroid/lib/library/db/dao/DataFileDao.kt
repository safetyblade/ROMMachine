package com.swordfish.lemuroid.lib.library.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import com.swordfish.lemuroid.lib.library.db.entity.DataFile

@Dao
interface DataFileDao {
    @Query("SELECT * FROM datafiles")
    fun selectAll(): List<DataFile>

    @Query("SELECT * FROM datafiles where gameId = :gameId")
    fun selectDataFilesForGame(gameId: Int): List<DataFile>

    @Query("SELECT EXISTS(SELECT 1 FROM datafiles WHERE fileUri = :fileUri AND gameId != :gameId)")
    fun isSharedSource(
        fileUri: String,
        gameId: Int,
    ): Boolean

    @Query("SELECT * FROM datafiles WHERE lastIndexedAt < :lastIndexedAt")
    fun selectByLastIndexedAtLessThan(lastIndexedAt: Long): List<DataFile>

    // Member fragments distinguish library rows, never ownership of the containing file.
    @Query(
        "SELECT EXISTS(SELECT 1 FROM games WHERE id != :gameId " +
            "AND substr(fileUri,1,instr(fileUri || '#','#')-1) = :source " +
            "UNION ALL SELECT 1 FROM datafiles WHERE gameId != :gameId " +
            "AND substr(fileUri,1,instr(fileUri || '#','#')-1) = :source)",
    )
    fun anotherOwner(
        source: String,
        gameId: Int,
    ): Boolean

    @Insert
    fun insert(dataFile: DataFile)

    @Insert
    fun insert(dataFiles: List<DataFile>)

    @Query("UPDATE datafiles SET gameId = :oldGameId WHERE gameId = :newGameId")
    fun transferToExistingGame(
        newGameId: Int,
        oldGameId: Int,
    )

    @Delete
    fun delete(dataFiles: List<DataFile>)
}
