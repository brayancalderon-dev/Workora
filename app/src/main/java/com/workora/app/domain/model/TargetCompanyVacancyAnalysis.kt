package com.workora.app.domain.model

data class TargetCompanyVacancyAnalysis(
    val vacancyId: String,
    val roleSummary: String,
    val requiredDegree: String = "No especificada",
    val responsibilities: List<String>,
    val requirements: List<String>,
    val technologies: List<String>,
    val matchesWithCv: List<String>,
    val pointsToStrengthen: List<String>,
    val matchScore: Int = 0,
    val recommendationText: String = "",
    val analyzedAtTimestamp: Long = System.currentTimeMillis()
)
