package com.workora.app.presentation.jobs

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workora.app.data.local.entity.HiringRoomJobEntity
import com.workora.app.data.remote.hiringroom.HiringRoomCompanySource
import com.workora.app.data.remote.hiringroom.HiringRoomCompany
import com.workora.app.data.remote.hiringroom.HiringRoomWebSearch
import com.workora.app.domain.repository.HiringRoomRepository
import com.workora.app.domain.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import javax.inject.Inject

sealed class SearchStatus {
    data object Idle : SearchStatus()
    data class Searching(val stepMessage: String, val progressFraction: Float) : SearchStatus()
    data class Completed(val message: String) : SearchStatus()
    data class Error(val error: String) : SearchStatus()
}

data class HiringRoomStats(
    val totalAnalyzed: Int = 0,
    val recommendedCount: Int = 0,
    val highMatchCount: Int = 0,
    val companiesCount: Int = 0
)

data class DiscoveredCompanyRecommendation(
    val company: HiringRoomCompany,
    val matchReason: String,
    val matchingSkills: List<String>,
    val isSubscribed: Boolean
)

data class SkillCategoryGroup(
    val categoryName: String,
    val skills: List<String>
)

data class CandidateSearchProfile(
    val primaryRole: String,
    val mainAreas: List<String>,
    val relatedAreas: List<String>,
    val exploratoryAreas: List<String>,
    val relatedJobTitles: List<String>,
    val skillCategories: List<SkillCategoryGroup>,
    val topSkills: List<String>,
    val detectedLocation: String?,
    val supportedModalities: List<String>,
    val cvFileName: String?
)

