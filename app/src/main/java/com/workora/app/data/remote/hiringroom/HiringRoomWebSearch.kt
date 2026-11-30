package com.workora.app.data.remote.hiringroom

import android.util.Log
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.net.URLDecoder

data class QueryDiagnosticLog(
    val queryIndex: Int = 1,
    val webQuery: String = "",
    val targetUrl: String = "",
    val httpCode: Int = 0,
    val responseTimeMs: Long = 0,
    val contentType: String = "",
    val bodySizeChars: Int = 0,
    val htmlSnippet: String = "",
    val extractedLinksCount: Int = 0,
    val portalCandidatesCount: Int = 0,
    val validPortalsCount: Int = 0,
    val finalSavedCount: Int = 0,
    val rejectionReason: String = "",
    val exceptionName: String? = null,
    val exceptionMessage: String? = null,
    val connectionEstablished: Boolean = false
)

/** Finds and checks public Hiring Room portals using evidence returned by DuckDuckGo. */
object HiringRoomWebSearch {
    private const val TAG = "WorkoraM33Diagnostic"

    data class Result(val company: HiringRoomCompany, val verified: Boolean, val message: String)
    private val LEGAL_SUFFIX_PATTERN = Regex(
        "(?i)\\b(s\\.?a\\.?s?\\.?|s\\.? de r\\.?l\\.? de c\\.?v\\.?|s\\.? de r\\.?l\\.?|" +
            "sociedad de responsabilidad limitada(?: de capital variable)?|compania limitada|cia\\.? ltda\\.?|ltda\\.?|" +
            "limited|incorporated|inc\\.?)\\b"
    )

    fun discoverPortalsWithLog(query: String, queryIndex: Int = 1): Pair<List<HiringRoomCompany>, QueryDiagnosticLog> {
        val cleanTerm = query.removePrefix("site:hiringroom.com").trim()
        if (cleanTerm.isBlank()) {
            return Pair(emptyList(), QueryDiagnosticLog(queryIndex = queryIndex, webQuery = query, rejectionReason = "Consulta vacía"))
        }

        val webQuery = if (query.contains("site:hiringroom.com")) query else "site:hiringroom.com $cleanTerm"
        val targetUrl = "https://lite.duckduckgo.com/lite/?q=${URLEncoder.encode(webQuery, "UTF-8")}"

        val startTime = System.currentTimeMillis()
        var resp = requestPage(targetUrl)
        var bodyText = resp.body

        if (bodyText.isBlank() || resp.httpCode == 202) {
            val postData = "q=${URLEncoder.encode(webQuery, "UTF-8")}"
            resp = requestPagePost("https://lite.duckduckgo.com/lite/", postData)
            bodyText = resp.body
        }
        val responseTimeMs = System.currentTimeMillis() - startTime

        val countHiringRoom = Regex("(?i)hiringroom\\.com").findAll(bodyText).count()
        val countUddg = Regex("(?i)uddg=").findAll(bodyText).count()
        val countResult = Regex("(?i)result").findAll(bodyText).count()
        val countHref = Regex("(?i)href=").findAll(bodyText).count()
        val countChallenge = Regex("(?i)challenge").findAll(bodyText).count()
        val countCaptcha = Regex("(?i)captcha").findAll(bodyText).count()

        val htmlPreview = bodyText.take(200).replace("\r", " ").replace("\n", " ")

        val rawExtractedLinks = extractLinks(bodyText)
        val analyzedCount = rawExtractedLinks.size

        var portalCandidates = 0
        var validPortalsCount = 0
        var discardedCount = 0
        val rejectionReasons = mutableListOf<String>()
        val foundCompanies = mutableListOf<HiringRoomCompany>()

        if (analyzedCount == 0) {
            val reason = when {
                resp.httpCode == 202 -> "HTTP 202: El buscador devolvió una página de confirmación/desafío POST sin hipervínculos."
                countCaptcha > 0 || countChallenge > 0 -> "Buscador bloqueó la solicitud por CAPTCHA/desafío anti-bot."
                bodyText.isBlank() -> "Respuesta HTTP con cuerpo completamente vacío."
                else -> "El HTML del buscador no contenía enlaces de resultados para 'site:hiringroom.com'."
            }
            rejectionReasons.add(reason)
        }

        for (link in rawExtractedLinks) {
            val url = runCatching { URL(link) }.getOrNull()
            if (url == null) {
                discardedCount++
                rejectionReasons.add("URL malformada: $link")
                continue
            }

            val host = url.host.lowercase()
            if (!host.endsWith(".hiringroom.com") || url.path.contains("get_vacancy", ignoreCase = true)) {
                discardedCount++
                rejectionReasons.add("URL no es subdominio de portal: $host")
                continue
            }

            portalCandidates++
            val hostSlug = host.removeSuffix(".hiringroom.com").filter { it.isLetterOrDigit() }
            if (hostSlug.isBlank() || hostSlug in setOf("jobs", "careers", "portal", "www", "app", "api")) {
                discardedCount++
                rejectionReasons.add("Slug reservado o inválido: $hostSlug")
                continue
            }

            validPortalsCount++
            val companyNameFormatted = formatCompanyNameFromSlug(hostSlug)
            val hiringRoomUrl = "https://$host/jobs"

            val company = HiringRoomCompany(
                id = hostSlug,
                name = companyNameFormatted,
                sector = "Empresa verificada en Hiring Room",
                logoUrl = "",
                hiringRoomUrl = hiringRoomUrl,
                vacanciesCount = 0,
                isDefaultSubscribed = false
            )

            if (foundCompanies.none { it.id == company.id }) {
                foundCompanies.add(company)
            }
        }

        val savedCount = foundCompanies.size
        val mainRejectionReason = when {
            resp.exceptionName != null -> "Excepción en red (${resp.exceptionName}): ${resp.exceptionMessage}"
            analyzedCount == 0 -> "El HTML recibido no contenía hipervínculos de resultados web."
            else -> rejectionReasons.distinct().firstOrNull() ?: "ninguno"
        }

        val log = QueryDiagnosticLog(
            queryIndex = queryIndex,
            webQuery = webQuery,
            targetUrl = targetUrl,
            httpCode = resp.httpCode,
            responseTimeMs = responseTimeMs,
            contentType = resp.contentType,
            bodySizeChars = bodyText.length,
            htmlSnippet = htmlPreview,
            extractedLinksCount = analyzedCount,
            portalCandidatesCount = portalCandidates,
            validPortalsCount = validPortalsCount,
            finalSavedCount = savedCount,
            rejectionReason = mainRejectionReason,
            exceptionName = resp.exceptionName,
            exceptionMessage = resp.exceptionMessage,
            connectionEstablished = resp.connectionEstablished
        )

        Log.d("WORKORA_DISCOVERY_AUDIT", "========================================")
        Log.d("WORKORA_DISCOVERY_AUDIT", "Consulta [$queryIndex]: $webQuery")
        Log.d("WORKORA_DISCOVERY_AUDIT", "HTTP Status: ${resp.httpCode} | Bytes: ${bodyText.length}")
        Log.d("WORKORA_DISCOVERY_AUDIT", "Resultados extraídos: $analyzedCount | Empresas guardadas: $savedCount")
        Log.d("WORKORA_DISCOVERY_AUDIT", "Motivo: $mainRejectionReason")
        Log.d("WORKORA_DISCOVERY_AUDIT", "========================================")

        return Pair(foundCompanies, log)
    }

