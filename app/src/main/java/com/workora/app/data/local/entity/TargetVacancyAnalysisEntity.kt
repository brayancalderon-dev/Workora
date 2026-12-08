package com.workora.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "target_vacancy_analysis")
data class TargetVacancyAnalysisEntity(
    @PrimaryKey val vacancyId: String,
    val roleSummary: String,
    val requiredDegree: String = "No especificada",
    val responsibilitiesJson: String,
    val requirementsJson: String,
    val technologiesJson: String,
    val matchesWithCvJson: String,
    val pointsToStrengthenJson: String,
    val matchScore: Int = 0,
    val recommendationText: String = "",
    val analyzedAtTimestamp: Long = System.currentTimeMillis()
)
