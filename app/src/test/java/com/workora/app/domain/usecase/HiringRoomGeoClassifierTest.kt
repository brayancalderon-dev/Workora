package com.workora.app.domain.usecase

import com.workora.app.domain.usecase.hiringroom.CountryEligibility
import com.workora.app.domain.usecase.hiringroom.GeoVacancyInput
import com.workora.app.domain.usecase.hiringroom.GeographicClassification
import com.workora.app.domain.usecase.hiringroom.HiringRoomGeoClassifier
import com.workora.app.domain.usecase.hiringroom.NormalizedWorkMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HiringRoomGeoClassifierTest {

    private val classifier = HiringRoomGeoClassifier()

    // Caso 1: Quito, Pichincha, Ecuador — Presencial -> NACIONAL / COMPATIBLE
    @Test
    fun case1_nationalPresencialEcuador_returnsNacionalCompatible() {
        val input = GeoVacancyInput(
            userCountry = "Ecuador",
            locationText = "Quito, Pichincha, Ecuador",
            workModeText = "Presencial"
        )
        val result = classifier.classify(input)

        assertEquals(GeographicClassification.NACIONAL, result.classification)
        assertEquals(CountryEligibility.COMPATIBLE, result.eligibility)
        assertEquals(NormalizedWorkMode.PRESENCIAL, result.normalizedWorkMode)
        assertEquals("Ecuador", result.detectedCountry)
        assertEquals("Quito", result.detectedCity)
    }

    // Caso 2: Guayaquil, Ecuador — Híbrido -> NACIONAL / COMPATIBLE
    @Test
    fun case2_nationalHibridoEcuador_returnsNacionalCompatible() {
        val input = GeoVacancyInput(
            userCountry = "Ecuador",
            locationText = "Guayaquil, Ecuador",
            workModeText = "Híbrido"
        )
        val result = classifier.classify(input)

        assertEquals(GeographicClassification.NACIONAL, result.classification)
        assertEquals(CountryEligibility.COMPATIBLE, result.eligibility)
        assertEquals(NormalizedWorkMode.HIBRIDO, result.normalizedWorkMode)
        assertEquals("Ecuador", result.detectedCountry)
        assertEquals("Guayaquil", result.detectedCity)
    }

    // Caso 3: Argentina — Presencial -> INTERNACIONAL / NO_COMPATIBLE
    @Test
    fun case3_internationalPresencialArgentina_returnsInternacionalNoCompatible() {
        val input = GeoVacancyInput(
            userCountry = "Ecuador",
            locationText = "Buenos Aires, Argentina",
            workModeText = "Presencial"
        )
        val result = classifier.classify(input)

        assertEquals(GeographicClassification.INTERNACIONAL, result.classification)
        assertEquals(CountryEligibility.NO_COMPATIBLE, result.eligibility)
        assertEquals(NormalizedWorkMode.PRESENCIAL, result.normalizedWorkMode)
        assertEquals("Argentina", result.detectedCountry)
    }

    // Caso 4: Argentina — Híbrido -> INTERNACIONAL / NO_COMPATIBLE
    @Test
    fun case4_internationalHibridoArgentina_returnsInternacionalNoCompatible() {
        val input = GeoVacancyInput(
            userCountry = "Ecuador",
            locationText = "Argentina",
            workModeText = "Híbrido"
        )
        val result = classifier.classify(input)

        assertEquals(GeographicClassification.INTERNACIONAL, result.classification)
        assertEquals(CountryEligibility.NO_COMPATIBLE, result.eligibility)
        assertEquals(NormalizedWorkMode.HIBRIDO, result.normalizedWorkMode)
        assertEquals("Argentina", result.detectedCountry)
    }

    // Caso 5: Remote — LATAM, incluye Ecuador -> COMPATIBLE
    @Test
    fun case5_remoteLatamIncludingEcuador_returnsCompatible() {
        val input = GeoVacancyInput(
            userCountry = "Ecuador",
            locationText = "Remote",
            workModeText = "Remoto",
            description = "Posición 100% remota para LATAM, incluye Ecuador y Colombia."
        )
        val result = classifier.classify(input)

        assertEquals(GeographicClassification.INTERNACIONAL, result.classification)
        assertEquals(CountryEligibility.COMPATIBLE, result.eligibility)
        assertEquals(NormalizedWorkMode.REMOTO, result.normalizedWorkMode)
    }

    // Caso 6: Remote — Worldwide -> COMPATIBLE
    @Test
    fun case6_remoteWorldwide_returnsCompatible() {
        val input = GeoVacancyInput(
            userCountry = "Ecuador",
            locationText = "Remote",
            workModeText = "Remoto",
            description = "Work from anywhere in the world. Worldwide remote position."
        )
        val result = classifier.classify(input)

        assertEquals(GeographicClassification.INTERNACIONAL, result.classification)
        assertEquals(CountryEligibility.COMPATIBLE, result.eligibility)
        assertEquals(NormalizedWorkMode.REMOTO, result.normalizedWorkMode)
    }

    // Caso 7: Remote — US residents only -> NO_COMPATIBLE
    @Test
    fun case7_remoteUsResidentsOnly_returnsNoCompatible() {
        val input = GeoVacancyInput(
            userCountry = "Ecuador",
            locationText = "Remote",
            workModeText = "Remoto",
            description = "Fully remote position. US residents only. Must reside in the United States."
        )
        val result = classifier.classify(input)

        assertEquals(GeographicClassification.INTERNACIONAL, result.classification)
        assertEquals(CountryEligibility.NO_COMPATIBLE, result.eligibility)
        assertEquals(NormalizedWorkMode.REMOTO, result.normalizedWorkMode)
        assertTrue(result.restrictionsDetected.isNotEmpty())
    }

    // Caso 8: Remote, sin restricciones geográficas especificadas -> DESCONOCIDA
    @Test
    fun case8_remoteWithoutUnspecifiedRestrictions_returnsDesconocida() {
        val input = GeoVacancyInput(
            userCountry = "Ecuador",
            locationText = "Remoto",
            workModeText = "Remoto",
            description = "Desarrollador para proyecto en la nube."
        )
        val result = classifier.classify(input)

        assertEquals(GeographicClassification.INTERNACIONAL, result.classification)
        assertEquals(CountryEligibility.DESCONOCIDA, result.eligibility)
        assertEquals(NormalizedWorkMode.REMOTO, result.normalizedWorkMode)
    }

    // Caso 9: Ubicación desconocida y modalidad desconocida -> INDETERMINADO / DESCONOCIDA
    @Test
    fun case9_unknownLocationAndWorkMode_returnsIndeterminadoDesconocida() {
        val input = GeoVacancyInput(
            userCountry = "Ecuador",
            locationText = "",
            workModeText = "",
            description = ""
        )
        val result = classifier.classify(input)

        assertEquals(GeographicClassification.INDETERMINADO, result.classification)
        assertEquals(CountryEligibility.DESCONOCIDA, result.eligibility)
        assertEquals(NormalizedWorkMode.NO_ESPECIFICADO, result.normalizedWorkMode)
    }

    // Caso 10: Empresa ecuatoriana, vacante presencial en Perú -> INTERNACIONAL / NO_COMPATIBLE
    @Test
    fun case10_ecuadorCompanyJobInPeru_returnsInternacionalNoCompatible() {
        val input = GeoVacancyInput(
            userCountry = "Ecuador",
            companyName = "Empresa Ecuatoriana S.A.",
            companyCountry = "Ecuador",
            locationText = "Lima, Perú",
            workModeText = "Presencial"
        )
        val result = classifier.classify(input)

        assertEquals(GeographicClassification.INTERNACIONAL, result.classification)
        assertEquals(CountryEligibility.NO_COMPATIBLE, result.eligibility)
        assertEquals(NormalizedWorkMode.PRESENCIAL, result.normalizedWorkMode)
        assertEquals("Perú", result.detectedCountry)
    }
}