    fun discoverPortals(query: String): List<HiringRoomCompany> {
        return discoverPortalsWithLog(query, 1).first
    }

    private fun formatCompanyNameFromSlug(slug: String): String {
        val verifiedMatch = HiringRoomCompanySource.verifiedCompanies.firstOrNull {
            it.id.equals(slug, ignoreCase = true) || it.hiringRoomUrl.contains(slug, ignoreCase = true)
        }
        if (verifiedMatch != null) return verifiedMatch.name

        return when (slug.lowercase()) {
            "produbanco" -> "Produbanco"
            "farmaenlace" -> "Farmaenlace"
            "favorita" -> "Corporación Favorita"
            "deati" -> "Deati Software"
            "bancopichincha", "pichincha" -> "Banco Pichincha"
            "uqaidev", "uqai" -> "UQAI"
            "bancobolivariano", "bolivariano" -> "Banco Bolivariano"
            "multicines" -> "Multicines"
            "lafabril" -> "La Fabril"
            "globant" -> "Globant"
            "despegar" -> "Despegar"
            "mercadolibre" -> "Mercado Libre"
            "uala" -> "Ualá"
            "bancogalicia", "galicia" -> "Banco Galicia"
            "santander" -> "Banco Santander"
            "bancocolombia" -> "Bancolombia"
            "nutresa" -> "Grupo Nutresa"
            "interbank" -> "Interbank"
            "alicorp" -> "Alicorp"
            else -> slug.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
    }

    fun search(companyName: String): Result? {
        val normalized = normalize(companyName)
        require(normalized.length >= 2) { "Escribe un nombre de empresa válido." }
        val legalNameStripped = removeLegalSuffixes(companyName)
        val variants = listOf(companyName.trim(), legalNameStripped).distinct().filter { it.length >= 2 }
        val queries = variants.flatMap { variant ->
            listOf(
                "$variant Hiring Room careers portal employment",
                "$variant portal de empleo candidatos",
                "site:hiringroom.com \"$variant\""
            )
        }.distinct().take(6)
        var successfulSearches = 0
        val resultPages = queries.mapNotNull { query ->
            runCatching {
                request("https://html.duckduckgo.com/html/?q=${URLEncoder.encode(query, "UTF-8")}")
                    .also { successfulSearches++ }
            }.getOrNull()
        }
        if (successfulSearches == 0) throw IOException("No se pudo acceder al servicio de búsqueda web.")

        var links = resultPages.flatMap(::extractLinks).distinct().take(5)
        if (links.none { link ->
                val host = runCatching { URL(link).host.lowercase() }.getOrDefault("")
                nameSimilarity(normalized, host.removeSuffix(".hiringroom.com").filter(Char::isLetterOrDigit)) >= 0.65
            }) {
            val googlePages = queries.take(2).mapNotNull { query ->
                runCatching {
                    request("https://www.google.com/search?q=${URLEncoder.encode(query, "UTF-8")}")
                }.getOrNull()
            }
            links = (links + googlePages.flatMap(::extractLinks)).distinct().take(5)
        }
        var portalCandidateCount = 0
        var accessiblePortalCount = 0
        val ranked = links.mapNotNull { link ->
            val url = runCatching { URL(link) }.getOrNull() ?: return@mapNotNull null
            val host = url.host.lowercase()
            if (!host.endsWith(".hiringroom.com") ||
                url.path.contains("get_vacancy", ignoreCase = true)) return@mapNotNull null
            portalCandidateCount++
            val slug = host.removeSuffix(".hiringroom.com").filter(Char::isLetterOrDigit)
            val slugScore = nameSimilarity(normalized, slug)
            val response = runCatching { requestPage(url.toString()) }.getOrNull() ?: return@mapNotNull null
            accessiblePortalCount++
            val finalUrl = runCatching { URL(response.finalUrl) }.getOrNull() ?: return@mapNotNull null
            if (!finalUrl.host.endsWith(".hiringroom.com", ignoreCase = true)) return@mapNotNull null
            val page = response.body
            val pageText = normalize(page.replace(Regex("<[^>]*>"), " "))
            val bodyEvidence = pageText.contains(normalized)
            val hiringRoomEvidence = page.contains("hiringroom", ignoreCase = true) &&
                listOf("empleo", "vacante", "jobs", "candidato", "perfil", "preguntas frecuentes", "portal")
                    .any { page.contains(it, ignoreCase = true) }
            if (!hiringRoomEvidence) return@mapNotNull null
            Triple(response.finalUrl.substringBefore('?').trimEnd('/'), slugScore, bodyEvidence)
        }.filter { (_, slugScore, bodyEvidence) -> slugScore >= 0.90 || bodyEvidence }
            .sortedByDescending { (candidate, slugScore, bodyEvidence) -> slugScore + if (bodyEvidence) 0.5 else 0.0 }

        if (portalCandidateCount > 0 && accessiblePortalCount == 0) {
            throw IOException("Se encontraron enlaces a portales, pero no fue posible abrirlos.")
        }

        val best = ranked.firstOrNull() ?: return null
        val finalHost = URL(best.first).host.lowercase()
        val hostId = finalHost.removeSuffix(".hiringroom.com")
        val id = if (hostId in setOf("jobs", "careers", "portal")) {
            val pathId = URL(best.first).path.split('/').filter { it.isNotBlank() && it !in setOf("jobs", "careers", "portal") }
                .joinToString("_")
            if (pathId.isNotBlank()) "${hostId}_$pathId" else "${hostId}_${normalize(companyName)}"
        } else hostId
        val verified = best.third || best.second >= 0.98
        return Result(
            company = HiringRoomCompany(
                id = id,
                name = companyName.trim(),
                sector = "Empresa verificada en Hiring Room",
                logoUrl = "",
                hiringRoomUrl = best.first,
                vacanciesCount = 0,
                isDefaultSubscribed = false
            ),
            verified = verified,
            message = if (verified) {
                "Portal corporativo de Hiring Room accesible y relacionado con '$companyName'."
            } else {
                "Se encontró un portal accesible con nombre de dominio parecido, pero la identidad necesita validación manual."
            }
        )
    }

    private fun extractLinks(html: String): List<String> {
        val foundUrls = mutableListOf<String>()

        val directRegex = Regex("https?://[a-zA-Z0-9.-]+\\.hiringroom\\.com[^\"'\\s>]*")
        directRegex.findAll(html).forEach { match ->
            foundUrls.add(match.value)
        }

        val encodedRegex = Regex("(?:uddg|q)=([^&\"'\\s>]+)")
        encodedRegex.findAll(html).forEach { match ->
            val rawParam = match.groupValues[1]
            val decoded = runCatching { URLDecoder.decode(rawParam, "UTF-8") }.getOrDefault(rawParam)
            if (decoded.contains(".hiringroom.com")) {
                val directMatch = directRegex.find(decoded)?.value
                if (!directMatch.isNullOrBlank()) {
                    foundUrls.add(directMatch)
                }
            }
        }

        val hrefRegex = Regex("(?i)href\\s*=\\s*[\"']([^\"']+)[\"']")
        hrefRegex.findAll(html).forEach { match ->
            val hrefVal = match.groupValues[1]
            val decodedHref = runCatching { URLDecoder.decode(hrefVal, "UTF-8") }.getOrDefault(hrefVal)
            val candidateUrl = when {
                decodedHref.contains("uddg=") -> Regex("[?&]uddg=([^&]+)").find(decodedHref)?.groupValues?.get(1)
                decodedHref.contains("/url?q=") || decodedHref.contains("q=") -> Regex("[?&]q=([^&]+)").find(decodedHref)?.groupValues?.get(1)
                else -> decodedHref
            }?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) } ?: decodedHref

            if (candidateUrl.contains(".hiringroom.com")) {
                val matchUrl = directRegex.find(candidateUrl)?.value ?: if (candidateUrl.startsWith("http")) candidateUrl else null
                if (!matchUrl.isNullOrBlank()) {
                    foundUrls.add(matchUrl)
                }
            }
        }

