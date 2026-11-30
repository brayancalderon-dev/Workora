package com.workora.app.domain.usecase

import com.workora.app.data.local.entity.HiringRoomJobEntity
import com.workora.app.data.remote.hiringroom.RawHiringRoomJob
import com.workora.app.domain.usecase.hiringroom.CountryEligibility
import com.workora.app.domain.usecase.hiringroom.GeoVacancyInput
import com.workora.app.domain.usecase.hiringroom.GeographicClassification
import com.workora.app.domain.usecase.hiringroom.HiringRoomGeoClassifier
import com.workora.app.domain.usecase.hiringroom.NormalizedWorkMode
import javax.inject.Inject
import javax.inject.Singleton

/** Conservative local, evidence-based comparison with Geographic Classification integration. */
@Singleton
class AnalyzeJobCompatibilityUseCase @Inject constructor() {
    private val geoClassifier = HiringRoomGeoClassifier()

    fun execute(
        rawJob: RawHiringRoomJob,
        userCvSummary: String? = null,
        userCountry: String = "Ecuador"
    ): HiringRoomJobEntity {
        val cv = normalize(userCvSummary.orEmpty())
        val title = normalize(rawJob.title)
        val functions = normalize(rawJob.description)
        val requirements = normalize(rawJob.requirements)
        val jobEvidence = meaningfulTokens("$title $functions $requirements")
        val cvEvidence = meaningfulTokens(cv)

        // Run Geographic Classifier M3.4.2
        val geoInput = GeoVacancyInput(
            userCountry = userCountry,
            vacancyTitle = rawJob.title,
            locationText = rawJob.location,
            workModeText = rawJob.workMode,
            description = "${rawJob.description} ${rawJob.requirements}",
            companyName = rawJob.companyName
        )
        var geoResult = geoClassifier.classify(geoInput)

        // Context Inference: If location is unknown/indeterminate, check if company belongs to user's selected country
        if (geoResult.classification == GeographicClassification.INDETERMINADO && userCountry.equals("Ecuador", ignoreCase = true)) {
            val companyLower = rawJob.companyName.lowercase()
            val isEcuadorCompany = listOf("bolivariano", "produbanco", "farmaenlace", "favorita", "multicines", "la fabril", "deati", "pichincha", "uqai")
                .any { companyLower.contains(it) }
            if (isEcuadorCompany) {
                geoResult = geoResult.copy(
                    detectedCountry = "Ecuador",
                    classification = GeographicClassification.NACIONAL,
                    eligibility = CountryEligibility.COMPATIBLE,
                    confidence = com.workora.app.domain.usecase.hiringroom.ClassificationConfidence.MEDIO,
                    reason = "Inferencia por portal de empresa nacional (${rawJob.companyName})."
                )
            }
        }

        val formattedLocationLabel = when {
            geoResult.classification == GeographicClassification.NACIONAL -> {
                val flag = if (userCountry.equals("Ecuador", ignoreCase = true)) "🇪🇨 " else "📍 "
                val mode = geoResult.normalizedWorkMode.name.lowercase().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                "$flag${geoResult.detectedCity ?: geoResult.detectedCountry ?: userCountry} · $mode"
            }
            geoResult.classification == GeographicClassification.INTERNACIONAL && geoResult.eligibility == CountryEligibility.COMPATIBLE -> {
                "🌐 Remoto · ${if (geoResult.reason.contains("LATAM")) "LATAM" else "Internacional verificado"}"
            }
            geoResult.classification == GeographicClassification.INTERNACIONAL -> {
                "🌐 ${geoResult.detectedCountry ?: "Internacional"} · ${geoResult.normalizedWorkMode.name.lowercase().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }}"
            }
            else -> "📍 Ubicación por verificar"
        }

        runCatching {
            android.util.Log.d("WORKORA_PIPELINE_TRACE", "[STAGE 3. CLASSIFIER] Job: '${rawJob.title}', Company: '${rawJob.companyName}', LocInput: '${rawJob.location}', Class: ${geoResult.classification.name}, Elig: ${geoResult.eligibility.name}")
        }

        val roleTokens = roleEvidence(title)
        val functionTokens = meaningfulTokens(functions)
        val requirementTokens = meaningfulTokens(requirements)
        val roleCoverage = coverage(roleTokens, cvEvidence)
        val functionCoverage = coverage(functionTokens, cvEvidence)
        val requirementCoverage = coverage(requirementTokens, cvEvidence)
        val overallCoverage = coverage(jobEvidence, cvEvidence)
        val explicit = (roleTokens + functionTokens + requirementTokens).intersect(cvEvidence)
            .filter { it.length >= 5 }
            .distinct()

        var score = if (cvEvidence.isEmpty() || jobEvidence.isEmpty()) 0 else
            (roleCoverage * 0.35 + functionCoverage * 0.35 + requirementCoverage * 0.20 + overallCoverage * 0.10)
                .toInt().coerceIn(0, 100)

        val mandatory = Regex("(?i)(requisito obligatorio|indispensable|must have|requisito excluyente|debe contar con)[:\\s]+([^.;\\n]+)")
            .findAll(rawJob.requirements).flatMap { meaningfulTokens(normalize(it.groupValues[2])).asSequence() }.toSet()
        val missingMandatory = mandatory - cvEvidence
        if (mandatory.isNotEmpty() && cvEvidence.isNotEmpty()) {
            val mandatoryCoverage = coverage(mandatory, cvEvidence)
            score = (score * mandatoryCoverage / 100.0).toInt()
        }
        if (roleCoverage < 15) score = minOf(score, 35)

        val gaps = buildList {
            if (cvEvidence.isEmpty()) add("No hay texto de CV disponible para respaldar la evaluación")
            if (roleCoverage < 15) add("El CV no evidencia experiencia relacionada con el cargo")
            if (missingMandatory.isNotEmpty()) add("Requisitos obligatorios sin evidencia: ${missingMandatory.joinToString()}")
            if (isEmpty()) add("No se detectaron brechas textuales claras; revisar el contexto profesional")
        }
        val matches = explicit.take(12)
        val fitReason = when {
            cvEvidence.isEmpty() -> "Comparación no disponible: falta texto extraído de la hoja de vida."
            matches.isEmpty() -> "La comparación local no encontró evidencia específica compartida entre el CV y esta vacante."
            else -> "Coincidencias textuales detectadas en el CV y la vacante: ${matches.joinToString()}"
        }
        val conclusion = when {
            cvEvidence.isEmpty() -> "Compatibilidad no disponible hasta contar con texto del CV. No se realizó análisis de IA."
            score >= 75 -> "La estimación local encontró evidencia textual relacionada. No es un análisis de IA; confirma funciones y requisitos antes de postularte."
            score >= 40 -> "La estimación local encontró coincidencias parciales. No es un análisis de IA; revisa las brechas antes de postularte."
            else -> "La evidencia textual local es insuficiente para recomendar la postulación. No se realizó análisis de IA."
        }

        return HiringRoomJobEntity(
            id = rawJob.id,
            title = rawJob.title,
            companyName = rawJob.companyName,
            companyLogoUrl = rawJob.companyLogoUrl,
            location = formattedLocationLabel,
            workMode = geoResult.normalizedWorkMode.name,
            level = rawJob.level,
            description = rawJob.description,
            requirements = rawJob.requirements,
            applyUrl = rawJob.applyUrl,
            matchScore = score,
            category = geoResult.classification.name,
            isRecommended = score >= 75 && geoResult.eligibility == CountryEligibility.COMPATIBLE,
            postedDate = rawJob.postedDate,
            daysAgo = rawJob.daysAgo,
            salary = rawJob.salary,
            aiWhyFit = fitReason,
            aiMatches = matches.joinToString(" | ").ifBlank { "Sin evidencia coincidente" },
            aiGaps = gaps.joinToString(" | "),
            aiConclusion = conclusion,
            techScore = (requirementCoverage).coerceIn(0, 100),
            expScore = roleCoverage.coerceIn(0, 100),
            funcScore = functionCoverage.coerceIn(0, 100)
        )
    }

