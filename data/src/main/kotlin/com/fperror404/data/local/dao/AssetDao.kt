package com.fperror404.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.fperror404.data.local.entity.AssetEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AssetDao {
    @Query("SELECT * FROM assets WHERE id = :assetId LIMIT 1")
    suspend fun getById(assetId: String): AssetEntity?

    @Query("SELECT * FROM assets WHERE type = :type AND normalizedValue = :normalizedValue LIMIT 1")
    suspend fun findByTypeAndNormalizedValue(type: String, normalizedValue: String): AssetEntity?

    @Query("SELECT * FROM assets ORDER BY updatedAtEpochMillis DESC, id ASC")
    fun observeAll(): Flow<List<AssetEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: AssetEntity): Long

    @Update
    suspend fun update(entity: AssetEntity)

    @Query(
        """UPDATE assets SET
            geoCountry = :country,
            geoCity = :city,
            geoIsp = :isp,
            geoTimezone = :timezone,
            ipLookupStatus = :lookupStatus,
            ipLookupAtEpochMillis = :checkedAtEpochMillis,
            updatedAtEpochMillis = :checkedAtEpochMillis
        WHERE id = :assetId AND type = 'IP_ADDRESS'""",
    )
    suspend fun updateIpGeolocation(
        assetId: String,
        country: String?,
        city: String?,
        isp: String?,
        timezone: String?,
        lookupStatus: String,
        checkedAtEpochMillis: Long,
    ): Int

    @Query("DELETE FROM assets WHERE id = :assetId")
    suspend fun deleteById(assetId: String): Int
}