@HiltViewModel
class HiringRoomViewModel @Inject constructor(
    private val repository: HiringRoomRepository,
    private val profileRepository: ProfileRepository,
    private val aiProvider: com.workora.app.domain.repository.AiProvider,
    @ApplicationContext private val context: Context
) : ViewModel() {

    enum class AiDiscoveryStatus {
        PENDING,
        RUNNING,
        PAUSED,
        CANCELLED,
        COMPLETED,
        ERROR
    }

    data class RealTimeDiscoveryState(
        val status: AiDiscoveryStatus = AiDiscoveryStatus.PENDING,
        val progressPercentage: Int = 0,
        val currentQuery: String = "",
        val completedQueriesCount: Int = 0,
        val totalQueriesCount: Int = 0,
        val discoveredCompanies: List<HiringRoomCompany> = emptyList(),
        val queryLogs: List<com.workora.app.data.remote.hiringroom.QueryDiagnosticLog> = emptyList(),
        val errorMessage: String? = null
    )

    data class SearchAreaItem(
        val name: String,
        val relevance: String = "high",
        val reason: String = ""
    )

    data class HiringRoomSearchStrategy(
        val professionalProfile: String,
        val primaryAreas: List<SearchAreaItem>,
        val relatedAreas: List<SearchAreaItem>,
        val exploratoryAreas: List<SearchAreaItem>,
        val jobTitles: List<String>,
        val searchKeywords: List<String>,
        val searchQueries: List<String>,
        val recommendedSectors: List<String>,
        val remoteSearchTerms: List<String>
    )

    sealed interface AiStrategyState {
        data object Idle : AiStrategyState
        data object Generating : AiStrategyState
        data class Success(val strategy: HiringRoomSearchStrategy) : AiStrategyState
        data class Error(val message: String, val fallbackStrategy: HiringRoomSearchStrategy) : AiStrategyState
    }

    private val _aiStrategyState = MutableStateFlow<AiStrategyState>(AiStrategyState.Idle)
    val aiStrategyState: StateFlow<AiStrategyState> = _aiStrategyState.asStateFlow()

    val countryCatalog = listOf(
        "Ecuador", "Colombia", "Perú", "México", "Argentina", "Chile", "España", "Estados Unidos",
        "Uruguay", "Costa Rica", "Panamá", "Guatemala", "República Dominicana", "Bolivia", "Paraguay", "Internacional"
    )

    private val geoPrefs = context.getSharedPreferences("hiringroom_geo_config", Context.MODE_PRIVATE)

    private val _selectedCountry = MutableStateFlow(geoPrefs.getString("selected_country", "Ecuador") ?: "Ecuador")
    val selectedCountry: StateFlow<String> = _selectedCountry.asStateFlow()

    private val _includeRemote = MutableStateFlow(geoPrefs.getBoolean("include_remote", true))
    val includeRemote: StateFlow<Boolean> = _includeRemote.asStateFlow()

    fun setSelectedCountry(country: String) {
        _selectedCountry.value = country
        geoPrefs.edit().putString("selected_country", country).apply()
    }

    fun setIncludeRemote(include: Boolean) {
        _includeRemote.value = include
        geoPrefs.edit().putBoolean("include_remote", include).apply()
    }

    val userProfile: StateFlow<com.workora.app.domain.model.Profile?> = profileRepository.getProfile()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val customSkillPrefs = context.getSharedPreferences("hiringroom_custom_skills", Context.MODE_PRIVATE)

    private val _customAddedSkills = MutableStateFlow(customSkillPrefs.getStringSet("added_skills", emptySet()).orEmpty())
    val customAddedSkills: StateFlow<Set<String>> = _customAddedSkills.asStateFlow()

    private val _customRemovedSkills = MutableStateFlow(customSkillPrefs.getStringSet("removed_skills", emptySet()).orEmpty())
    val customRemovedSkills: StateFlow<Set<String>> = _customRemovedSkills.asStateFlow()

    fun addCustomSkill(skill: String) {
        val clean = skill.trim()
        if (clean.isBlank()) return
        val updatedAdded = _customAddedSkills.value + clean
        val updatedRemoved = _customRemovedSkills.value - clean
        _customAddedSkills.value = updatedAdded
        _customRemovedSkills.value = updatedRemoved
        customSkillPrefs.edit()
            .putStringSet("added_skills", updatedAdded)
            .putStringSet("removed_skills", updatedRemoved)
            .apply()
    }

    fun removeSkill(skill: String) {
        val clean = skill.trim()
        if (clean.isBlank()) return
        val updatedAdded = _customAddedSkills.value - clean
        val updatedRemoved = _customRemovedSkills.value + clean
        _customAddedSkills.value = updatedAdded
        _customRemovedSkills.value = updatedRemoved
        customSkillPrefs.edit()
            .putStringSet("added_skills", updatedAdded)
            .putStringSet("removed_skills", updatedRemoved)
            .apply()
    }

    val candidateSearchProfile: StateFlow<CandidateSearchProfile?> = combine(
        profileRepository.getProfile(),
        _customAddedSkills,
        _customRemovedSkills
    ) { profile, added, removed ->
        val cvText = profile?.summary.orEmpty()
        if (cvText.isBlank() && added.isEmpty()) null else buildCandidateSearchProfile(profile, cvText, added, removed)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private fun buildCandidateSearchProfile(
        profile: com.workora.app.domain.model.Profile?,
        cvText: String,
        addedSkills: Set<String>,
        removedSkills: Set<String>
    ): CandidateSearchProfile {
        val cvLower = cvText.lowercase()

        val primaryRole = profile?.name?.trim()?.takeIf { it.isNotBlank() && !it.equals("Usuario", ignoreCase = true) }
            ?: when {
                cvLower.contains("desarrollador full stack") || cvLower.contains("fullstack") -> "Ingeniero en Sistemas / Desarrollador Full Stack"
                cvLower.contains("ingenier") || cvLower.contains("sistemas") -> "Ingeniero en Sistemas / Desarrollador de Software"
                cvLower.contains("backend") || cvLower.contains("c#") || cvLower.contains(".net") -> "Ingeniero en Sistemas / Desarrollador Backend & .NET"
                cvLower.contains("marketing") || cvLower.contains("comunicacion") -> "Profesional en Marketing & Comunicación"
                cvLower.contains("contab") || cvLower.contains("finanza") -> "Profesional en Contabilidad & Finanzas"
                cvLower.contains("diseno") || cvLower.contains("ui/ux") -> "Diseñador & Especialista UI/UX"
                cvLower.contains("recursos humanos") || cvLower.contains("talento") -> "Especialista en Recursos Humanos & Talento"
                else -> "Perfil profesional"
            }

        val mainAreas = mutableListOf<String>()
        if (cvLower.contains("backend") || cvLower.contains("c#") || cvLower.contains(".net") || cvLower.contains("java")) mainAreas.add("Desarrollo Backend")
        if (cvLower.contains("sql") || cvLower.contains("stored procedures") || cvLower.contains("datos")) mainAreas.add("Bases de Datos & SQL")

        val relatedAreas = mutableListOf<String>()
        if (cvLower.contains("api") || cvLower.contains("rest") || cvLower.contains("microservicio")) relatedAreas.add("APIs REST & Microservicios")
        if (cvLower.contains("etl") || cvLower.contains("dtsx")) relatedAreas.add("Integración de Datos / ETL")
        if (cvLower.contains("bi") || cvLower.contains("power bi") || cvLower.contains("reporting")) relatedAreas.add("Business Intelligence")

        val exploratoryAreas = mutableListOf<String>()
        if (cvLower.contains("ia") || cvLower.contains("gemini") || cvLower.contains("openai") || cvLower.contains("automatiz")) exploratoryAreas.add("IA & Automatización")
        if (cvLower.contains("android") || cvLower.contains("kotlin") || cvLower.contains("mobile")) exploratoryAreas.add("Desarrollo Móvil")
        if (cvLower.contains("docker") || cvLower.contains("ci/cd") || cvLower.contains("cloud") || cvLower.contains("aws")) exploratoryAreas.add("DevOps & Cloud")

        val titlesSet = mutableSetOf<String>()
        titlesSet.add("Software Engineer")
        titlesSet.add("Software Developer")

        if (cvLower.contains("c#") || cvLower.contains(".net") || cvLower.contains("backend") || cvLower.contains("sistemas")) {
            titlesSet.add("Backend Developer")
            titlesSet.add(".NET / C# Developer")
            titlesSet.add("Systems Engineer")
        }
        if (cvLower.contains("full stack") || cvLower.contains("fullstack") || (cvLower.contains("backend") && cvLower.contains("front"))) {
            titlesSet.add("Full Stack Developer")
            titlesSet.add("Web Developer")
        }
        if (cvLower.contains("sql") || cvLower.contains("stored procedures") || cvLower.contains("datos") || cvLower.contains("data")) {
            titlesSet.add("Database Developer / SQL")
            titlesSet.add("Programmer Analyst")
        }
        if (cvLower.contains("bi") || cvLower.contains("power bi") || cvLower.contains("reporting") || cvLower.contains("etl") || cvLower.contains("dtsx")) {
            titlesSet.add("BI & Data Analyst")
            titlesSet.add("ETL / Data Integration Developer")
        }

        val rawBackend = mutableListOf<String>()
        if (cvLower.contains("c#")) rawBackend.add("C#")
        if (cvLower.contains(".net") || cvLower.contains("asp.net")) rawBackend.add(".NET Core / ASP.NET")
        if (cvLower.contains("java") || cvLower.contains("spring")) rawBackend.add("Java / Spring")
        if (cvLower.contains("api") || cvLower.contains("rest") || cvLower.contains("microservicio")) rawBackend.add("APIs REST & Microservicios")

        val rawDatabase = mutableListOf<String>()
        if (cvLower.contains("sql server") || cvLower.contains("sql")) rawDatabase.add("SQL Server")
        if (cvLower.contains("stored procedure") || cvLower.contains("procedimientos almacenados")) rawDatabase.add("Stored Procedures")
        if (cvLower.contains("etl") || cvLower.contains("dtsx")) rawDatabase.add("ETL / DTSX Integration")
        if (cvLower.contains("power bi") || cvLower.contains("reporting services") || cvLower.contains("bi")) rawDatabase.add("Power BI & Reporting")

        val rawTools = mutableListOf<String>()
        if (cvLower.contains("git")) rawTools.add("Git / GitHub")
        if (cvLower.contains("docker")) rawTools.add("Docker")
        if (cvLower.contains("ci/cd") || cvLower.contains("jenkins") || cvLower.contains("gitlab")) rawTools.add("CI / CD")

        val userCustomList = addedSkills.toList()
        val allRaw = ((rawBackend + rawDatabase + rawTools + userCustomList).distinct() - removedSkills)

        val categories = mutableListOf<SkillCategoryGroup>()
        val filteredBackend = rawBackend.filterNot { it in removedSkills }
        val filteredDatabase = rawDatabase.filterNot { it in removedSkills }
        val filteredTools = rawTools.filterNot { it in removedSkills }
        val customOnly = userCustomList.filterNot { it in removedSkills }

        if (filteredBackend.isNotEmpty()) categories.add(SkillCategoryGroup("Backend & Lenguajes", filteredBackend))
        if (filteredDatabase.isNotEmpty()) categories.add(SkillCategoryGroup("Bases de Datos & Data", filteredDatabase))
        if (filteredTools.isNotEmpty()) categories.add(SkillCategoryGroup("Herramientas & DevOps", filteredTools))
        if (customOnly.isNotEmpty()) categories.add(SkillCategoryGroup("Agregadas por el usuario", customOnly))

        val topSkills = allRaw.take(6)

        val detectedLocation = Regex("(?i)\\b(Quito|Guayaquil|Cuenca|Ambato|Manta|Loja|Riobamba|Pichincha|Ecuador)\\b")
            .find(cvText)?.value

        val modalities = listOf("Presencial", "Híbrido", "Remoto Local", "Remoto Internacional")

        return CandidateSearchProfile(
            primaryRole = primaryRole,
            mainAreas = mainAreas.ifEmpty { listOf("Tecnología & Software") },
            relatedAreas = relatedAreas,
            exploratoryAreas = exploratoryAreas,
            relatedJobTitles = titlesSet.toList(),
            skillCategories = categories,
            topSkills = topSkills,
            detectedLocation = detectedLocation,
            supportedModalities = modalities,
            cvFileName = profile?.pdfFileName
        )
    }

    fun generateAiSearchStrategy() {
        val currentProfile = candidateSearchProfile.value
        if (currentProfile == null) {
            _aiStrategyState.value = AiStrategyState.Error(
                "No hay un perfil cargado. Por favor configura tu CV en Perfil.",
                buildFallbackStrategy(null)
            )
            return
        }

        if (_aiStrategyState.value is AiStrategyState.Generating) return

        viewModelScope.launch {
            _aiStrategyState.value = AiStrategyState.Generating
            try {
                val prompt = buildStrategyPrompt(currentProfile)
                val rawJson = withContext(Dispatchers.IO) {
                    aiProvider.generateJson(prompt, null)
                }
                val parsedStrategy = parseStrategyJson(rawJson, currentProfile)
                _aiStrategyState.value = AiStrategyState.Success(parsedStrategy)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                val fallback = buildFallbackStrategy(currentProfile)
                _aiStrategyState.value = AiStrategyState.Error(
                    "No se pudo consultar el servicio de IA (${e.message ?: "error de red"}). Se generó una estrategia local con tu perfil.",
                    fallback
                )
            }
        }
    }

    private fun buildStrategyPrompt(profile: CandidateSearchProfile): String {
        val activeSkills = profile.skillCategories.flatMap { it.skills }.distinct().joinToString(", ")
        val country = _selectedCountry.value
        val isRemoteEnabled = _includeRemote.value
        val remoteNotice = if (isRemoteEnabled) "SÍ incluye búsquedas internacionales de empleos 100% remotas (remote / work from home)." else "NO incluyas búsquedas remotas internacionales. Limítate a la búsqueda del país seleccionado ($country)."

        return """
            Actúa como un Asesor de Búsqueda Laboral y Especialista en Reclutamiento Corporativo.
            Tu objetivo es analizar el perfil del candidato y generar una ESTRATEGIA INTELIGENTE DE BÚSQUEDA DE EMPRESAS Y VACANTES.

            PERFIL DEL CANDIDATO:
            - Rol/Título principal: ${profile.primaryRole}
            - País de búsqueda seleccionado por el usuario: $country
            - Incluir empleos internacionales remotos: $isRemoteEnabled ($remoteNotice)
            - Habilidades y tecnologías activas: ${activeSkills.ifBlank { "Tecnología y desarrollo de software" }}
            - Áreas preliminares: ${profile.mainAreas.joinToString(", ")}

            REGLAS STRICTAS:
            1. Analiza holística y dinámicamente el perfil (sin importar si es Ingeniería, Marketing, Finanzas, Diseño, RRHH, etc.).
            2. Genera las áreas clasificadas en:
               - "primaryAreas": Áreas de fuerte coincidencia directa (relevance: "high").
               - "relatedAreas": Áreas derivadas o especializaciones compatibles (relevance: "medium").
               - "exploratoryAreas": Áreas adyacentes de crecimiento u oportunidades adicionales (relevance: "low").
            3. Genera "jobTitles" con nombres de cargos equivalentes en español e inglés.
            4. Genera "searchKeywords" y "searchQueries" específicas para $country (ej. "site:hiringroom.com $country <cargo>").
               Si la búsqueda remota está activada ($isRemoteEnabled), incluye también consultas internacionales de empresas remotas (ej. "site:hiringroom.com <cargo> remoto" o "site:hiringroom.com <cargo> remote").
            5. Genera "recommendedSectors" (sectores empresariales afines en $country e internacionales) y "remoteSearchTerms".

            Devuelve ÚNICAMENTE un objeto JSON válido con este esquema exacto, sin bloques Markdown:
            {
              "professionalProfile": "Resumen conciso del perfil identificado",
              "primaryAreas": [
                {"name": "Área Principal", "relevance": "high", "reason": "Justificación sólida basada en el perfil"}
              ],
              "relatedAreas": [
                {"name": "Área Relacionada", "relevance": "medium", "reason": "Justificación basada en competencias transferibles"}
              ],
              "exploratoryAreas": [
                {"name": "Área Exploratoria", "relevance": "low", "reason": "Justificación para exploración de oportunidades"}
              ],
              "jobTitles": ["Cargo 1", "Cargo 2"],
              "searchKeywords": ["keyword1", "keyword2"],
              "searchQueries": ["site:hiringroom.com cargo1 $country", "site:hiringroom.com cargo1 remoto"],
              "recommendedSectors": ["Sector 1", "Sector 2"],
              "remoteSearchTerms": ["remoto", "remote", "trabajo desde casa"]
            }
        """.trimIndent()
    }

    private fun parseStrategyJson(rawJson: String, profile: CandidateSearchProfile): HiringRoomSearchStrategy {
        val cleaned = rawJson.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val json = org.json.JSONObject(cleaned)

        val profSummary = json.optString("professionalProfile", profile.primaryRole)

        val parseAreas = { key: String, defaultRel: String ->
            val arr = json.optJSONArray(key)
            val list = mutableListOf<SearchAreaItem>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i)
                    if (obj != null) {
                        list.add(
                            SearchAreaItem(
                                name = obj.optString("name", "Área"),
                                relevance = obj.optString("relevance", defaultRel),
                                reason = obj.optString("reason", "Basado en tu perfil profesional")
                            )
                        )
                    } else {
                        val str = arr.optString(i)
                        if (str.isNotBlank()) list.add(SearchAreaItem(str, defaultRel, "Basado en tu perfil"))
                    }
                }
            }
            list
        }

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

        val primaryAreas = parseAreas("primaryAreas", "high").ifEmpty {
            profile.mainAreas.map { SearchAreaItem(it, "high", "Coincidencia directa con tu perfil") }
        }
        val relatedAreas = parseAreas("relatedAreas", "medium").ifEmpty {
            profile.relatedAreas.map { SearchAreaItem(it, "medium", "Especialidad compatible") }
        }
        val exploratoryAreas = parseAreas("exploratoryAreas", "low").ifEmpty {
            profile.exploratoryAreas.map { SearchAreaItem(it, "low", "Oportunidad de exploración") }
        }

        val jobTitles = parseStringList("jobTitles").ifEmpty { profile.relatedJobTitles }
        val searchKeywords = parseStringList("searchKeywords").ifEmpty { profile.topSkills }
        val searchQueries = parseStringList("searchQueries").ifEmpty {
            jobTitles.map { "site:hiringroom.com $it" }
        }
        val recommendedSectors = parseStringList("recommendedSectors").ifEmpty {
            listOf("Tecnología & Software", "Sector Financiero & Banca", "Servicios Corporativos")
        }
        val remoteTerms = parseStringList("remoteSearchTerms").ifEmpty {
            listOf("remoto", "remote", "trabajo desde casa")
        }

        return HiringRoomSearchStrategy(
            professionalProfile = profSummary,
            primaryAreas = primaryAreas,
            relatedAreas = relatedAreas,
            exploratoryAreas = exploratoryAreas,
            jobTitles = jobTitles,
            searchKeywords = searchKeywords,
            searchQueries = searchQueries,
            recommendedSectors = recommendedSectors,
            remoteSearchTerms = remoteTerms
        )
    }

    private fun buildFallbackStrategy(profile: CandidateSearchProfile?): HiringRoomSearchStrategy {
        val profRole = profile?.primaryRole ?: "Perfil profesional"
        val topSkills = profile?.topSkills.orEmpty()
        val titles = profile?.relatedJobTitles.orEmpty().ifEmpty { listOf("Software Engineer", "Desarrollador de Software") }

        return HiringRoomSearchStrategy(
            professionalProfile = "Perfil profesional enfocado en $profRole con competencias en ${topSkills.joinToString(", ")}.",
            primaryAreas = profile?.mainAreas.orEmpty().map { SearchAreaItem(it, "high", "Coincidencia con tu perfil") }.ifEmpty {
                listOf(SearchAreaItem("Desarrollo de Software", "high", "Área principal"))
            },
            relatedAreas = profile?.relatedAreas.orEmpty().map { SearchAreaItem(it, "medium", "Área compatible") },
            exploratoryAreas = profile?.exploratoryAreas.orEmpty().map { SearchAreaItem(it, "low", "Área exploratoria") },
            jobTitles = titles,
            searchKeywords = topSkills,
            searchQueries = titles.map { "site:hiringroom.com $it" },
            recommendedSectors = listOf("Tecnología & Software", "Banca & Finanzas", "Retail"),
            remoteSearchTerms = listOf("remoto", "remote", "trabajo desde casa")
        )
    }

    private val discoveryPrefs = context.getSharedPreferences("hiringroom_discovery_state", Context.MODE_PRIVATE)

    private fun loadSavedCompletedQueries(): Set<String> {
        return discoveryPrefs.getStringSet("completed_queries", emptySet()).orEmpty()
    }

    private fun loadSavedDiscoveredCompanies(): List<HiringRoomCompany> {
        val jsonStr = discoveryPrefs.getString("discovered_companies_json", null) ?: return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(jsonStr)
            val list = mutableListOf<HiringRoomCompany>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    HiringRoomCompany(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        sector = obj.getString("sector"),
                        logoUrl = obj.optString("logoUrl", ""),
                        hiringRoomUrl = obj.getString("hiringRoomUrl"),
                        vacanciesCount = obj.optInt("vacanciesCount", 0),
                        isDefaultSubscribed = obj.optBoolean("isDefaultSubscribed", false)
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun saveDiscoveryState(
        status: AiDiscoveryStatus,
        completedQueries: Set<String>,
        discovered: List<HiringRoomCompany>
    ) {
        val jsonArr = org.json.JSONArray()
        discovered.forEach { company ->
            val obj = org.json.JSONObject().apply {
                put("id", company.id)
                put("name", company.name)
                put("sector", company.sector)
                put("logoUrl", company.logoUrl)
                put("hiringRoomUrl", company.hiringRoomUrl)
                put("vacanciesCount", company.vacanciesCount)
                put("isDefaultSubscribed", company.isDefaultSubscribed)
            }
            jsonArr.put(obj)
        }

        discoveryPrefs.edit()
            .putString("discovery_status", status.name)
            .putStringSet("completed_queries", completedQueries)
            .putString("discovered_companies_json", jsonArr.toString())
            .apply()
    }

    private var discoveryJob: kotlinx.coroutines.Job? = null

    private fun buildInitialDiscoveryState(): RealTimeDiscoveryState {
        val savedStatusStr = discoveryPrefs.getString("discovery_status", AiDiscoveryStatus.PENDING.name)!!
        var status = runCatching { AiDiscoveryStatus.valueOf(savedStatusStr) }.getOrDefault(AiDiscoveryStatus.PENDING)
        val completed = loadSavedCompletedQueries()
        val discovered = loadSavedDiscoveredCompanies()

        if (completed.isEmpty() && status != AiDiscoveryStatus.COMPLETED) {
            status = AiDiscoveryStatus.PENDING
        }

        val strategy = when (val state = _aiStrategyState.value) {
            is AiStrategyState.Success -> state.strategy
            is AiStrategyState.Error -> state.fallbackStrategy
            else -> buildFallbackStrategy(candidateSearchProfile.value)
        }
        val totalQueries = strategy.searchQueries.ifEmpty { strategy.jobTitles.map { "site:hiringroom.com $it" } }.distinct().size
        val calcProgress = if (totalQueries > 0) (completed.size * 100 / totalQueries).coerceIn(0, 100) else 0

        return RealTimeDiscoveryState(
            status = status,
            progressPercentage = calcProgress,
            completedQueriesCount = completed.size,
            totalQueriesCount = totalQueries,
            discoveredCompanies = discovered,
            currentQuery = when (status) {
                AiDiscoveryStatus.COMPLETED -> "Búsqueda finalizada con éxito."
                AiDiscoveryStatus.PAUSED, AiDiscoveryStatus.CANCELLED -> "Búsqueda pausada. Presiona Continuar para reanudar."
                else -> ""
            }
        )
    }

    private val _realTimeDiscoveryState = MutableStateFlow(buildInitialDiscoveryState())
    val realTimeDiscoveryState: StateFlow<RealTimeDiscoveryState> = _realTimeDiscoveryState.asStateFlow()

    val countryFlagMap = mapOf(
        "Ecuador" to "🇪🇨 Ecuador",
        "Colombia" to "🇨🇴 Colombia",
        "Perú" to "🇵🇪 Perú",
        "México" to "🇲🇽 México",
        "Argentina" to "🇦🇷 Argentina",
        "Chile" to "🇨🇱 Chile",
        "España" to "🇪🇸 España",
        "Estados Unidos" to "🇺🇸 Estados Unidos",
        "Uruguay" to "🇺🇾 Uruguay",
        "Costa Rica" to "🇨🇷 Costa Rica",
        "Panamá" to "🇵🇦 Panamá",
        "Guatemala" to "🇬🇹 Guatemala",
        "República Dominicana" to "🇩🇴 República Dominicana",
        "Bolivia" to "🇧🇴 Bolivia",
        "Paraguay" to "🇵🇾 Paraguay",
        "Internacional" to "🌐 Internacional"
    )

    fun startRealDiscovery(isResumeMode: Boolean = false) {
        val country = _selectedCountry.value
        val isRemote = _includeRemote.value

        val queries = mutableListOf(
            "site:hiringroom.com $country",
            "site:hiringroom.com empresas $country",
            "site:hiringroom.com empleos $country",
            "site:hiringroom.com portal $country"
        )
        if (isRemote) {
            queries.add("site:hiringroom.com remoto")
            queries.add("site:hiringroom.com remote")
        }

        val completedQueries = if (isResumeMode) loadSavedCompletedQueries().toMutableSet() else mutableSetOf()
        val currentDiscovered = if (isResumeMode) loadSavedDiscoveredCompanies().toMutableList() else mutableListOf()
        val totalQueries = queries.size

        if (!isResumeMode) {
            discoveryPrefs.edit().remove("completed_queries").remove("discovered_companies_json").apply()
        }

        discoveryJob?.cancel()

        val currentLogs = mutableListOf<com.workora.app.data.remote.hiringroom.QueryDiagnosticLog>()

        discoveryJob = viewModelScope.launch {
            _realTimeDiscoveryState.value = _realTimeDiscoveryState.value.copy(
                status = AiDiscoveryStatus.RUNNING,
                totalQueriesCount = totalQueries,
                completedQueriesCount = completedQueries.size,
                progressPercentage = if (totalQueries > 0) (completedQueries.size * 100 / totalQueries).coerceIn(0, 100) else 0,
                discoveredCompanies = ArrayList(currentDiscovered),
                queryLogs = ArrayList(currentLogs),
                errorMessage = null
            )

            try {
                for ((index, query) in queries.withIndex()) {
                    if (!coroutineContext[kotlinx.coroutines.Job]!!.isActive) break

                    if (completedQueries.contains(query)) {
                        continue
                    }

                    val calcProgress = if (totalQueries > 0) (completedQueries.size * 100 / totalQueries).coerceIn(0, 100) else 0

                    _realTimeDiscoveryState.value = _realTimeDiscoveryState.value.copy(
                        currentQuery = "Consultando empresas en $country: $query",
                        completedQueriesCount = completedQueries.size,
                        progressPercentage = calcProgress
                    )

                    val (discoveredFromQuery, log) = withContext(Dispatchers.IO) {
                        runCatching {
                            HiringRoomWebSearch.discoverPortalsWithLog(query, index + 1)
                        }.getOrDefault(Pair(emptyList(), com.workora.app.data.remote.hiringroom.QueryDiagnosticLog(queryIndex = index + 1, webQuery = query, rejectionReason = "Excepción durante la consulta")))
                    }

                    currentLogs.add(log)

                    for (comp in discoveredFromQuery) {
                        val isAlreadyFound = currentDiscovered.any { it.id == comp.id }
                        if (!isAlreadyFound) {
                            currentDiscovered.add(comp)
                        }
                    }

                    completedQueries.add(query)
                    saveDiscoveryState(AiDiscoveryStatus.RUNNING, completedQueries, currentDiscovered)

                    val loopProgress = if (totalQueries > 0) (completedQueries.size * 100 / totalQueries).coerceIn(0, 100) else 0

                    _realTimeDiscoveryState.value = _realTimeDiscoveryState.value.copy(
                        completedQueriesCount = completedQueries.size,
                        progressPercentage = loopProgress,
                        discoveredCompanies = ArrayList(currentDiscovered),
                        queryLogs = ArrayList(currentLogs)
                    )

                    delay(250)
                }

                val finalStatus = if (completedQueries.size >= totalQueries) AiDiscoveryStatus.COMPLETED else AiDiscoveryStatus.PAUSED
                val finalProgress = if (totalQueries > 0) (completedQueries.size * 100 / totalQueries).coerceIn(0, 100) else 0
                saveDiscoveryState(finalStatus, completedQueries, currentDiscovered)

                _realTimeDiscoveryState.value = _realTimeDiscoveryState.value.copy(
                    status = finalStatus,
                    completedQueriesCount = completedQueries.size,
                    progressPercentage = finalProgress,
                    currentQuery = if (finalStatus == AiDiscoveryStatus.COMPLETED) "Búsqueda finalizada con éxito." else "Búsqueda pausada. Presiona Continuar para reanudar.",
                    discoveredCompanies = ArrayList(currentDiscovered),
                    queryLogs = ArrayList(currentLogs)
                )
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) {
                    val calcProgress = if (totalQueries > 0) (completedQueries.size * 100 / totalQueries).coerceIn(0, 100) else 0
                    saveDiscoveryState(AiDiscoveryStatus.CANCELLED, completedQueries, currentDiscovered)
                    _realTimeDiscoveryState.value = _realTimeDiscoveryState.value.copy(
                        status = AiDiscoveryStatus.CANCELLED,
                        progressPercentage = calcProgress,
                        currentQuery = "Búsqueda cancelada por el usuario. Resultados conservados.",
                        discoveredCompanies = ArrayList(currentDiscovered)
                    )
                    throw e
                } else {
                    val calcProgress = if (totalQueries > 0) (completedQueries.size * 100 / totalQueries).coerceIn(0, 100) else 0
                    saveDiscoveryState(AiDiscoveryStatus.ERROR, completedQueries, currentDiscovered)
                    _realTimeDiscoveryState.value = _realTimeDiscoveryState.value.copy(
                        status = AiDiscoveryStatus.ERROR,
                        progressPercentage = calcProgress,
                        errorMessage = "Ocurrió un inconveniente durante la búsqueda: ${e.message}",
                        discoveredCompanies = ArrayList(currentDiscovered)
                    )
                }
            }
        }
    }

    fun cancelRealDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        val current = _realTimeDiscoveryState.value
        val completedQueries = loadSavedCompletedQueries()
        val calcProgress = if (current.totalQueriesCount > 0) (completedQueries.size * 100 / current.totalQueriesCount).coerceIn(0, 100) else 0
        saveDiscoveryState(AiDiscoveryStatus.CANCELLED, completedQueries, current.discoveredCompanies)
        _realTimeDiscoveryState.value = current.copy(
            status = AiDiscoveryStatus.CANCELLED,
            progressPercentage = calcProgress,
            completedQueriesCount = completedQueries.size,
            currentQuery = "Búsqueda pausada. Presiona Continuar para reanudar."
        )
    }

    fun resumeRealDiscovery() {
        startRealDiscovery(isResumeMode = true)
    }

    sealed interface CompanySearchState {
        data object Idle : CompanySearchState
        data object Searching : CompanySearchState
        data class Found(val company: HiringRoomCompany) : CompanySearchState
        data class Candidate(val company: HiringRoomCompany, val message: String) : CompanySearchState
        data class NotFound(val message: String) : CompanySearchState
        data class ConnectionError(val message: String) : CompanySearchState
        data class SearchError(val message: String) : CompanySearchState
    }

    private val customCompanyPrefs = context.getSharedPreferences("hiringroom_companies", Context.MODE_PRIVATE)
    private fun loadCustomCompanies(): List<HiringRoomCompany> = customCompanyPrefs.getStringSet("companies", emptySet()).orEmpty().mapNotNull { row ->
        val parts = row.split("|", limit = 3)
        if (parts.size != 3) null else HiringRoomCompany(parts[0], parts[1], "Empresa verificada en Hiring Room", "", parts[2], 0, false)
    }
    private val _customCompanies = MutableStateFlow(loadCustomCompanies())
    val customCompanies: StateFlow<List<HiringRoomCompany>> = _customCompanies.asStateFlow()
    private val _companySearchState = MutableStateFlow<CompanySearchState>(CompanySearchState.Idle)
    val companySearchState: StateFlow<CompanySearchState> = _companySearchState.asStateFlow()

    fun searchCompany(name: String) {
        val query = name.trim()
        if (query.isBlank()) { _companySearchState.value = CompanySearchState.NotFound("Escribe el nombre de una empresa para buscar."); return }
        val normalizedQuery = normalizeCompanyName(query)
        val cachedCompany = (HiringRoomCompanySource.verifiedCompanies + _customCompanies.value)
            .firstOrNull { company ->
                val storedName = normalizeCompanyName(company.name)
                normalizedQuery == normalizeCompanyName(company.id) ||
                    normalizedQuery == storedName ||
                    (normalizedQuery.length >= 4 && storedName.length >= 4 &&
                        (storedName.contains(normalizedQuery) || normalizedQuery.contains(storedName)))
            }
        if (cachedCompany != null) {
            _companySearchState.value = CompanySearchState.Found(cachedCompany)
            return
        }
        viewModelScope.launch {
            _companySearchState.value = CompanySearchState.Searching
            try {
                val found = withContext(Dispatchers.IO) { HiringRoomWebSearch.search(query) }
                if (found == null) {
                    _companySearchState.value = CompanySearchState.NotFound("No se encontró evidencia suficiente de un portal de empleos de Hiring Room para '$query'.")
                } else if (!found.verified) {
                    _companySearchState.value = CompanySearchState.Candidate(found.company, found.message)
                } else {
                    saveVerifiedCompany(found.company)
                }
            } catch (e: Exception) {
                _companySearchState.value = if (e is java.io.IOException) {
                    CompanySearchState.ConnectionError("No se pudo conectar con el servicio de búsqueda. La empresa no se marca como inexistente; inténtalo nuevamente.")
                } else {
                    CompanySearchState.SearchError("La búsqueda no pudo procesarse: ${e.message ?: "error inesperado"}")
                }
            }
        }
    }

    fun clearCompanySearch() { _companySearchState.value = CompanySearchState.Idle }

    fun formatPublicHiringRoomUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return rawUrl

        val uri = runCatching { java.net.URL(trimmed) }.getOrNull() ?: return trimmed
        val host = uri.host.lowercase()
        val path = uri.path.orEmpty()

        if (host == "app.hiringroom.com" || path.contains("login") || path.contains("admin")) {
            val querySlug = uri.query?.let { q ->
                Regex("(?i)company=([^&]+)").find(q)?.groupValues?.get(1)
            }
            if (!querySlug.isNullOrBlank()) {
                return "https://$querySlug.hiringroom.com/jobs"
            }
        }

        if (host.endsWith(".hiringroom.com")) {
            val cleanHost = if (host.startsWith("app.")) host.removePrefix("app.") else host
            val cleanPath = when {
                path.isEmpty() || path == "/" -> "/jobs"
                path.contains("get_vacancy", ignoreCase = true) -> path
                !path.startsWith("/jobs") -> "/jobs"
                else -> path
            }
            return "https://$cleanHost$cleanPath"
        }

        return trimmed
    }

    fun confirmCandidatePortal(company: HiringRoomCompany) {
        saveVerifiedCompany(company)
    }

    fun saveVerifiedCompany(company: HiringRoomCompany) {
        val formattedCompany = company.copy(
            hiringRoomUrl = formatPublicHiringRoomUrl(company.hiringRoomUrl)
        )
        val updated = (_customCompanies.value.filterNot { it.id == formattedCompany.id } + formattedCompany)
        _customCompanies.value = updated
        customCompanyPrefs.edit().putStringSet("companies", updated.map { "${it.id}|${it.name}|${it.hiringRoomUrl}" }.toSet()).apply()
        _companySearchState.value = CompanySearchState.Found(formattedCompany)
    }

    fun subscribeCompany(company: HiringRoomCompany) {
        saveVerifiedCompany(company)
        val current = _subscribedCompanyIds.value.toMutableSet()
        if (!current.contains(company.id)) {
            current.add(company.id)
            _subscribedCompanyIds.value = current
            saveSubscribedCompanies(current)
        }
    }

    fun unsubscribeCompany(companyId: String) {
        val current = _subscribedCompanyIds.value.toMutableSet()
        if (current.contains(companyId)) {
            current.remove(companyId)
            _subscribedCompanyIds.value = current
            saveSubscribedCompanies(current)
        }
    }

    private fun normalizeCompanyName(value: String): String =
        java.text.Normalizer.normalize(value.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("(?i)\\b(s\\.?a\\.?s?\\.?|s\\.? de r\\.?l\\.? de c\\.?v\\.?|s\\.? de r\\.?l\\.?|sociedad de responsabilidad limitada(?: de capital variable)?|compania limitada|cia\\.? ltda\\.?|ltda\\.?|incorporated|inc\\.?)\\b"), " ")
            .filter { it.isLetterOrDigit() }

    private val prefs = context.getSharedPreferences("hiringroom_subscriptions", Context.MODE_PRIVATE)

    private fun loadSubscribedCompanies(): Set<String> {
        val saved = prefs.getStringSet("subscribed_company_ids", null)
        return saved ?: HiringRoomCompanySource.verifiedCompanies.map { it.id }.toSet()
    }

    private fun saveSubscribedCompanies(set: Set<String>) {
        prefs.edit().putStringSet("subscribed_company_ids", set).apply()
    }

    private val _searchStatus = MutableStateFlow<SearchStatus>(SearchStatus.Idle)
    val searchStatus: StateFlow<SearchStatus> = _searchStatus.asStateFlow()

    private val _isSearchExecuted = MutableStateFlow(false)
    val isSearchExecuted: StateFlow<Boolean> = _isSearchExecuted.asStateFlow()

    private val _selectedSort = MutableStateFlow("Mayor compatibilidad")
    val selectedSort: StateFlow<String> = _selectedSort.asStateFlow()

    private val _selectedDaysFilter = MutableStateFlow(0) // 0 = Todas, 1 = 1 día, 3 = 3 días, 7 = 7 días, 14 = 14 días
    val selectedDaysFilter: StateFlow<Int> = _selectedDaysFilter.asStateFlow()

    private val _subscribedCompanyIds = MutableStateFlow<Set<String>>(loadSubscribedCompanies())
    val subscribedCompanyIds: StateFlow<Set<String>> = _subscribedCompanyIds.asStateFlow()

    val discoveredCompanies: StateFlow<List<DiscoveredCompanyRecommendation>> = combine(
        profileRepository.getProfile(),
        _subscribedCompanyIds,
        _customCompanies
    ) { profile, subscribedIds, custom ->
        val cvText = profile?.summary.orEmpty().lowercase()
        val allCatalog = (HiringRoomCompanySource.verifiedCompanies + custom).distinctBy { it.id }

        allCatalog.map { company ->
            val skills = mutableListOf<String>()
            val nameLower = company.name.lowercase()

            if (cvText.contains("c#") || cvText.contains(".net") || cvText.contains("backend") || cvText.contains("sistemas")) {
                skills.add("C# / .NET")
            }
            if (cvText.contains("sql") || cvText.contains("stored procedures") || cvText.contains("datos")) {
                skills.add("SQL Server & Data")
            }
            if (cvText.contains("produbanco") || cvText.contains("pichincha") || cvText.contains("financiero") || cvText.contains("banco") || cvText.contains("favorita")) {
                if (nameLower.contains("produbanco") || nameLower.contains("pichincha") || nameLower.contains("banco") || nameLower.contains("farmaenlace") || nameLower.contains("favorita")) {
                    skills.add("Sector Financiero / Retail")
                }
            }

            val reason = when {
                skills.isNotEmpty() -> "Coincidencia con tu perfil de CV: ${skills.joinToString(", ")}"
                else -> "Empresa con portal verificado de empleo en Hiring Room"
            }

            DiscoveredCompanyRecommendation(
                company = company,
                matchReason = reason,
                matchingSkills = skills,
                isSubscribed = company.id in subscribedIds
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val subscribedCompanyCatalog = combine(_subscribedCompanyIds, _customCompanies) { ids, custom ->
        (HiringRoomCompanySource.verifiedCompanies + custom).distinctBy { it.id }.filter { it.id in ids }
    }

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedJobForDetail = MutableStateFlow<HiringRoomJobEntity?>(null)
    val selectedJobForDetail: StateFlow<HiringRoomJobEntity?> = _selectedJobForDetail.asStateFlow()

    val stats: StateFlow<HiringRoomStats> = repository.getActiveJobs()
        .map { jobs ->
            if (jobs.isEmpty()) {
                HiringRoomStats()
            } else {
                HiringRoomStats(
                    totalAnalyzed = jobs.size,
                    recommendedCount = jobs.count { it.matchScore >= 75 },
                    highMatchCount = jobs.count { it.matchScore >= 85 },
                    companiesCount = jobs.map { it.companyName }.distinct().size
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HiringRoomStats())

    val rawJobs: StateFlow<List<HiringRoomJobEntity>> = repository.getActiveJobs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredJobs: StateFlow<List<HiringRoomJobEntity>> = combine(
        rawJobs,
        _selectedSort,
        _searchQuery,
        _isSearchExecuted,
        subscribedCompanyCatalog
    ) { jobs, sort, query, isSearchedActive, subscribedCompanies ->
        if (!isSearchedActive) {
            emptyList()
        } else {
            val daysLimit = _selectedDaysFilter.value
            val isRemoteEnabled = _includeRemote.value

            var list = jobs.filter { job ->
                val jobCompany = normalizeCompanyName(job.companyName)
                jobCompany.isNotBlank() && subscribedCompanies.any { company ->
                    val companyName = normalizeCompanyName(company.name)
                    jobCompany == companyName || jobCompany.contains(companyName) || companyName.contains(jobCompany)
                }
            }

            if (!isRemoteEnabled) {
                list = list.filter { job ->
                    job.category == "NACIONAL" || job.category == "INDETERMINADO" || !job.workMode.equals("REMOTO", ignoreCase = true)
                }
            }

            // Apply days ago filter
            if (daysLimit > 0) {
                list = list.filter { it.daysAgo <= daysLimit }
            }

            // Apply search query
            if (query.isNotBlank()) {
                val q = query.trim().lowercase()
                list = list.filter {
                    it.title.lowercase().contains(q) ||
                    it.companyName.lowercase().contains(q) ||
                    it.location.lowercase().contains(q) ||
                    it.description.lowercase().contains(q) ||
                    it.requirements.lowercase().contains(q)
                }
            }

            // Apply sorting
            val sortedList = when (sort) {
                "Mayor compatibilidad" -> list.sortedByDescending { it.matchScore }
                "Más recientes" -> list.sortedBy { it.daysAgo }
                "Empresa" -> list.sortedBy { it.companyName }
                else -> list.sortedByDescending { it.matchScore }
            }
            Log.d("WORKORA_PIPELINE_TRACE", "[STAGE 5. VIEWMODEL] Room rawJobs size: ${jobs.size}, isSearchedActive: $isSearchedActive, Subscribed companies in catalog: ${subscribedCompanies.map { it.name }}")
            Log.d("WORKORA_PIPELINE_TRACE", "[STAGE 5. VIEWMODEL] Jobs matching subscribed companies: ${list.size}, Final filteredJobs size: ${sortedList.size}")
            sortedList
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun startSearch() {
        val selectedCountryVal = _selectedCountry.value
        val isRemoteEnabledVal = _includeRemote.value
        val companies = (HiringRoomCompanySource.verifiedCompanies + _customCompanies.value)
            .distinctBy { it.id }
            .filter { it.id in _subscribedCompanyIds.value }

        Log.d("WORKORA_SEARCH_SOURCE_AUDIT", "========================================")
        Log.d("WORKORA_SEARCH_SOURCE_AUDIT", "País Seleccionado: $selectedCountryVal")
        Log.d("WORKORA_SEARCH_SOURCE_AUDIT", "Incluir Remoto: $isRemoteEnabledVal")
        Log.d("WORKORA_SEARCH_SOURCE_AUDIT", "Empresas Consultadas (${companies.size}): ${companies.map { "${it.name} (${it.hiringRoomUrl})" }}")
        Log.d("WORKORA_SEARCH_SOURCE_AUDIT", "========================================")

        viewModelScope.launch {
            try {
                _searchStatus.value = SearchStatus.Searching("🔎 Analizando fuentes de empresas suscritas...", 0.15f)
                delay(600)

                val subscribedCount = _subscribedCompanyIds.value.size
                _searchStatus.value = SearchStatus.Searching("🏢 Extrayendo vacantes de $subscribedCount empresas suscritas...", 0.45f)
                delay(700)

                val userProfile = profileRepository.getProfile().firstOrNull()
                _searchStatus.value = SearchStatus.Searching("🧠 Evaluando compatibilidad con palabras clave del CV...", 0.80f)
                delay(600)

                val results = repository.performSearch(userProfile?.summary, companies, selectedCountryVal)
                _isSearchExecuted.value = true
                _searchStatus.value = SearchStatus.Searching("📊 Organizando resultados por coincidencia...", 0.95f)
                delay(400)

                val count = results.size
                Log.d("WORKORA_SEARCH_SOURCE_AUDIT", "Resultados Totales en Room DB para $selectedCountryVal: $count")
                _searchStatus.value = SearchStatus.Completed(
                    if (count == 0) "No hay vacantes disponibles en tus empresas suscritas para el país $selectedCountryVal."
                    else "¡Búsqueda finalizada! Se encontraron $count vacantes para tus empresas suscritas."
                )
            } catch (e: Exception) {
                Log.e("WORKORA_SEARCH_SOURCE_AUDIT", "Error durante la búsqueda: ${e.message}", e)
                _searchStatus.value = SearchStatus.Error("Error durante la búsqueda: ${e.message}")
            }
        }
    }

    fun setSort(sort: String) {
        _selectedSort.value = sort
    }

    fun setDaysFilter(days: Int) {
        _selectedDaysFilter.value = days
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun toggleCompanySubscription(companyId: String) {
        val current = _subscribedCompanyIds.value.toMutableSet()
        if (current.contains(companyId)) {
            current.remove(companyId)
        } else {
            current.add(companyId)
        }
        _subscribedCompanyIds.value = current
        saveSubscribedCompanies(current)
    }

    fun openJobDetail(job: HiringRoomJobEntity) {
        _selectedJobForDetail.value = job
    }

    fun closeJobDetail() {
        _selectedJobForDetail.value = null
    }

    fun toggleFavorite(job: HiringRoomJobEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(job.id, !job.isFavorite)
        }
    }

    fun dismissJob(job: HiringRoomJobEntity) {
        viewModelScope.launch {
            repository.toggleDismissed(job.id, true)
            if (_selectedJobForDetail.value?.id == job.id) {
                _selectedJobForDetail.value = null
            }
        }
    }
}
