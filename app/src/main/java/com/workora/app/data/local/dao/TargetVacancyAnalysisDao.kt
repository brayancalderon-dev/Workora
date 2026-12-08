package com.workora.app.data.local.dao

import androidx.room.*
import com.workora.app.data.local.entity.TargetVacancyAnalysisEntity

@Dao
interface TargetVacancyAnalysisDao {
    @Query("SELECT * FROM target_vacancy_analysis WHERE vacancyId = :vacancyId")
    suspend fun getAnalysisForVacancy(vacancyId: String): TargetVacancyAnalysisEntity?

    @Query("SELECT * FROM target_vacancy_analysis")
    suspend fun getAllAnalyses(): List<TargetVacancyAnalysisEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAnalysis(analysis: TargetVacancyAnalysisEntity)

    @Query("DELETE FROM target_vacancy_analysis WHERE vacancyId = :vacancyId")
    suspend fun deleteAnalysis(vacancyId: String)
}
