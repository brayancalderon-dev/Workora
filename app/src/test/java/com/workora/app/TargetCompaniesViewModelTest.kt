package com.workora.app

import com.workora.app.domain.model.TargetCompany
import com.workora.app.domain.repository.TargetCompanyRepository
import com.workora.app.presentation.targetcompanies.TargetCompaniesViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TargetCompaniesViewModelTest {

    private class FakeTargetCompanyRepository : TargetCompanyRepository {
        private val flow = MutableStateFlow<List<TargetCompany>>(emptyList())

        override fun getTargetCompanies(): Flow<List<TargetCompany>> = flow

        override suspend fun saveTargetCompany(company: TargetCompany) {
            flow.value = flow.value.filterNot { it.id == company.id } + company
        }

        override suspend fun updateTargetCompany(company: TargetCompany) {
            flow.value = flow.value.filterNot { it.id == company.id } + company
        }

        override suspend fun deleteTargetCompany(companyId: String) {
            flow.value = flow.value.filterNot { it.id == companyId }
        }
    }

    private lateinit var repository: FakeTargetCompanyRepository
    private lateinit var viewModel: TargetCompaniesViewModel

    @Before
    fun setUp() {
        repository = FakeTargetCompanyRepository()
        viewModel = TargetCompaniesViewModel(repository)
    }

    @Test
    fun normalizeUrl_prependsHttpsWhenMissing() {
        val normalized = viewModel.normalizeUrl("empresa.com/careers")
        assertEquals("https://empresa.com/careers", normalized)
    }

    @Test
    fun normalizeUrl_preservesExistingHttpAndHttps() {
        assertEquals("http://jobs.empresa.com", viewModel.normalizeUrl("http://jobs.empresa.com"))
        assertEquals("https://empresa.com/jobs", viewModel.normalizeUrl("https://empresa.com/jobs"))
    }

    @Test
    fun isValidUrl_validatesDomainFormats() {
        assertTrue(viewModel.isValidUrl("https://empresa.com/careers"))
        assertTrue(viewModel.isValidUrl("empresa.com/jobs"))
        assertTrue(viewModel.isValidUrl("https://careers.empresa.org"))
        assertFalse(viewModel.isValidUrl("empresa_invalid_no_domain"))
    }

    @Test
    fun addCompany_failsOnEmptyFields() {
        val resultBlankName = viewModel.addCompany("", "https://empresa.com/jobs")
        assertFalse(resultBlankName)

        val resultBlankUrl = viewModel.addCompany("Empresa Test", "")
        assertFalse(resultBlankUrl)
    }
}
