package com.workora.app.domain.usecase.hiringroom

import java.text.Normalizer

data class GeoVacancyInput(
    val userCountry: String = "Ecuador",
    val vacancyTitle: String = "",
    val locationText: String = "",
    val workModeText: String = "",
    val description: String = "",
    val companyName: String = "",
    val companyCountry: String? = null
)

enum class NormalizedWorkMode {
    PRESENCIAL,
    HIBRIDO,
    REMOTO,
    NO_ESPECIFICADO
}

enum class GeographicClassification {
    NACIONAL,
    INTERNACIONAL,
    INDETERMINADO
}

enum class CountryEligibility {
    COMPATIBLE,
    NO_COMPATIBLE,
    DESCONOCIDA
}

enum class ClassificationConfidence {
    ALTO,
    MEDIO,
    BAJO
}

data class GeoClassificationResult(
    val detectedCountry: String?,
    val detectedCity: String?,
    val normalizedWorkMode: NormalizedWorkMode,
    val classification: GeographicClassification,
    val eligibility: CountryEligibility,
    val confidence: ClassificationConfidence,
    val reason: String,
    val restrictionsDetected: List<String> = emptyList()
)

class HiringRoomGeoClassifier {

    fun classify(input: GeoVacancyInput): GeoClassificationResult {
        val userCountryNorm = normalize(input.userCountry)
        val locationNorm = normalize(input.locationText)
        val workModeNorm = normalize(input.workModeText)
        val titleNorm = normalize(input.vacancyTitle)
        val descNorm = normalize(input.description)
        val combinedText = "$locationNorm $workModeNorm $titleNorm $descNorm"

        // 1. Detect Work Mode
        val workMode = detectWorkMode(workModeNorm, locationNorm, titleNorm, descNorm)

        // 2. Detect Vacancy Country & City
        val (detectedCountry, detectedCity) = detectGeography(input.locationText, input.description)

        // 3. Detect Explicit Residency / Work Authorization Restrictions
        val restrictions = detectRestrictions(input.description, input.locationText)

        // Rule 7: Location & Work Mode completely unknown
        if (detectedCountry == null && detectedCity == null && locationNorm.isBlank() && workMode == NormalizedWorkMode.NO_ESPECIFICADO) {
            return GeoClassificationResult(
                detectedCountry = null,
                detectedCity = null,
                normalizedWorkMode = NormalizedWorkMode.NO_ESPECIFICADO,
                classification = GeographicClassification.INDETERMINADO,
                eligibility = CountryEligibility.DESCONOCIDA,
                confidence = ClassificationConfidence.BAJO,
                reason = "No se pudo determinar el país ni la modalidad de la vacante.",
                restrictionsDetected = restrictions
            )
        }

        val vacancyCountryNorm = detectedCountry?.let(::normalize).orEmpty()
        val isNationalLocation = vacancyCountryNorm == userCountryNorm ||
                (detectedCountry == null && locationNorm.contains(userCountryNorm))

        // Rule 1: National Vacancy Identified
        if (isNationalLocation) {
            return GeoClassificationResult(
                detectedCountry = detectedCountry ?: input.userCountry,
                detectedCity = detectedCity,
                normalizedWorkMode = workMode,
                classification = GeographicClassification.NACIONAL,
                eligibility = CountryEligibility.COMPATIBLE,
                confidence = if (detectedCountry != null) ClassificationConfidence.ALTO else ClassificationConfidence.MEDIO,
                reason = "La vacante corresponde a la ubicación nacional seleccionada (${input.userCountry}).",
                restrictionsDetected = restrictions
            )
        }

        // Check if vacancy is located in another specific country (e.g. Argentina, Peru)
        val isExplicitOtherCountry = detectedCountry != null && vacancyCountryNorm != userCountryNorm

        // Rule 2 & 3: International On-site or Hybrid Vacancy in another country
        if (isExplicitOtherCountry && (workMode == NormalizedWorkMode.PRESENCIAL || workMode == NormalizedWorkMode.HIBRIDO)) {
            return GeoClassificationResult(
                detectedCountry = detectedCountry,
                detectedCity = detectedCity,
                normalizedWorkMode = workMode,
                classification = GeographicClassification.INTERNACIONAL,
                eligibility = CountryEligibility.NO_COMPATIBLE,
                confidence = ClassificationConfidence.ALTO,
                reason = "La vacante requiere presencialidad física en $detectedCountry, incompatible con ${input.userCountry}.",
                restrictionsDetected = restrictions
            )
        }

        // Rule 5: Remote job with explicit local residency restriction (e.g. "US residents only")
        if (restrictions.isNotEmpty() && workMode == NormalizedWorkMode.REMOTO) {
            return GeoClassificationResult(
                detectedCountry = detectedCountry ?: "Internacional",
                detectedCity = detectedCity,
                normalizedWorkMode = workMode,
                classification = GeographicClassification.INTERNACIONAL,
                eligibility = CountryEligibility.NO_COMPATIBLE,
                confidence = ClassificationConfidence.ALTO,
                reason = "La vacante es remota pero exige residencia o permiso exclusivo: ${restrictions.first()}.",
                restrictionsDetected = restrictions
            )
        }

        // Rule 4: Remote job explicitly accepting candidate's country or LATAM / Worldwide
        val hasExplicitRemoteEligibility = combinedText.contains("incluye ${userCountryNorm}") ||
                combinedText.contains("latam") ||
                combinedText.contains("latinoamerica") ||
                combinedText.contains("worldwide") ||
                combinedText.contains("cualquier pais") ||
                combinedText.contains("global")

        if (workMode == NormalizedWorkMode.REMOTO && hasExplicitRemoteEligibility) {
            return GeoClassificationResult(
                detectedCountry = detectedCountry ?: "Internacional",
                detectedCity = detectedCity,
                normalizedWorkMode = workMode,
                classification = GeographicClassification.INTERNACIONAL,
                eligibility = CountryEligibility.COMPATIBLE,
                confidence = ClassificationConfidence.ALTO,
                reason = "Vacante remota internacional con elegibilidad confirmada para ${input.userCountry} / LATAM / Worldwide.",
                restrictionsDetected = restrictions
            )
        }

        // Rule 6: Remote without clear country eligibility
        if (workMode == NormalizedWorkMode.REMOTO) {
            return GeoClassificationResult(
                detectedCountry = detectedCountry ?: "Internacional",
                detectedCity = detectedCity,
                normalizedWorkMode = workMode,
                classification = GeographicClassification.INTERNACIONAL,
                eligibility = CountryEligibility.DESCONOCIDA,
                confidence = ClassificationConfidence.MEDIO,
                reason = "La vacante indica modalidad remota pero no especifica restricciones o países permitidos.",
                restrictionsDetected = restrictions
            )
        }

        // Fallback: International or Indeterminate
        val classification = if (isExplicitOtherCountry) GeographicClassification.INTERNACIONAL else GeographicClassification.INDETERMINADO
        val eligibility = if (isExplicitOtherCountry) CountryEligibility.NO_COMPATIBLE else CountryEligibility.DESCONOCIDA

        return GeoClassificationResult(
            detectedCountry = detectedCountry,
            detectedCity = detectedCity,
            normalizedWorkMode = workMode,
            classification = classification,
            eligibility = eligibility,
            confidence = ClassificationConfidence.BAJO,
            reason = "Ubicación o modalidad no determinada con suficiente certeza.",
            restrictionsDetected = restrictions
        )
    }

