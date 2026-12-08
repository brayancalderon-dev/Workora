package com.workora.app.data.local.dao

import androidx.room.*
import com.workora.app.data.local.entity.TargetCompanyEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TargetCompanyDao {
    @Query("SELECT * FROM target_companies ORDER BY createdAt DESC")
    fun getAllTargetCompanies(): Flow<List<TargetCompanyEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTargetCompany(company: TargetCompanyEntity)

    @Update
    suspend fun updateTargetCompany(company: TargetCompanyEntity)

    @Query("DELETE FROM target_companies WHERE id = :companyId")
    suspend fun deleteTargetCompany(companyId: String)
}
