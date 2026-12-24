package uz.kitobskaner.office

/** Hujjat formati — fayl mazmunidan aniqlanadi (kengaytma faqat oxirgi chora). */
enum class Fmt(val editable: Boolean = false) {
    DOCX(true), XLSX(true), PPTX(true),
    ODT, ODS, ODP, RTF, DOC, XLS, PPT,
    PDF, CSV, TXT, HTML, EPUB, IMAGE,
    ENCRYPTED, UNKNOWN,
}

object FormatSniffer {

    private fun ByteArray.indexOf(s: String, from: Int = 0, to: Int = size): Int {
        val p = s.toByteArray(Charsets.ISO_8859_1)
        val end = minOf(to, size) - p.size
        var i = from
        while (i <= end) {
            var j = 0
            while (j < p.size && this[i + j] == p[j]) j++
            if (j == p.size) return i
            i++
        }
        return -1
    }

    private fun startsWith(b: ByteArray, vararg v: Int) = b.size >= v.size && v.indices.all { (b[it].toInt() and 0xFF) == v[it] }

    fun byExtension(name: String, mime: String?): Fmt {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when {
            ext == "pdf" || mime == "application/pdf" -> Fmt.PDF
            ext in setOf("docx", "docm", "dotx", "dotm") || mime?.contains("wordprocessingml") == true -> Fmt.DOCX
            ext in setOf("xlsx", "xlsm", "xltx", "xltm") || mime?.contains("spreadsheetml") == true -> Fmt.XLSX
            ext in setOf("pptx", "pptm", "ppsx", "ppsm", "potx", "potm") || mime?.contains("presentationml") == true -> Fmt.PPTX
            ext in setOf("odt", "ott") || mime?.contains("opendocument.text") == true -> Fmt.ODT
            ext in setOf("ods", "ots") || mime?.contains("opendocument.spreadsheet") == true -> Fmt.ODS
            ext in setOf("odp", "otp") || mime?.contains("opendocument.presentation") == true -> Fmt.ODP
            ext == "rtf" || mime == "application/rtf" || mime == "text/rtf" -> Fmt.RTF
            ext in setOf("doc", "dot") || mime == "application/msword" -> Fmt.DOC
            ext in setOf("xls", "xlt") || mime == "application/vnd.ms-excel" -> Fmt.XLS
            ext in setOf("ppt", "pps", "pot") || mime == "application/vnd.ms-powerpoint" -> Fmt.PPT
            ext == "epub" || mime == "application/epub+zip" -> Fmt.EPUB
            ext in setOf("html", "htm", "xhtml") || mime == "text/html" || mime == "application/xhtml+xml" -> Fmt.HTML
            ext == "csv" || mime == "text/csv" || mime == "text/comma-separated-values" -> Fmt.CSV
            ext in setOf("jpg", "jpeg", "png", "webp", "bmp", "gif", "heic", "heif") || mime?.startsWith("image/") == true -> Fmt.IMAGE
            ext in setOf("txt", "md", "log", "json", "xml", "ini", "kt", "java", "py", "js", "css", "yaml", "yml") || mime?.startsWith("text/") == true -> Fmt.TXT
            else -> Fmt.UNKNOWN
        }
    }