    private fun detectWorkMode(
        workModeNorm: String,
        locationNorm: String,
        titleNorm: String,
        descNorm: String
    ): NormalizedWorkMode {
        val combined = "$workModeNorm $locationNorm $titleNorm $descNorm"

        return when {
            combined.contains("hibrido") || combined.contains("hybrid") -> NormalizedWorkMode.HIBRIDO
            combined.contains("remoto") || combined.contains("remote") || combined.contains("work from home") || combined.contains("teletrabajo") -> NormalizedWorkMode.REMOTO
            combined.contains("presencial") || combined.contains("onsite") || combined.contains("on site") || combined.contains("en oficina") -> NormalizedWorkMode.PRESENCIAL
            else -> NormalizedWorkMode.NO_ESPECIFICADO
        }
    }

    private fun detectGeography(locationText: String, description: String): Pair<String?, String?> {
        val locNorm = normalize(locationText)
        val descNorm = normalize(description)

        val cityFromLoc = detectCity(locNorm)
        val countryFromLoc = detectCountry(locNorm) ?: cityFromLoc?.let(::detectCountryForCity)

        if (countryFromLoc != null) {
            return countryFromLoc to cityFromLoc
        }

        val cityFromDesc = detectCity(descNorm)
        val countryFromDesc = detectCountry(descNorm)

        if ((locNorm.contains("remote") || locNorm.contains("remoto") || locNorm.isBlank()) &&
            (descNorm.contains("latam") || descNorm.contains("latinoamerica") || descNorm.contains("worldwide") || descNorm.contains("global"))) {
            return null to cityFromDesc
        }

        return countryFromDesc to (cityFromLoc ?: cityFromDesc)
    }

