package com.workora.app.data.repository

import com.workora.app.data.local.dao.TargetCompanyDao
import com.workora.app.data.local.entity.TargetCompanyEntity
import com.workora.app.domain.model.TargetCompany
import com.workora.app.domain.repository.TargetCompanyRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class TargetCompanyRepositoryImpl @Inject constructor(
    private val dao: TargetCompanyDao
) : TargetCompanyRepository {

    override fun getTargetCompanies(): Flow<List<TargetCompany>> {
        return dao.getAllTargetCompanies().map { entities ->
            entities.map { TargetCompany(it.id, it.name, it.jobPortalUrl, it.createdAt) }
        }
    }

    override suspend fun saveTargetCompany(company: TargetCompany) {
        dao.insertTargetCompany(TargetCompanyEntity(company.id, company.name, company.jobPortalUrl, company.createdAt))
    }

    override suspend fun updateTargetCompany(company: TargetCompany) {
        dao.updateTargetCompany(TargetCompanyEntity(company.id, company.name, company.jobPortalUrl, company.createdAt))
    }

    override suspend fun deleteTargetCompany(companyId: String) {
        dao.deleteTargetCompany(companyId)
    }
}
