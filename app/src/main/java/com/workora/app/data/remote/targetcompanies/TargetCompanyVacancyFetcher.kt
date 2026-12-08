package com.workora.app.data.remote.targetcompanies

import android.util.Log
import com.workora.app.core.utils.HtmlTextDecoder
import com.workora.app.domain.model.TargetCompany
import com.workora.app.domain.model.TargetCompanyVacancy
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

object TargetCompanyVacancyFetcher {
    private const val TAG = "WORKORA_TARGET_VACANCIES_TRACE"
    private const val MAX_VACANCIES = 20

    data class FetchResult(
        val company: TargetCompany,
        val httpCode: Int,
        val responseTimeMs: Long,
        val bodySizeChars: Int,
        val vacancies: List<TargetCompanyVacancy>,
        val errorMessage: String? = null,
        val isJsRenderedOrProtected: Boolean = false
    )

    fun fetchVacancies(company: TargetCompany): FetchResult {
        val startTime = System.currentTimeMillis()
        var httpCode = 0
        var bodyText = ""

        runCatching {
            Log.d(TAG, "========================================")
            Log.d(TAG, "Consultando portal de empresa objetivo: '${company.name}' | URL: '${company.jobPortalUrl}'")
        }

        try {
            val connection = (URL(company.jobPortalUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 7000
                readTimeout = 7000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
                setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                setRequestProperty("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
            }

            httpCode = connection.responseCode
            val stream = if (httpCode in 200..399) connection.inputStream else connection.errorStream
            bodyText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            connection.disconnect()
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - startTime
            runCatching {
                Log.e(TAG, "Error HTTP al consultar '${company.name}': ${e.javaClass.simpleName} - ${e.message}")
            }
            return FetchResult(
                company = company,
                httpCode = 0,
                responseTimeMs = elapsed,
                bodySizeChars = 0,
                vacancies = emptyList(),
                errorMessage = "No se pudo conectar con el portal web (${e.javaClass.simpleName}: ${e.message ?: "timeout / sin conexión"})."
            )
        }

        val elapsed = System.currentTimeMillis() - startTime
        runCatching {
            Log.d(TAG, "Respuesta HTTP $httpCode | $elapsed ms | ${bodyText.length} bytes")
        }

        if (httpCode !in 200..399 || bodyText.isBlank()) {
            return FetchResult(
                company = company,
                httpCode = httpCode,
                responseTimeMs = elapsed,
                bodySizeChars = bodyText.length,
                vacancies = emptyList(),
                errorMessage = "El servidor web devolvió el código de estado HTTP $httpCode."
            )
        }

        // Check if page requires JavaScript rendering (e.g. Single Page Apps / React / Angular without SSR)
        val isJsApp = bodyText.contains("noscript", ignoreCase = true) ||
                bodyText.contains("enable javascript", ignoreCase = true) ||
                (bodyText.contains("<div id=\"root\"></div>") || bodyText.contains("<div id=\"app\"></div>")) && !bodyText.contains("<a ", ignoreCase = true)

        val vacancies = parseVacanciesFromHtml(company, bodyText)
        runCatching {
            Log.d(TAG, "Vacantes reales extraídas para '${company.name}': ${vacancies.size}")
            Log.d(TAG, "========================================")
        }

        return FetchResult(
            company = company,
            httpCode = httpCode,
            responseTimeMs = elapsed,
            bodySizeChars = bodyText.length,
            vacancies = vacancies,
            isJsRenderedOrProtected = isJsApp && vacancies.isEmpty()
        )
    }

    private fun parseVacanciesFromHtml(company: TargetCompany, html: String): List<TargetCompanyVacancy> {
        val baseUrl = runCatching { URL(company.jobPortalUrl) }.getOrNull()
        val foundVacancies = mutableListOf<TargetCompanyVacancy>()

        // 1. JSON-LD JobPosting Extraction
        val jsonLdRegex = Regex("(?is)<script\\b[^>]*type=[\"']application/ld\\+json[\"'][^>]*>(.*?)</script>")
        jsonLdRegex.findAll(html).forEach { match ->
            val jsonContent = match.groupValues[1]
            if (jsonContent.contains("JobPosting", ignoreCase = true)) {
                val title = Regex("(?i)\"title\"\\s*:\\s*\"([^\"]+)\"").find(jsonContent)?.groupValues?.get(1)
                val url = Regex("(?i)\"url\"\\s*:\\s*\"([^\"]+)\"").find(jsonContent)?.groupValues?.get(1)
                    ?: company.jobPortalUrl
                val loc = Regex("(?i)\"addressLocality\"\\s*:\\s*\"([^\"]+)\"").find(jsonContent)?.groupValues?.get(1)
                    ?: "Ubicación no especificada"

                if (!title.isNullOrBlank()) {
                    val cleanTitle = HtmlTextDecoder.decode(title).trim()
                    val absUrl = baseUrl?.let { runCatching { URL(it, url).toString() }.getOrNull() } ?: url
                    val id = absUrl.substringAfterLast('/').takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()

                    foundVacancies.add(
                        TargetCompanyVacancy(
                            id = id,
                            companyId = company.id,
                            companyName = company.name,
                            title = cleanTitle,
                            location = loc,
                            applyUrl = absUrl
                        )
                    )
                }
            }
        }

        // 2. HTML Anchor Link Parser with Job Pattern Matching
        val anchorRegex = Regex("(?is)<a\\b[^>]*href\\s*=\\s*['\"]([^'\"]+)['\"][^>]*>(.*?)</a>")
        val jobPathKeywords = listOf("/job/", "/vacancy/", "/vacante/", "/search/job/", "/o/", "/v/", "/empleo/", "/careers/", "/detail/", "/p/", "get_vacancy")
        val jobTitleRoleKeywords = listOf("analista", "desarrollador", "developer", "especialista", "ingeniero", "engineer", "jefe", "asistente", "consultor", "gerente", "coordinador", "ejecutivo", "técnico", "tecnico", "líder", "lider", "pasante", "supervisor")

        anchorRegex.findAll(html).forEach { match ->
            val rawHref = HtmlTextDecoder.decode(match.groupValues[1]).replace("\\/", "/")
            val rawAnchorText = HtmlTextDecoder.decode(
                match.groupValues[2]
                    .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
                    .replace(Regex("<[^>]+>"), " ")
            ).replace(Regex("\\s+"), " ").trim()

            val isJobUrlPattern = jobPathKeywords.any { rawHref.contains(it, ignoreCase = true) }
            val isJobTitleText = rawAnchorText.length in 5..80 && jobTitleRoleKeywords.any { rawAnchorText.contains(it, ignoreCase = true) }

            if ((isJobUrlPattern || isJobTitleText) && rawAnchorText.isNotBlank() && !rawHref.startsWith("#") && !rawHref.startsWith("javascript:")) {
                val absoluteUrl = if (baseUrl != null) {
                    runCatching { URL(baseUrl, rawHref).toString() }.getOrDefault(rawHref)
                } else rawHref

                val id = absoluteUrl.substringAfterLast('/').substringBefore('?').takeIf { it.isNotBlank() && it.length > 2 }
                    ?: UUID.randomUUID().toString()

                val workMode = when {
                    rawAnchorText.contains("híbrido", true) || rawAnchorText.contains("hibrido", true) -> "Híbrido"
                    rawAnchorText.contains("remoto", true) || rawAnchorText.contains("remote", true) -> "Remoto"
                    rawAnchorText.contains("presencial", true) -> "Presencial"
                    else -> "No especificado"
                }

                val vacancy = TargetCompanyVacancy(
                    id = id,
                    companyId = company.id,
                    companyName = company.name,
                    title = rawAnchorText,
                    location = "Ver en el portal",
                    workMode = workMode,
                    applyUrl = absoluteUrl
                )

                if (foundVacancies.none { it.applyUrl == vacancy.applyUrl || (it.title.equals(vacancy.title, true) && it.companyId == company.id) }) {
                    foundVacancies.add(vacancy)
                }
            }
        }

        return foundVacancies.take(MAX_VACANCIES).map { vacancy ->
            if (vacancy.applyUrl.startsWith("http")) {
                val detailText = fetchVacancyDetailText(vacancy.applyUrl)
                if (detailText.isNotBlank()) {
                    vacancy.copy(description = detailText)
                } else {
                    vacancy.copy(description = "No se pudo obtener la descripción original.")
                }
            } else vacancy
        }
    }

    private fun fetchVacancyDetailText(applyUrl: String): String {
        return try {
            val connection = (URL(applyUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 4000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
                setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                setRequestProperty("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
            }
            val code = connection.responseCode
            val stream = if (code in 200..399) connection.inputStream else null
            val html = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            connection.disconnect()

            if (html.isNotBlank()) {
                val plainText = HtmlTextDecoder.decode(
                    html.replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
                        .replace(Regex("<[^>]+>"), " ")
                ).replace(Regex("\\s+"), " ").trim()
                plainText.take(12000)
            } else ""
        } catch (e: Exception) {
            ""
        }
    }
}