    private fun detectCity(textNorm: String): String? {
        return when {
            textNorm.contains("quito") -> "Quito"
            textNorm.contains("guayaquil") -> "Guayaquil"
            textNorm.contains("cuenca") -> "Cuenca"
            textNorm.contains("ambato") -> "Ambato"
            textNorm.contains("buenos aires") -> "Buenos Aires"
            textNorm.contains("bogota") -> "Bogotá"
            textNorm.contains("lima") -> "Lima"
            textNorm.contains("ciudad de mexico") || textNorm.contains("cdmx") -> "Ciudad de México"
            textNorm.contains("santiago") -> "Santiago"
            else -> null
        }
    }

    private fun detectCountry(textNorm: String): String? {
        return when {
            textNorm.contains("ecuador") -> "Ecuador"
            textNorm.contains("argentina") -> "Argentina"
            textNorm.contains("peru") -> "Perú"
            textNorm.contains("colombia") -> "Colombia"
            textNorm.contains("mexico") -> "México"
            textNorm.contains("chile") -> "Chile"
            textNorm.contains("estados unidos") || textNorm.contains("united states") || textNorm.contains("usa") -> "Estados Unidos"
            textNorm.contains("espana") || textNorm.contains("spain") -> "España"
            else -> null
        }
    }

    private fun detectCountryForCity(city: String): String? {
        return when (city) {
            "Quito", "Guayaquil", "Cuenca", "Ambato" -> "Ecuador"
            "Buenos Aires" -> "Argentina"
            "Bogotá" -> "Colombia"
            "Lima" -> "Perú"
            "Ciudad de México" -> "México"
            "Santiago" -> "Chile"
            else -> null
        }
    }

    private fun detectRestrictions(description: String, locationText: String): List<String> {
        val combined = "$description $locationText"
        val norm = normalize(combined)
        val list = mutableListOf<String>()

        if (norm.contains("us residents only") || norm.contains("must reside in the united states") || norm.contains("solo residentes de estados unidos")) {
            list.add("Exclusivo para residentes en Estados Unidos")
        }
        if (norm.contains("solo residentes de mexico") || norm.contains("residencia en mexico")) {
            list.add("Exclusivo para residentes en México")
        }
        if (norm.contains("contratacion exclusiva en colombia") || norm.contains("solo residentes en colombia")) {
            list.add("Exclusivo para residentes en Colombia")
        }
        if (norm.contains("candidates located in argentina") || norm.contains("solo residentes de argentina")) {
            list.add("Exclusivo para residentes en Argentina")
        }
        if (norm.contains("must be authorized to work in") || norm.contains("requires local work permit")) {
            list.add("Requiere permiso de trabajo local autorizado")
        }

        return list
    }

    private fun normalize(value: String): String = Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
}
