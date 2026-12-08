package com.workora.app.presentation.targetcompanies

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workora.app.data.local.dao.TargetVacancyAnalysisDao
import com.workora.app.data.local.entity.TargetVacancyAnalysisEntity
import com.workora.app.data.remote.targetcompanies.TargetCompanyVacancyFetcher
import com.workora.app.domain.model.TargetCompanyVacancy
import com.workora.app.domain.model.TargetCompanyVacancyAnalysis
import com.workora.app.domain.repository.ProfileRepository
import com.workora.app.domain.repository.TargetCompanyRepository
import com.workora.app.domain.usecase.AnalyzeTargetVacancyUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

sealed interface TargetCompanyVacanciesUiState {
    data class Loading(val companyName: String) : TargetCompanyVacanciesUiState
    data class Success(
        val result: TargetCompanyVacancyFetcher.FetchResult,
        val queriedTimestamp: String
    ) : TargetCompanyVacanciesUiState
    data class Error(val companyName: String, val message: String) : TargetCompanyVacanciesUiState
}

@HiltViewModel
class TargetCompanyVacanciesViewModel @Inject constructor(
    private val repository: TargetCompanyRepository,
    private val profileRepository: ProfileRepository,
    private val analyzeUseCase: AnalyzeTargetVacancyUseCase,
    private val analysisDao: TargetVacancyAnalysisDao
) : ViewModel() {

    private val _uiState = MutableStateFlow<TargetCompanyVacanciesUiState>(TargetCompanyVacanciesUiState.Loading("Cargando..."))
    val uiState: StateFlow<TargetCompanyVacanciesUiState> = _uiState.asStateFlow()

    private val _analysesMap = MutableStateFlow<Map<String, TargetCompanyVacancyAnalysis>>(emptyMap())
    val analysesMap: StateFlow<Map<String, TargetCompanyVacancyAnalysis>> = _analysesMap.asStateFlow()

    private val _analyzingVacancyIds = MutableStateFlow<Set<String>>(emptySet())
    val analyzingVacancyIds: StateFlow<Set<String>> = _analyzingVacancyIds.asStateFlow()

    private val _selectedAnalysisForModal = MutableStateFlow<Pair<TargetCompanyVacancy, TargetCompanyVacancyAnalysis>?>(null)
    val selectedAnalysisForModal: StateFlow<Pair<TargetCompanyVacancy, TargetCompanyVacancyAnalysis>?> = _selectedAnalysisForModal.asStateFlow()

    init {
        loadCachedAnalysesFromRoom()
    }

    private fun loadCachedAnalysesFromRoom() {
        viewModelScope.launch {
            try {
                val entities = withContext(Dispatchers.IO) { analysisDao.getAllAnalyses() }
                val map = entities.associate { entity ->
                    entity.vacancyId to TargetCompanyVacancyAnalysis(
                        vacancyId = entity.vacancyId,
                        roleSummary = entity.roleSummary,
                        requiredDegree = entity.requiredDegree,
                        responsibilities = parseJsonArray(entity.responsibilitiesJson),
                        requirements = parseJsonArray(entity.requirementsJson),
                        technologies = parseJsonArray(entity.technologiesJson),
                        matchesWithCv = parseJsonArray(entity.matchesWithCvJson),
                        pointsToStrengthen = parseJsonArray(entity.pointsToStrengthenJson),
                        matchScore = entity.matchScore,
                        recommendationText = entity.recommendationText,
                        analyzedAtTimestamp = entity.analyzedAtTimestamp
                    )
                }
                _analysesMap.value = map
            } catch (e: Exception) {
                Log.e("TargetVacanciesVM", "Error cargando análisis cacheados: ${e.message}")
            }
        }
    }

    fun loadVacanciesForCompany(companyId: String) {
        viewModelScope.launch {
            val companies = repository.getTargetCompanies().firstOrNull().orEmpty()
            val company = companies.firstOrNull { it.id == companyId }

            if (company == null) {
                _uiState.value = TargetCompanyVacanciesUiState.Error(
                    companyName = "Empresa",
                    message = "No se encontró la empresa seleccionada en tu registro."
                )
                return@launch
            }

            _uiState.value = TargetCompanyVacanciesUiState.Loading(company.name)

            val fetchResult = withContext(Dispatchers.IO) {
                TargetCompanyVacancyFetcher.fetchVacancies(company)
            }

            val timestampFormatter = SimpleDateFormat("dd/MM/yyyy - HH:mm", Locale.getDefault())
            val formattedTimestamp = timestampFormatter.format(Date())

            if (fetchResult.errorMessage != null && fetchResult.vacancies.isEmpty()) {
                _uiState.value = TargetCompanyVacanciesUiState.Error(
                    companyName = company.name,
                    message = fetchResult.errorMessage
                )
            } else {
                _uiState.value = TargetCompanyVacanciesUiState.Success(
                    result = fetchResult,
                    queriedTimestamp = formattedTimestamp
                )
                autoGenerateSummariesForVacancies(fetchResult.vacancies)
            }
        }
    }

    private fun autoGenerateSummariesForVacancies(vacancies: List<TargetCompanyVacancy>) {
        viewModelScope.launch {
            vacancies.take(10).forEach { vacancy ->
                if (!_analysesMap.value.containsKey(vacancy.id) && !_analyzingVacancyIds.value.contains(vacancy.id)) {
                    _analyzingVacancyIds.value = _analyzingVacancyIds.value + vacancy.id
                    try {
                        val summary = withContext(Dispatchers.IO) {
                            analyzeUseCase.executeSummary(vacancy)
                        }
                        _analysesMap.value = _analysesMap.value + (vacancy.id to summary)
                        withContext(Dispatchers.IO) {
                            analysisDao.insertAnalysis(
                                TargetVacancyAnalysisEntity(
                                    vacancyId = vacancy.id,
                                    roleSummary = summary.roleSummary,
                                    requiredDegree = summary.requiredDegree,
                                    responsibilitiesJson = JSONArray(summary.responsibilities).toString(),
                                    requirementsJson = JSONArray(summary.requirements).toString(),
                                    technologiesJson = JSONArray(summary.technologies).toString(),
                                    matchesWithCvJson = JSONArray(summary.matchesWithCv).toString(),
                                    pointsToStrengthenJson = JSONArray(summary.pointsToStrengthen).toString(),
                                    matchScore = summary.matchScore,
                                    recommendationText = summary.recommendationText,
                                    analyzedAtTimestamp = summary.analyzedAtTimestamp
                                )
                            )
                        }
                    } catch (e: Exception) {
                        Log.e("TargetVacanciesVM", "Error generando resumen automático para ${vacancy.title}: ${e.message}")
                    } finally {
                        _analyzingVacancyIds.value = _analyzingVacancyIds.value - vacancy.id
                    }
                }
            }
        }
    }

    fun analyzeVacancyCv(vacancy: TargetCompanyVacancy) {
        val vacancyId = vacancy.id
        if (_analyzingVacancyIds.value.contains(vacancyId)) return

        viewModelScope.launch {
            _analyzingVacancyIds.value = _analyzingVacancyIds.value + vacancyId
            try {
                val profile = profileRepository.getProfile().firstOrNull()
                val cvAnalysis = withContext(Dispatchers.IO) {
                    analyzeUseCase.executeFullCvAnalysis(vacancy, profile?.summary)
                }

                _analysesMap.value = _analysesMap.value + (vacancyId to cvAnalysis)
                _selectedAnalysisForModal.value = Pair(vacancy, cvAnalysis)

                withContext(Dispatchers.IO) {
                    analysisDao.insertAnalysis(
                        TargetVacancyAnalysisEntity(
                            vacancyId = vacancy.id,
                            roleSummary = cvAnalysis.roleSummary,
                            requiredDegree = cvAnalysis.requiredDegree,
                            responsibilitiesJson = JSONArray(cvAnalysis.responsibilities).toString(),
                            requirementsJson = JSONArray(cvAnalysis.requirements).toString(),
                            technologiesJson = JSONArray(cvAnalysis.technologies).toString(),
                            matchesWithCvJson = JSONArray(cvAnalysis.matchesWithCv).toString(),
                            pointsToStrengthenJson = JSONArray(cvAnalysis.pointsToStrengthen).toString(),
                            matchScore = cvAnalysis.matchScore,
                            recommendationText = cvAnalysis.recommendationText,
                            analyzedAtTimestamp = cvAnalysis.analyzedAtTimestamp
                        )
                    )
                }
            } catch (e: Exception) {
                Log.e("TargetVacanciesVM", "Error analizando compatibilidad CV para ${vacancy.title}: ${e.message}")
            } finally {
                _analyzingVacancyIds.value = _analyzingVacancyIds.value - vacancyId
            }
        }
    }

    fun openAnalysisModal(vacancy: TargetCompanyVacancy) {
        val existing = _analysesMap.value[vacancy.id]
        if (existing != null && existing.matchScore > 0) {
            _selectedAnalysisForModal.value = Pair(vacancy, existing)
        } else {
            analyzeVacancyCv(vacancy)
        }
    }

    fun closeAnalysisModal() {
        _selectedAnalysisForModal.value = null
    }

    private fun parseJsonArray(jsonStr: String): List<String> {
        return runCatching {
            val arr = JSONArray(jsonStr)
            val list = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                list.add(arr.getString(i))
            }
            list
        }.getOrDefault(emptyList())
    }
}
