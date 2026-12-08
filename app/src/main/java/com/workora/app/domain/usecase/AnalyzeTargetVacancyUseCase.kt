package com.workora.app.domain.usecase

import com.workora.app.domain.model.TargetCompanyVacancy
import com.workora.app.domain.model.TargetCompanyVacancyAnalysis
import com.workora.app.domain.repository.AiProvider
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** Analyzes Target Company vacancies: automatic objective summaries with degree extraction and full CV compatibility evaluation. */
@Singleton
class AnalyzeTargetVacancyUseCase @Inject constructor(
    private val aiProvider: AiProvider
) {
    suspend fun executeSummary(
        vacancy: TargetCompanyVacancy
    ): TargetCompanyVacancyAnalysis {
        val prompt = buildSummaryPrompt(vacancy)
        val rawJson = aiProvider.generateJson(prompt, null)
        return parseAnalysisJson(vacancy.id, rawJson, defaultScore = 0)
    }

    suspend fun executeFullCvAnalysis(
        vacancy: TargetCompanyVacancy,
        cvSummary: String?
    ): TargetCompanyVacancyAnalysis {
        val prompt = buildCvAnalysisPrompt(vacancy, cvSummary)
        val rawJson = aiProvider.generateJson(prompt, null)
        return parseAnalysisJson(vacancy.id, rawJson, defaultScore = 50)
    }

    private fun buildSummaryPrompt(vacancy: TargetCompanyVacancy): String {
        return """
            Actúa como un Especialista en Selección y Análisis de Empleos.
            Tu tarea es generar un RESUMEN INFORMATIVO Y OBJETIVO de la vacante de empleo enviada.

            DATOS DE LA VACANTE:
            - Puesto: ${vacancy.title}
            - Empresa: ${vacancy.companyName}
            - Ubicación: ${vacancy.location}
            - Modalidad: ${vacancy.workMode}
            - Contenido/Descripción: ${vacancy.description.ifBlank { vacancy.title }}

            REGLAS STRICTAS:
            1. Genera un resumen conciso (2-3 frases) de qué busca la empresa y de qué trata el puesto.
            2. Extrae la carrera universitaria, formación académica o perfil profesional solicitado (ej. "Ingeniería en Sistemas", "Licenciatura en Administración", "Carreras afines", o "No especificada").
            3. Extrae las responsabilidades principales mencionadas explícitamente en el anuncio.
            4. Extrae los requisitos principales (años de experiencia, habilidades).
            5. Detecta las tecnologías, herramientas, lenguajes o softwares mencionados explícitamente.
            6. Si algún dato no está presente en la publicación, coloca "No especificada".
            7. NO inventes datos que no aparezcan en la vacante original.

            Devuelve ÚNICAMENTE un objeto JSON válido con este esquema exacto, sin bloques Markdown:
            {
              "roleSummary": "Explicación breve y concisa de qué trata el puesto y qué busca la empresa",
              "requiredDegree": "Carrera o formación universitaria solicitada en la oferta",
              "responsibilities": ["Responsabilidad 1", "Responsabilidad 2"],
              "requirements": ["Requisito 1", "Requisito 2"],
              "technologies": ["Tecnología 1", "Tecnología 2"]
            }
        """.trimIndent()
    }

    private fun buildCvAnalysisPrompt(
        vacancy: TargetCompanyVacancy,
        cvSummary: String?
    ): String {
        val cvText = cvSummary?.trim()?.takeIf { it.isNotBlank() }
            ?: "No hay texto de CV cargado. Compara de forma general."

        return """
            Actúa como un Asesor de Selección y Reclutador Técnico.
            Tu tarea es evaluar la compatibilidad de la vacante con la Hoja de Vida (CV) del candidato.

            DATOS DE LA VACANTE:
            - Puesto: ${vacancy.title}
            - Empresa: ${vacancy.companyName}
            - Ubicación: ${vacancy.location}
            - Modalidad: ${vacancy.workMode}
            - Contenido/Descripción: ${vacancy.description.ifBlank { vacancy.title }}

            HOJA DE VIDA (CV) DEL CANDIDATO:
            $cvText

            REGLAS STRICTAS:
            1. Calcula un porcentaje de compatibilidad "matchScore" entero entre 0 y 100 basado en evidencias reales del CV.
            2. Determina la recomendación final:
               - Si score >= 75%: "Alta compatibilidad — Recomendado postularse"
               - Si score 40-74%: "Compatibilidad media — Puede ser conveniente postularse"
               - Si score < 40%: "Baja compatibilidad — Evaluar antes de postularse"
            3. Extrae la carrera universitaria o formación requerida.
            4. "matchesWithCv": Coincidencias explícitas respaldadas por el CV.
            5. "pointsToStrengthen": Requisitos o tecnologías de la oferta que no están en el CV o están incompletas.

            Devuelve ÚNICAMENTE un objeto JSON válido con este esquema exacto, sin bloques Markdown:
            {
              "matchScore": 85,
              "recommendationText": "Alta compatibilidad — Recomendado postularse",
              "roleSummary": "Resumen conciso del puesto y nivel de adecuación con el CV",
              "requiredDegree": "Carrera universitaria solicitada",
              "responsibilities": ["Responsabilidad 1", "Responsabilidad 2"],
              "requirements": ["Requisito 1", "Requisito 2"],
              "technologies": ["Tecnología 1", "Tecnología 2"],
              "matchesWithCv": ["Coincidencia 1 respaldada por CV", "Coincidencia 2"],
              "pointsToStrengthen": ["Punto a fortalecer 1 (no presente en CV)", "Punto 2"]
            }
        """.trimIndent()
    }

    private fun parseAnalysisJson(
        vacancyId: String,
        rawJson: String,
        defaultScore: Int
    ): TargetCompanyVacancyAnalysis {
        return try {
            val cleaned = rawJson.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()

            val json = JSONObject(cleaned)

            val parseStringList = { key: String ->
                val arr = json.optJSONArray(key)
                val list = mutableListOf<String>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val str = arr.optString(i)
                        if (str.isNotBlank()) list.add(str)
                    }
                }
                list
            }

            val score = json.optInt("matchScore", defaultScore)
            val defaultRec = when {
                score >= 75 -> "Alta compatibilidad — Recomendado postularse"
                score >= 40 -> "Compatibilidad media — Puede ser conveniente postularse"
                else -> "Baja compatibilidad — Evaluar antes de postularse"
            }

            TargetCompanyVacancyAnalysis(
                vacancyId = vacancyId,
                roleSummary = json.optString("roleSummary", "Resumen no disponible."),
                requiredDegree = json.optString("requiredDegree", "No especificada"),
                responsibilities = parseStringList("responsibilities").ifEmpty { listOf("No especificada en el anuncio.") },
                requirements = parseStringList("requirements").ifEmpty { listOf("No especificada en el anuncio.") },
                technologies = parseStringList("technologies").ifEmpty { listOf("No especificada en el anuncio.") },
                matchesWithCv = parseStringList("matchesWithCv"),
                pointsToStrengthen = parseStringList("pointsToStrengthen"),
                matchScore = score,
                recommendationText = json.optString("recommendationText", defaultRec)
            )
        } catch (e: Throwable) {
            TargetCompanyVacancyAnalysis(
                vacancyId = vacancyId,
                roleSummary = "Resumen no disponible.",
                requiredDegree = "No especificada",
                responsibilities = listOf("No especificada en el anuncio."),
                requirements = listOf("No especificada en el anuncio."),
                technologies = listOf("No especificada en el anuncio."),
                matchesWithCv = emptyList(),
                pointsToStrengthen = emptyList(),
                matchScore = defaultScore,
                recommendationText = "Evaluación no disponible."
            )
        }
    }
}
