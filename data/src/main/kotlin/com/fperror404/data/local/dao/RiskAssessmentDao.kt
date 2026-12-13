package com.fperror404.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.fperror404.data.local.entity.ExcludedFindingEntity
import com.fperror404.data.local.entity.RiskAssessmentEntity
import com.fperror404.data.local.entity.RiskContributionEntity

@Dao
interface RiskAssessmentDao {
    @Query("SELECT * FROM risk_assessments WHERE scanRunId = :scanRunId LIMIT 1")
    suspend fun getForScan(scanRunId: String): RiskAssessmentEntity?

    @Query("SELECT * FROM risk_contributions WHERE assessmentId = :assessmentId ORDER BY findingId ASC")
    suspend fun getContributions(assessmentId: String): List<RiskContributionEntity>

    @Query("SELECT * FROM excluded_findings WHERE assessmentId = :assessmentId ORDER BY findingId ASC")
    suspend fun getExclusions(assessmentId: String): List<ExcludedFindingEntity>

    @Insert
    suspend fun insertAssessment(entity: RiskAssessmentEntity)

    @Insert
    suspend fun insertContributions(entities: List<RiskContributionEntity>)

    @Insert
    suspend fun insertExclusions(entities: List<ExcludedFindingEntity>)
}
