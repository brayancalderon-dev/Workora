package com.workora.app.domain.repository

import com.workora.app.domain.model.TargetCompany
import kotlinx.coroutines.flow.Flow

interface TargetCompanyRepository {
    fun getTargetCompanies(): Flow<List<TargetCompany>>
    suspend fun saveTargetCompany(company: TargetCompany)
    suspend fun updateTargetCompany(company: TargetCompany)
    suspend fun deleteTargetCompany(companyId: String)
}
