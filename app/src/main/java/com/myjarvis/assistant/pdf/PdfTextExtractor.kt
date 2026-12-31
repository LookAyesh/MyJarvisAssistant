package com.myjarvis.assistant.pdf

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.Inflater

/**
 * Lightweight, zero-dependency PDF text stream extractor.
 * Decompresses FlateDecode streams with a safe output cap (anti zip-bomb) and parses
 * BT..ET text blocks for Tj / TJ / ' / " operators.
 * If a PDF is scanned/image-only, DocumentReader falls back to PdfRenderer JPEG pages for Gemini Vision.
 */
object PdfTextExtractor {

    private const val MAX_DECOMPRESSED_STREAM_BYTES = 2 * 1024 * 1024
    private const val MAX_EXTRACTED_CHARS = 48_000

    fun extractText(pdfBytes: ByteArray): String {
        val rawLatin = String(pdfBytes, StandardCharsets.ISO_8859_1)
        val out = StringBuilder()

        var searchIdx = 0
        while (searchIdx < rawLatin.length && out.length < MAX_EXTRACTED_CHARS) {
            val streamMarker = rawLatin.indexOf("stream", startIndex = searchIdx)
            if (streamMarker < 0) break

            val headerStart = (streamMarker - 260).coerceAtLeast(0)
            val header = rawLatin.substring(headerStart, streamMarker)
            val isImageOrFont = header.contains("/Subtype/Image") ||
                header.contains("/Subtype /Image") ||
                header.contains("/Length1")

            var dataStart = streamMarker + 6
            if (dataStart < rawLatin.length && rawLatin[dataStart] == '\r') dataStart++
            if (dataStart < rawLatin.length && rawLatin[dataStart] == '\n') dataStart++

            val endMarker = rawLatin.indexOf("endstream", startIndex = dataStart)
            if (endMarker < 0) break

            if (!isImageOrFont) {
                var dataEnd = endMarker
                while (dataEnd > dataStart && (pdfBytes[dataEnd - 1] == '\n'.code.toByte() || pdfBytes[dataEnd - 1] == '\r'.code.toByte())) {
                    dataEnd--
                }
                val slice = pdfBytes.copyOfRange(dataStart, dataEnd)
                val decodedStream = if (header.contains("FlateDecode")) {
                    inflateSafely(slice)
                } else {
                    slice
                }
                if (decodedStream != null) {
                    val content = String(decodedStream, StandardCharsets.ISO_8859_1)
                    if (content.contains("BT") && content.contains("ET")) {
                        val parsed = parseTextOperators(content)
                        if (parsed.isNotBlank()) {
                            out.append(parsed).append("\n\n")
                        }
                    }
                }
            }
            searchIdx = endMarker + 9
        }

        return out.toString()
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
            .take(MAX_EXTRACTED_CHARS)
    }

    private fun inflateSafely(compressed: ByteArray): ByteArray? {
        val inflater = Inflater()
        return try {
            inflater.setInput(compressed)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            while (!inflater.finished() && out.size() < MAX_DECOMPRESSED_STREAM_BYTES) {
                val count = inflater.inflate(buf)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    out.write(buf, 0, count)
                }
            }
            out.toByteArray()
        } catch (_: Throwable) {
            null
        } finally {
            inflater.end()
        }
    }

    private fun parseTextOperators(content: String): String {
        val sb = StringBuilder()
        var idx = 0
        while (idx < content.length) {
            val bt = content.indexOf("BT", startIndex = idx)
            if (bt < 0) break
            val et = content.indexOf("ET", startIndex = bt + 2)
            if (et < 0) break
            val block = content.substring(bt + 2, et)
            var i = 0
            while (i < block.length) {
                when (block[i]) {
                    '(' -> {
                        val (str, nextIdx) = readLiteralString(block, i)
                        if (str.isNotEmpty()) sb.append(str)
                        i = nextIdx
                    }
                    '<' -> {
                        if (i + 1 < block.length && block[i + 1] != '<') {
                            val close = block.indexOf('>', startIndex = i + 1)
                            if (close > i) {
                                sb.append(decodeHexString(block.substring(i + 1, close)))
                                i = close + 1
                            } else {
                                i++
                            }
                        } else {
                            i += 2
                        }
                    }
                    'T' -> {
                        if (i + 1 < block.length && (block[i + 1] == 'd' || block[i + 1] == 'D' || block[i + 1] == '*')) {
                            if (sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
                            i += 2
                        } else {
                            i++
                        }
                    }
                    '[' -> i++
                    ']' -> {
                        sb.append(' ')
                        i++
                    }
                    else -> i++
                }
            }
            sb.append('\n')
            idx = et + 2
        }
        return sb.toString()
    }

    private fun readLiteralString(s: String, startIdx: Int): Pair<String, Int> {
        val sb = StringBuilder()
        var i = startIdx + 1
        var depth = 1
        while (i < s.length && depth > 0) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                val n = s[i + 1]
                when (n) {
                    'n' -> sb.append('\n')
                    'r' -> sb.append(' ')
                    't' -> sb.append('\t')
                    '(', ')', '\\' -> sb.append(n)
                    else -> {
                        if (n in '0'..'7') {
                            val octEnd = (i + 4).coerceAtMost(s.length)
                            val octStr = s.substring(i + 1, octEnd).takeWhile { it in '0'..'7' }
                            octStr.toIntOrNull(8)?.let { code -> sb.append(code.toChar()) }
                            i += octStr.length + 1
                            continue
                        } else {
                            sb.append(n)
                        }
                    }
                }
                i += 2
            } else {
                when (c) {
                    '(' -> {
                        depth++
                        sb.append(c)
                    }
                    ')' -> {
                        depth--
                        if (depth > 0) sb.append(c)
                    }
                    else -> {
                        if (c.code in 32..126 || c == '\n') sb.append(c)
                    }
                }
                i++
            }
        }
        return sb.toString() to i
    }

    private fun decodeHexString(rawHex: String): String {
        val clean = rawHex.filter { it.isLetterOrDigit() }
        if (clean.length < 2) return ""
        val padded = if (clean.length % 2 == 1) clean + "0" else clean
        val bytes = ByteArray(padded.length / 2) { idx ->
            padded.substring(idx * 2, idx * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
        }
        return if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
        } else {
            String(bytes, StandardCharsets.ISO_8859_1).filter { it.code in 32..126 || it == '\n' }
        }
    }
}
