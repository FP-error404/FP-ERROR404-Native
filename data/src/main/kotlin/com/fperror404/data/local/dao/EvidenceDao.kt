package com.fperror404.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.fperror404.data.local.entity.EvidenceEntity

@Dao
interface EvidenceDao {
    @Query("SELECT * FROM evidence WHERE findingId IN (:findingIds) ORDER BY observedAtEpochSecond ASC, observedAtNano ASC, id ASC")
    suspend fun getForFindings(findingIds: List<String>): List<EvidenceEntity>

    @Insert
    suspend fun insertAll(entities: List<EvidenceEntity>)

    @Insert
    suspend fun insert(entity: EvidenceEntity)
}
