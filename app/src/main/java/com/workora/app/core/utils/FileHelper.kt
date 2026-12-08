package com.workora.app.core.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.Inflater

object FileHelper {

    fun copyUriToInternalStorage(context: Context, uri: Uri, destinationFolderName: String = "cv_documents"): String? {
        val fileName = File(getFileName(context, uri) ?: "document_${System.currentTimeMillis()}.pdf")
            .name.ifBlank { "document_${System.currentTimeMillis()}.pdf" }

        val folder = File(context.filesDir, destinationFolderName)
        if (!folder.exists()) {
            folder.mkdirs()
        }

        val destinationFile = File(folder, fileName)

        return try {
            val inputStream: InputStream = context.contentResolver.openInputStream(uri) ?: return null
            inputStream.use { input ->
                FileOutputStream(destinationFile).use { output -> input.copyTo(output) }
            }
            fileName
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Universal Multi-Level PDF Extractor Engine with Full Trazability [WORKORA_CV_EXTRACTION]:
     * LEVEL 1 & 2: Direct PDF Stream parsing & FlateDecode stream extraction (Hex & ASCII tj/TJ).
     * LEVEL 3: High-Resolution ML Kit OCR Fallback with Solid White Background Canvas for Scanned/Canva PDFs.
     * LEVEL 4: Strict Garbage Filter, Normalization and Quality Verification.
     */
    fun extractPdfText(context: Context, fileName: String, folderName: String = "cv_documents"): String {
        val file = File(File(context.filesDir, folderName), fileName)
        if (!file.isFile || file.length() == 0L) {
            Log.e("WORKORA_CV_EXTRACTION", "Archivo '$fileName' no existe o está vacío (size = 0 bytes).")
            return ""
        }

        val fileSize = file.length()
        var pageCount = 0

        runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    pageCount = renderer.pageCount
                }
            }
        }

        Log.d("WORKORA_CV_EXTRACTION", "========================================")
        Log.d("WORKORA_CV_EXTRACTION", "Archivo: $fileName | Tamaño: $fileSize bytes | Páginas: $pageCount")

        // LEVEL 1 & 2: Native PDF Stream Extraction (Word, Canva, Acrobat, InDesign, Google Docs)
        val nativeText = extractNativePdfStreamText(file)
        val cleanNative = filterGarbageTokens(normalizeCvText(nativeText))
        Log.d("WORKORA_CV_EXTRACTION", "Nivel 1/2 Stream Nativo extraído: ${cleanNative.length} caracteres (Palabras: ${cleanNative.split(Regex("\\s+")).filter { it.isNotBlank() }.size})")

        if (isValidCvText(cleanNative)) {
            Log.d("WORKORA_CV_EXTRACTION", "Método utilizado: STREAM NATIVO PDF (Validación Exitosa)")
            Log.d("WORKORA_CV_EXTRACTION", "Primeros 500 caracteres: '${cleanNative.take(500)}...'")
            Log.d("WORKORA_CV_EXTRACTION", "========================================")
            return cleanNative
        }

        // LEVEL 3: High-Resolution ML Kit OCR Fallback for Scanned / Image-based PDFs with Solid White Background Canvas
        Log.d("WORKORA_CV_EXTRACTION", "Ejecutando Nivel 3: OCR de Alta Resolución con Fondo Blanco Sólido...")
        val ocrText = extractOcrPdfText(file)
        val cleanOcr = filterGarbageTokens(normalizeCvText(ocrText))
        Log.d("WORKORA_CV_EXTRACTION", "Nivel 3 OCR extraído: ${cleanOcr.length} caracteres (Palabras: ${cleanOcr.split(Regex("\\s+")).filter { it.isNotBlank() }.size})")

        val combinedText = filterGarbageTokens(normalizeCvText(if (cleanNative.isNotBlank()) "$cleanNative\n$cleanOcr" else cleanOcr))

