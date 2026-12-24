package uz.kitobskaner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import uz.kitobskaner.office.Fmt
import uz.kitobskaner.office.FormatSniffer
import uz.kitobskaner.office.HtmlRenderer
import uz.kitobskaner.office.OfficeEditor
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Boshqa dasturlar yozgan nostandart Word, Excel va PowerPoint fayllari (hammasi shu yerda yasaladi). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfficeFilesTest {
    private val oox = "http://schemas.openxmlformats.org"
    private val rNs = "$oox/officeDocument/2006/relationships"
    private val main = "$oox/spreadsheetml/2006/main"

    private fun zip(vararg f: Pair<String, Any>): ByteArray = ByteArrayOutputStream().also { o ->
        ZipOutputStream(o).use { z ->
            for ((n, c) in f) {
                val b = if (c is ByteArray) c else (c as String).toByteArray()
                val e = ZipEntry(n)
                // ichki fayllar siqilmaydi: nomlari tashqi fayl baytlarida ochiq ko'rinadi
                if (c is ByteArray) { e.method = ZipEntry.STORED; e.size = b.size.toLong(); e.crc = CRC32().also { it.update(b) }.value }
                z.putNextEntry(e); z.write(b); z.closeEntry()
            }
        }
    }.toByteArray()

    private fun rels(vararg r: Triple<String, String, String>) = "<Relationships xmlns=\"$oox/package/2006/relationships\">" +
        r.joinToString("") { "<Relationship Id=\"${it.first}\" Type=\"$rNs/${it.second}\" Target=\"${it.third}\"/>" } + "</Relationships>"

    private fun html(b: ByteArray, name: String): String = HtmlRenderer { _, _ -> null }.render(FormatSniffer.detect(b, name, null), b, name)!!

    private fun xlsx(sheet: String, pre: String = "x:", strings: String = "") = zip(
        "[Content_Types].xml" to "<Types xmlns=\"$oox/package/2006/content-types\"/>",
        "_rels/.rels" to rels(Triple("r1", "officeDocument", "/xl/workbook.xml")),
        "xl/workbook.xml" to "\uFEFF<${pre}workbook xmlns${if (pre.isEmpty()) "" else ":x"}=\"$main\" xmlns:r=\"$rNs\"><${pre}sheets><${pre}sheet name=\"Bir\" sheetId=\"1\" r:id=\"r1\"/></${pre}sheets></${pre}workbook>",
        "xl/_rels/workbook.xml.rels" to rels(Triple("r1", "worksheet", "/xl/worksheets/sheet1.xml"), Triple("r2", "sharedStrings", "/xl/sharedStrings.xml")),
        "xl/sharedStrings.xml" to "<sst xmlns=\"$main\">$strings</sst>",
        "xl/worksheets/sheet1.xml" to sheet,
    )

    private val prefixed = xlsx("<x:worksheet xmlns:x=\"$main\"><x:sheetData><x:row r=\"1\"><x:c r=\"A1\" t=\"s\"><x:v>0</x:v></x:c><x:c r=\"B1\"><x:v>12000</x:v></x:c></x:row></x:sheetData></x:worksheet>",
        strings = "<si><t>Operatsiya</t></si>")

    @Test
    fun excelWithPrefixedTagsOpensAndSaves() {
        assertEquals(Fmt.XLSX, FormatSniffer.detect(prefixed, "a.xlsx", null))
        val h = html(prefixed, "a.xlsx")
        assertTrue(h.contains("Operatsiya")); assertTrue(h.contains("12000"))
        val saved = OfficeEditor.apply(prefixed, "xlsx", "{\"cells\":[{\"c\":\"0|B2\",\"v\":\"Yangi\"}]}")
        val h2 = html(saved, "a.xlsx")
        assertTrue(h2.contains("Yangi")); assertTrue(h2.contains("Operatsiya"))
    }

    @Test
    fun excelCellsWithoutAddressKeepTheirPlace() {
        val h = html(xlsx("<worksheet xmlns=\"$main\"><sheetData><row><c><v>1</v></c><c><v>2</v></c></row><row><c><v>3</v></c><c><v>4</v></c></row></sheetData></worksheet>", ""), "b.xlsx")
        for ((c, v) in listOf("A1" to "1", "B1" to "2", "A2" to "3", "B2" to "4"))
            assertTrue("$c=$v", Regex("data-c=\"0\\|$c\"[^>]*>$v<").containsMatchIn(h))
    }

    private val a = "xmlns:a=\"$oox/drawingml/2006/main\" xmlns:r=\"$rNs\" xmlns:p=\"$oox/presentationml/2006/main\""

    private fun pptx() = zip(
        "ppt/embeddings/book.xlsx" to prefixed,
        "_rels/.rels" to rels(Triple("r1", "officeDocument", "ppt/presentation.xml")),
        "ppt/presentation.xml" to "<p:presentation $a><p:sldIdLst><p:sldId id=\"256\" r:id=\"r1\"/></p:sldIdLst><p:sldSz cx=\"9144000\" cy=\"5143500\"/></p:presentation>",
        "ppt/_rels/presentation.xml.rels" to rels(Triple("r1", "slide", "slides/slide1.xml")),
        "ppt/slides/slide1.xml" to "<p:sld $a><p:cSld><p:spTree><p:sp><p:nvSpPr><p:cNvPr id=\"2\" name=\"T\"/><p:cNvSpPr txBox=\"1\"/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"4000000\" cy=\"900000\"/></a:xfrm>" +
            "<a:solidFill><a:srgbClr val=\"F43F5E\"><a:alpha val=\"20000\"/></a:srgbClr></a:solidFill></p:spPr><p:txBody><a:bodyPr/><a:p><a:r><a:rPr><a:solidFill><a:schemeClr val=\"bg1\"/></a:solidFill></a:rPr><a:t>Salom slayd</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld></p:sld>",
        "ppt/slides/_rels/slide1.xml.rels" to rels(Triple("r1", "slideLayout", "../slideLayouts/slideLayout1.xml")),
        "ppt/slideLayouts/slideLayout1.xml" to "<p:sldLayout $a><p:cSld><p:spTree/></p:cSld></p:sldLayout>",
        "ppt/slideLayouts/_rels/slideLayout1.xml.rels" to rels(Triple("r1", "slideMaster", "../slideMasters/slideMaster1.xml")),
        "ppt/slideMasters/slideMaster1.xml" to "<p:sldMaster $a><p:cSld><p:spTree/></p:cSld><p:clrMap bg1=\"dk1\" tx1=\"lt1\" bg2=\"dk2\" tx2=\"lt2\"/></p:sldMaster>",
        "ppt/slideMasters/_rels/slideMaster1.xml.rels" to rels(Triple("r1", "theme", "../theme/theme1.xml")),
        "ppt/theme/theme1.xml" to "<a:theme $a><a:themeElements><a:clrScheme name=\"x\"><a:dk1><a:srgbClr val=\"101112\"/></a:dk1><a:lt1><a:srgbClr val=\"FEFEFE\"/></a:lt1></a:clrScheme></a:themeElements></a:theme>",
    )

    @Test
    fun presentationWithEmbeddedWorkbookIsPresentation() {
        val b = pptx()
        assertEquals(Fmt.PPTX, FormatSniffer.detect(b, "nomsiz", null))
        val h = html(b, "t.pptx")
        assertTrue(h.contains("Salom slayd"))
        assertTrue("rang jadvali", h.contains("color:#101112"))
        assertFalse(h.contains("color:#FEFEFE;\">Salom"))
        assertTrue("shaffoflik", h.contains("background:#F43F5E33"))
    }

    @Test
    fun wordNestedControlsAndFormulas() {
        val w = "xmlns:w=\"$oox/wordprocessingml/2006/main\" xmlns:m=\"$oox/officeDocument/2006/math\""
        fun r(t: String) = "<w:r><w:t>$t</w:t></w:r>"
        fun sdt(x: String) = "<w:sdt><w:sdtPr/><w:sdtContent>$x</w:sdtContent></w:sdt>"
        val b = zip(
            "_rels/.rels" to rels(Triple("r1", "officeDocument", "word/document.xml")),
            "word/document.xml" to "<w:document $w><w:body><w:p>${sdt(sdt(r("ichkiMaydon")))}<w:smartTag>${sdt(r("aqlliTeg"))}</w:smartTag></w:p>" +
                "<w:tbl>${sdt(sdt("<w:tr>${sdt("<w:tc><w:p>${r("katakIchi")}</w:p></w:tc>")}</w:tr>"))}</w:tbl>" +
                "<w:p><m:oMath><m:f><m:num><m:r><m:t>surat</m:t></m:r></m:num><m:den><m:r><m:t>maxraj</m:t></m:r></m:den></m:f></m:oMath></w:p></w:body></w:document>",
        )
        val h = html(b, "d.docx")
        for (t in listOf("ichkiMaydon", "aqlliTeg", "katakIchi", "surat", "maxraj")) assertTrue(t, h.contains(t))
    }
}