        return foundUrls.map { url ->
            url.replace("&amp;", "&").substringBefore("?").trimEnd('/')
        }.filter { url ->
            val host = runCatching { URL(url).host.lowercase() }.getOrDefault("")
            host.endsWith(".hiringroom.com") && !host.startsWith("app.") && !host.startsWith("www.") && !host.startsWith("api.")
        }.distinct()
    }

    private fun nameSimilarity(name: String, evidence: String): Double {
        if (name.isBlank() || evidence.isBlank()) return 0.0
        if (evidence.contains(name) || name.contains(evidence)) return 1.0
        val longest = maxOf(name.length, evidence.length)
        if (longest == 0) return 0.0
        val previous = IntArray(evidence.length + 1) { it }
        for (i in name.indices) {
            var diagonal = previous[0]
            previous[0] = i + 1
            for (j in evidence.indices) {
                val above = previous[j + 1]
                previous[j + 1] = minOf(previous[j + 1] + 1, previous[j] + 1, diagonal + if (name[i] == evidence[j]) 0 else 1)
                diagonal = above
            }
        }
        return 1.0 - previous[evidence.length].toDouble() / longest
    }

    private fun normalize(value: String): String = java.text.Normalizer.normalize(value.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .filter(Char::isLetterOrDigit)

    private fun removeLegalSuffixes(value: String): String =
        java.text.Normalizer.normalize(value.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(LEGAL_SUFFIX_PATTERN, " ")
            .replace(Regex("[^\\p{L}\\p{N} ]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun request(address: String): String {
        return requestPage(address).body
    }

    private data class PageResponse(
        val httpCode: Int,
        val finalUrl: String,
        val body: String,
        val contentType: String,
        val exceptionName: String? = null,
        val exceptionMessage: String? = null,
        val connectionEstablished: Boolean = false
    )

    private fun requestPagePost(address: String, postData: String): PageResponse {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(address).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                requestMethod = "POST"
                doOutput = true
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                setRequestProperty("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
            }

            connection.outputStream.use { it.write(postData.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val contentType = connection.contentType.orEmpty()
            val stream = if (code in 200..399) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            PageResponse(code, connection.url.toString(), body, contentType, null, null, true)
        } catch (e: Exception) {
            val simpleName = e.javaClass.simpleName
            val msg = e.message ?: e.toString()
            Log.e(TAG, "[M3.6.3 DIAGNOSTIC] Network Exception on POST $address: $simpleName - $msg", e)
            PageResponse(0, address, "", "", simpleName, msg, false)
        } finally {
            connection?.disconnect()
        }
    }

    private fun requestPage(address: String): PageResponse {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(address).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
                setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                setRequestProperty("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
            }

            val code = connection.responseCode
            val contentType = connection.contentType.orEmpty()
            val stream = if (code in 200..399) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            PageResponse(code, connection.url.toString(), body, contentType, null, null, true)
        } catch (e: Exception) {
            val simpleName = e.javaClass.simpleName
            val msg = e.message ?: e.toString()
            Log.e(TAG, "[M3.6.3 DIAGNOSTIC] Network Exception on GET $address: $simpleName - $msg", e)
            PageResponse(0, address, "", "", simpleName, msg, false)
        } finally {
            connection?.disconnect()
        }
    }
}