        val isValidFinal = isValidCvText(combinedText)
        Log.d("WORKORA_CV_EXTRACTION", "Método utilizado: OCR / COMBINADO | Texto Total Válido: $isValidFinal | Caracteres: ${combinedText.length}")
        Log.d("WORKORA_CV_EXTRACTION", "Primeros 500 caracteres: '${combinedText.take(500)}...'")
        Log.d("WORKORA_CV_EXTRACTION", "========================================")

        return if (isValidFinal) combinedText else ""
    }

    private fun extractNativePdfStreamText(file: File): String {
        return try {
            val bytes = file.readBytes()
            val textBuilder = StringBuilder()

            // 1. Scan for raw uncompressed BT...ET blocks
            val rawText = parsePdfTextOperators(String(bytes, Charsets.ISO_8859_1))
            if (rawText.isNotBlank()) {
                textBuilder.append(rawText).append("\n")
            }

            // 2. Scan for FlateDecode compressed streams
            val streamRegex = Regex("(?s)stream\\r?\\n(.*?)\\r?\\nendstream")
            streamRegex.findAll(String(bytes, Charsets.ISO_8859_1)).forEach { match ->
                val streamBytes = match.groupValues[1].toByteArray(Charsets.ISO_8859_1)
                val decompressed = decompressFlateStream(streamBytes)
                if (decompressed != null) {
                    val streamText = parsePdfTextOperators(String(decompressed, Charsets.ISO_8859_1))
                    if (streamText.isNotBlank()) {
                        textBuilder.append(streamText).append("\n")
                    }
                }
            }

            textBuilder.toString()
        } catch (e: Exception) {
            ""
        }
    }

    private fun parsePdfTextOperators(content: String): String {
        val sb = StringBuilder()
        val btRegex = Regex("(?s)BT(.*?)ET")
        btRegex.findAll(content).forEach { match ->
            val block = match.groupValues[1]

            // 1. Match (string) Tj or (string) ' or (string) "
            val tjRegex = Regex("\\((.*?)\\)\\s*(?:Tj|'|\")")
            tjRegex.findAll(block).forEach { tjMatch ->
                val str = unescapePdfString(tjMatch.groupValues[1])
                if (str.isNotBlank()) sb.append(str).append(" ")
            }

            // 2. Match <hex> Tj or <hex> ' or <hex> "
            val hexTjRegex = Regex("<([0-9a-fA-F]+)>\\s*(?:Tj|'|\")")
            hexTjRegex.findAll(block).forEach { hexMatch ->
                val str = decodePdfHexString(hexMatch.groupValues[1])
                if (str.isNotBlank()) sb.append(str).append(" ")
            }

            // 3. Match [(string1) 20 <hex2> (string3)] TJ
            val arrayTjRegex = Regex("\\[(.*?)\\]\\s*TJ")
            arrayTjRegex.findAll(block).forEach { arrayMatch ->
                val arrayContent = arrayMatch.groupValues[1]
                val subTokenRegex = Regex("\\((.*?)\\)|<([0-9a-fA-F]+)>")
                subTokenRegex.findAll(arrayContent).forEach { subMatch ->
                    val parenText = subMatch.groupValues[1]
                    val hexText = subMatch.groupValues[2]
                    val str = if (parenText.isNotEmpty()) unescapePdfString(parenText)
                    else decodePdfHexString(hexText)
                    if (str.isNotBlank()) sb.append(str)
                }
                sb.append(" ")
            }
            sb.append("\n")
        }
        return sb.toString()
    }

    private fun decodePdfHexString(hex: String): String {
        return try {
            val cleanHex = hex.trim().replace("\\s+".toRegex(), "")
            if (cleanHex.length % 2 != 0) return ""
            val bytes = ByteArray(cleanHex.length / 2)
            for (i in bytes.indices) {
                bytes[i] = cleanHex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
            if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            } else if (bytes.size >= 2 && bytes[0] == 0x00.toByte()) {
                String(bytes, Charsets.UTF_16BE)
            } else {
                String(bytes, Charsets.ISO_8859_1)
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun decompressFlateStream(compressed: ByteArray): ByteArray? {
        return try {
            val inflater = Inflater()
            inflater.setInput(compressed)
            val outputStream = ByteArrayOutputStream(compressed.size * 2)
            val buffer = ByteArray(1024)
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count == 0 && inflater.needsInput()) break
                outputStream.write(buffer, 0, count)
            }
            inflater.end()
            outputStream.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    private fun unescapePdfString(input: String): String {
        return input.replace("\\n", "\n")
            .replace("\\r", "\r")
            .replace("\\t", "\t")
            .replace("\\(", "(")
            .replace("\\)", ")")
            .replace("\\\\", "\\")
    }

    private fun extractOcrPdfText(file: File): String {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    (0 until minOf(renderer.pageCount, 25)).joinToString("\n") { index ->
                        renderer.openPage(index).use { page ->
                            val scale = minOf(3f, 2400f / maxOf(page.width, page.height))
                            val bitmap = Bitmap.createBitmap(
                                (page.width * scale).toInt().coerceAtLeast(1),
                                (page.height * scale).toInt().coerceAtLeast(1),
                                Bitmap.Config.ARGB_8888
                            )
                            try {
                                val canvas = Canvas(bitmap)
                                canvas.drawColor(Color.WHITE) // Solid white background for transparent/Canva/Word PDFs!
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0))).text
                            } finally {
                                bitmap.recycle()
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
            ""
        } finally {
            recognizer.close()
        }
    }

    fun filterGarbageTokens(text: String): String {
        val lines = text.lines()
        val cleanLines = mutableListOf<String>()

        for (line in lines) {
            val words = line.trim().split(Regex("\\s+"))
            val validWords = words.filter { word ->
                val cleanWord = word.replace(Regex("[^\\p{L}\\p{N}]"), "")
                cleanWord.isNotBlank() &&
                        !cleanWord.contains(Regex("(?i)^[1|Lmn]{3,}$")) &&
                        !cleanWord.matches(Regex("^[a-zA-Z]{1,2}\\.[a-zA-Z]{1,3}$"))
            }
            if (validWords.isNotEmpty()) {
                cleanLines.add(validWords.joinToString(" "))
            }
        }
        return cleanLines.joinToString("\n")
    }

    private fun isValidCvText(text: String): Boolean {
        if (text.isBlank()) return false
        val words = text.split(Regex("\\s+")).filter { it.length >= 2 }
        if (words.size >= 35) return true

        val cvKeywords = listOf(
            "experiencia", "educacion", "estudios", "perfil", "habilidades", "tecnologias",
            "empresa", "ingeniero", "desarrollador", "analista", "universidad", "licenciatura",
            "proyectos", "certificaciones", "contacto", "curriculum", "hoja de vida"
        )
        val textLower = text.lowercase()
        return cvKeywords.count { textLower.contains(it) } >= 2 && words.size >= 15
    }

    fun normalizeCvText(text: String): String {
        if (text.isBlank()) return ""
        return text
            .replace(Regex("(?i)\\b([a-záéíóúñ]+)-\\s*\\n\\s*([a-záéíóúñ]+)\\b"), "$1$2")
            .replace(Regex("[\\r\\t]"), " ")
            .replace(Regex("[^\\p{L}\\p{N}\\p{P}\\s]+"), " ")
            .replace(Regex(" +"), " ")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    private fun getFileName(context: Context, uri: Uri): String? {
        var result: String? = null
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index != -1) {
                        result = cursor.getString(index)
                    }
                }
            }
        }
        if (result == null) {
            result = uri.path?.let { path ->
                val cut = path.lastIndexOf('/')
                if (cut != -1) path.substring(cut + 1) else path
            }
        }
        return result
    }
}