    private fun coverage(terms: Set<String>, cv: Set<String>): Int =
        if (terms.isEmpty() || cv.isEmpty()) 0 else (terms.intersect(cv).size * 100 / terms.size).coerceIn(0, 100)

    private fun normalize(value: String) = java.text.Normalizer.normalize(value.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")

    private fun meaningfulTokens(value: String): Set<String> = normalize(value)
        .split(Regex("[^a-z0-9+#.]+"))
        .filter { (it.length >= 4 || it in shortTechnicalTerms) && it !in stopWords }
        .map(::canonicalTerm)
        .toSet()

    // Career descriptors are excluded ("analyst" alone is not a specialty), while
    // the domain terms in titles remain evidence. Canonical forms cover common CV/job
    // wording differences in Spanish and English without assuming a profession.
    private fun roleEvidence(value: String): Set<String> = normalize(value)
        .split(Regex("[^a-z0-9+#.]+"))
        .filter { (it.length >= 4 || it in shortTechnicalTerms) && it !in roleDescriptors }
        .map(::canonicalTerm)
        .toSet()

    private fun canonicalTerm(token: String): String = when (token) {
        "dato", "datos", "data" -> "data"
        "analisis", "analysis", "analitica", "analitico", "analytics" -> "analytics"
        "informe", "informes", "reporte", "reportes", "report", "reports", "reporting" -> "reporting"
        "tablero", "tableros", "dashboard", "dashboards" -> "dashboard"
        "automatizacion", "automatizar", "automation", "automating", "automated" -> "automation"
        "consulta", "consultas", "query", "queries" -> "query"
        "procesamiento", "processing", "processed" -> "processing"
        "visualizacion", "visualization", "visualisation" -> "visualization"
        else -> token
    }

    private companion object {
        val shortTechnicalTerms = setOf("sql", "aws", "gcp", "sap", "crm", "erp", "r", "go", "c", "c++", "c#", ".net")
        val roleDescriptors = setOf(
            "analista", "analyst", "ingeniero", "engineer", "desarrollador", "developer", "programador", "programmer",
            "gerente", "manager", "coordinador", "coordinator", "especialista", "specialist", "asistente", "assistant",
            "pasante", "intern", "senior", "junior", "lead", "jefe", "supervisor"
        )
        val stopWords = setOf(
            "para", "como", "conocimientos", "experiencia", "experto", "experta", "manejo", "trabajo", "empresa", "equipo", "perfil",
            "responsable", "responsabilidades", "requisitos", "deseable", "deseables", "habilidad", "habilidades", "capacidad", "capacidades",
            "profesional", "profesionales", "educacion", "formacion", "nivel", "anos", "anios", "cargo", "puesto", "vacante", "buscamos",
            "busca", "debera", "debe", "tener", "contar", "realizar", "gestion", "gestionar", "desarrollo", "desarrollar",
            "analista", "sistemas", "administracion", "tecnologia", "coordinacion", "con", "del", "las", "los", "una", "uno",
            "este", "esta", "desde", "sobre", "entre", "cuando", "donde", "will", "with", "from", "this", "that", "have", "your"
        )
    }
}
