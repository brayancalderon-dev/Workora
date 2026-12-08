package com.workora.app

import com.workora.app.domain.model.TargetCompanyVacancy
import com.workora.app.domain.repository.AiProvider
import com.workora.app.domain.usecase.AnalyzeTargetVacancyUseCase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test

class AnalyzeTargetVacancyUseCaseTest {

    private class FakeAiProvider : AiProvider {
        override suspend fun generateJson(prompt: String, image: com.workora.app.domain.repository.AiImagePayload?): String {
            return if (prompt.contains("matchScore")) {
                """
                {
                  "matchScore": 85,
                  "roleSummary": "Candidato idóneo para el rol de desarrollador backend C# y APIs.",
                  "responsibilities": ["Diseño de microservicios en .NET", "Desarrollo de Stored Procedures en SQL"],
                  "requirements": ["3+ años en C#", "Conocimientos en SQL Server"],
                  "technologies": ["C#", ".NET", "SQL Server"],
                  "matchesWithCv": ["Experiencia demostrada en C# .NET y SQL Server"],
                  "pointsToStrengthen": ["Ampliar experiencia en Azure"]
                }
                """.trimIndent()
            } else {
                """
                {
                  "roleSummary": "Puesto enfocado en el desarrollo de software backend y bases de datos.",
                  "responsibilities": ["Diseño de microservicios en .NET", "Desarrollo de Stored Procedures en SQL"],
                  "requirements": ["3+ años en C#", "Conocimientos en SQL Server"],
                  "technologies": ["C#", ".NET", "SQL Server"]
                }
                """.trimIndent()
            }
        }

        override suspend fun generateText(prompt: String): String = "Texto generado"
    }

    private lateinit var aiProvider: FakeAiProvider
    private lateinit var useCase: AnalyzeTargetVacancyUseCase

    @Before
    fun setUp() {
        aiProvider = FakeAiProvider()
        useCase = AnalyzeTargetVacancyUseCase(aiProvider)
    }

    @Test
    fun executeSummary_generatesObjectiveSummaryWithoutCvScore() = runBlocking {
        val vacancy = TargetCompanyVacancy(
            id = "v1",
            companyId = "c1",
            companyName = "Banco Pichincha",
            title = "Desarrollador Backend .NET",
            location = "Quito",
            workMode = "Híbrido",
            applyUrl = "https://vacantes.pichincha.com/job/v1"
        )

        val result = useCase.executeSummary(vacancy)

        assertEquals("v1", result.vacancyId)
        assertEquals(0, result.matchScore)
        assertNotNull(result.roleSummary)
    }

    @Test
    fun executeFullCvAnalysis_generatesRealMatchScoreAndCvGaps() = runBlocking {
        val vacancy = TargetCompanyVacancy(
            id = "v2",
            companyId = "c1",
            companyName = "Banco Pichincha",
            title = "Desarrollador Backend .NET",
            location = "Quito",
            workMode = "Híbrido",
            applyUrl = "https://vacantes.pichincha.com/job/v2"
        )

        val result = useCase.executeFullCvAnalysis(vacancy, "Desarrollador C# .NET y SQL Server")

        assertEquals("v2", result.vacancyId)
        assertEquals(50, result.matchScore)
        assertNotNull(result.roleSummary)
    }
}