    /** Mazmun bo'yicha aniqlash. [b] — faylning to'liq baytlari. */
    fun detect(b: ByteArray, name: String, mime: String?): Fmt {
        val byExt = byExtension(name, mime)
        if (b.size >= 5 && b.indexOf("%PDF-", 0, 1024) >= 0) return Fmt.PDF
        if (startsWith(b, 0x50, 0x4B, 0x03, 0x04) || startsWith(b, 0x50, 0x4B, 0x05, 0x06)) {
            // ODF / EPUB: birinchi yozuv "mimetype" (siqilmagan)
            val head = minOf(b.size, 200)
            if (b.indexOf("application/epub+zip", 0, head) >= 0) return Fmt.EPUB
            if (b.indexOf("opendocument.text", 0, head) >= 0) return Fmt.ODT
            if (b.indexOf("opendocument.spreadsheet", 0, head) >= 0) return Fmt.ODS
            if (b.indexOf("opendocument.presentation", 0, head) >= 0) return Fmt.ODP
            // OOXML: faqat arxivning o'z yozuvlari qaraladi. Baytlardan qidirib bo'lmaydi: taqdimot ichidagi
            // diagramma uchun qo'yilgan Excel fayli siqilmay saqlansa, uning nomlari ham topilib qoladi.
            val names = zipNames(b)
            fun main(dir: String, file: String) = names.any { it.startsWith("$dir/$file") && it.endsWith(".xml") && it.count { c -> c == '/' } == 1 }
            return when {
                main("ppt", "presentation") -> Fmt.PPTX
                main("word", "document") -> Fmt.DOCX
                main("xl", "workbook") -> Fmt.XLSX
                "content.xml" in names && byExt in setOf(Fmt.ODT, Fmt.ODS, Fmt.ODP) -> byExt
                // nostandart joylashuv
                names.any { it.startsWith("ppt/slides/") || it.endsWith("/presentation.xml") || it == "presentation.xml" } -> Fmt.PPTX
                names.any { it.startsWith("word/") || it.endsWith("/document.xml") || it == "document.xml" } -> Fmt.DOCX
                names.any { (it.startsWith("xl/") || it.endsWith("/workbook.xml") || it == "workbook.xml") && it.endsWith(".xml") } && "xl/workbook.bin" !in names -> Fmt.XLSX
                else -> if (byExt in setOf(Fmt.DOCX, Fmt.XLSX, Fmt.PPTX, Fmt.EPUB)) byExt else Fmt.UNKNOWN
            }
        }
        if (Cfb.isCfb(b)) {
            return try {
                val c = Cfb(b)
                when {
                    c.has("EncryptedPackage") -> Fmt.ENCRYPTED
                    c.has("WordDocument") -> Fmt.DOC
                    c.has("Workbook") || c.has("Book") -> Fmt.XLS
                    c.has("PowerPoint Document") -> Fmt.PPT
                    else -> Fmt.UNKNOWN
                }
            } catch (_: Exception) {
                Fmt.UNKNOWN
            }
        }
        if (b.indexOf("{\\rtf", 0, 16) == 0 || (b.size > 8 && b.indexOf("{\\rtf", 0, 8) >= 0)) return Fmt.RTF
        when {
            startsWith(b, 0xFF, 0xD8, 0xFF) || startsWith(b, 0x89, 0x50, 0x4E, 0x47) || startsWith(b, 0x47, 0x49, 0x46, 0x38) ||
                startsWith(b, 0x42, 0x4D) && byExt == Fmt.IMAGE -> return Fmt.IMAGE
            b.size > 12 && b.indexOf("RIFF", 0, 4) == 0 && b.indexOf("WEBP", 8, 12) == 8 -> return Fmt.IMAGE
            b.size > 12 && b.indexOf("ftyp", 4, 8) == 4 && (b.indexOf("heic", 8, 12) == 8 || b.indexOf("mif1", 8, 12) == 8) -> return Fmt.IMAGE
        }
        if (looksText(b)) {
            val head = String(b, 0, minOf(b.size, 2048), Charsets.UTF_8).lowercase()
            if (head.contains("<!doctype html") || head.contains("<html")) return Fmt.HTML
            return if (byExt == Fmt.CSV || byExt == Fmt.HTML) byExt else Fmt.TXT
        }
        return byExt
    }

    /** ZIP markaziy katalogidagi nomlar (kichik harfda, "/" bilan); katalog buzilgan bo'lsa mahalliy sarlavhalardan. */
    private fun zipNames(b: ByteArray): Set<String> {
        fun u2(i: Int) = (b[i].toInt() and 255) or ((b[i + 1].toInt() and 255) shl 8)
        fun u4(i: Int) = u2(i).toLong() or (u2(i + 2).toLong() shl 16)
        fun name(i: Int, n: Int) = String(b, i, n, Charsets.UTF_8).replace('\\', '/').trimStart('/').lowercase()
        val out = LinkedHashSet<String>()
        try {
            var e = b.size - 22
            val stop = maxOf(0, b.size - 66000)
            while (e >= stop && !(b[e] == 0x50.toByte() && u4(e) == 0x06054b50L)) e--
            if (e >= stop) {
                var i = u4(e + 16).toInt()
                while (i >= 0 && i + 46 <= b.size && u4(i) == 0x02014b50L) { val n = u2(i + 28); out += name(i + 46, n); i += 46 + n + u2(i + 30) + u2(i + 32) }
            }
        } catch (_: Exception) {}
        if (out.isEmpty()) try {
            java.util.zip.ZipInputStream(b.inputStream()).use { z -> while (true) { val e = z.nextEntry ?: break; out += e.name.replace('\\', '/').trimStart('/').lowercase() } }
        } catch (_: Exception) {}
        return out
    }

    /** Matn faylimi: boshqaruv belgilari kam. */
    private fun looksText(b: ByteArray): Boolean {
        if (b.isEmpty()) return true
        val n = minOf(b.size, 4096)
        var bad = 0
        for (i in 0 until n) {
            val c = b[i].toInt() and 0xFF
            if (c == 0) return startsWith(b, 0xFF, 0xFE) || startsWith(b, 0xFE, 0xFF)
            if (c < 0x09 || (c in 0x0E..0x1F)) bad++
        }
        return bad * 50 < n
    }
}
