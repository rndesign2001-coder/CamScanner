package uz.kitobskaner.office

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Yangi hujjat yaratish: bo'sh yoki tayyor blankadan, tanlangan qog'oz va shrift bilan. */
object NewDoc {
    enum class Template(val kind: String) {
        DOC_BLANK("docx"), DOC_APPLICATION("docx"), DOC_LETTER("docx"), DOC_RESUME("docx"), DOC_CONTRACT("docx"),
        XLS_BLANK("xlsx"), XLS_BUDGET("xlsx"), XLS_INVOICE("xlsx"), XLS_ATTENDANCE("xlsx"),
    }

    enum class Slide(val cx: Long, val cy: Long) {
        WIDE(12192000, 6858000), STANDARD(9144000, 6858000), A4_LAND(10692130, 7560310), A4_PORT(7560310, 10692130),
    }

    class WordStyle(val font: String = "Times New Roman", val size: Double = 14.0, val line: Double = 1.15)

    private const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** [lang]: "uz", "ru" yoki "en" — blanka matni tili. */
    fun word(t: Template, spec: PageSpec, style: WordStyle, lang: String): ByteArray {
        val files = OfficeEditor.unzip(OfficeEditor.newDocx())
        val sz = (style.size * 2).toInt()
        val f = esc(style.font)
        files["word/styles.xml"] = files.getValue("word/styles.xml").toString(Charsets.UTF_8)
            .replace("<w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:cs=\"Calibri\" w:eastAsia=\"Calibri\"/><w:sz w:val=\"22\"/><w:szCs w:val=\"22\"/><w:lang w:val=\"uz-Latn-UZ\"/>",
                "<w:rFonts w:ascii=\"$f\" w:hAnsi=\"$f\" w:cs=\"$f\" w:eastAsia=\"$f\"/><w:sz w:val=\"$sz\"/><w:szCs w:val=\"$sz\"/><w:lang w:val=\"${when (lang) { "ru" -> "ru-RU"; "en" -> "en-US"; else -> "uz-Latn-UZ" }}\"/>")
            .replace("<w:spacing w:after=\"160\" w:line=\"259\" w:lineRule=\"auto\"/>", "<w:spacing w:after=\"${if (t == Template.DOC_BLANK) 120 else 0}\" w:line=\"${(style.line * 240).toInt()}\" w:lineRule=\"auto\"/>")
            .toByteArray()
        if (t != Template.DOC_BLANK) {
            val body = body(t, spec, sz, lang)
            files["word/document.xml"] = files.getValue("word/document.xml").toString(Charsets.UTF_8).replace("<w:body><w:p/>", "<w:body>$body").toByteArray()
        }
        return OfficeEditor.pageSetup(OfficeEditor.zip(files), "docx", spec)
    }

    private fun run(s: String, b: Boolean = false, i: Boolean = false, sz: Int = 0, color: String = "") =
        "<w:r>" + (if (b || i || sz > 0 || color.isNotEmpty()) "<w:rPr>${if (b) "<w:b/>" else ""}${if (i) "<w:i/>" else ""}${if (color.isNotEmpty()) "<w:color w:val=\"$color\"/>" else ""}${if (sz > 0) "<w:sz w:val=\"$sz\"/><w:szCs w:val=\"$sz\"/>" else ""}</w:rPr>" else "") +
            s.split("\t").joinToString("<w:tab/>") { "<w:t xml:space=\"preserve\">${esc(it)}</w:t>" } + "</w:r>"

    private fun p(content: String, jc: String = "", left: Int = 0, first: Int = 0, before: Int = 0, after: Int = 0, tabR: Int = 0, line: Boolean = false) =
        "<w:p><w:pPr>" + (if (line) "<w:pBdr><w:bottom w:val=\"single\" w:sz=\"6\" w:space=\"3\" w:color=\"7F7F7F\"/></w:pBdr>" else "") +
            (if (tabR > 0) "<w:tabs><w:tab w:val=\"right\" w:pos=\"$tabR\"/></w:tabs>" else "") +
            (if (before > 0 || after > 0) "<w:spacing w:before=\"$before\" w:after=\"$after\"/>" else "") +
            (if (left > 0 || first > 0) "<w:ind w:left=\"$left\"${if (first > 0) " w:firstLine=\"$first\"" else ""}/>" else "") +
            (if (jc.isNotEmpty()) "<w:jc w:val=\"$jc\"/>" else "") + "</w:pPr>$content</w:p>"

    private fun body(t: Template, spec: PageSpec, sz: Int, lang: String): String {
        fun l(uz: String, ru: String, en: String) = when (lang) { "ru" -> ru; "en" -> en; else -> uz }
        val pw = spec.paper ?: Paper.A4
        val textMm = (if (spec.landscape) pw.h else pw.w) - spec.margins.left - spec.margins.right
        val tw = (textMm * 1440 / 25.4).toInt()
        val date = SimpleDateFormat("dd.MM.yyyy", Locale.US).format(Date())
        val u = "____________"
        val sb = StringBuilder()
        when (t) {
            Template.DOC_APPLICATION -> {
                val half = tw * 48 / 100
                sb.append(p(run(l("_________________________ rahbari", "Руководителю ______________", "To the Head of ______________")), left = half))
                sb.append(p(run(l("_________________________ga", "_________________________", "_________________________")), left = half))
                sb.append(p(run(l("_________________________dan", "от _______________________", "from _____________________")), left = half))
                sb.append(p(run(l("Manzil: __________________", "Адрес: ___________________", "Address: _________________")), left = half))
                sb.append(p(run(l("Tel.: +998 _______________", "Тел.: +998 _______________", "Phone: ___________________")), left = half, after = 480))
                sb.append(p(run(l("ARIZA", "ЗАЯВЛЕНИЕ", "APPLICATION"), b = true), "center", after = 240))
                sb.append(p(run(l("Sizdan ______________________________________________ so'rayman.", "Прошу Вас ______________________________________________.", "I kindly request ______________________________________________.")), "both", first = 709))
                sb.append(p(run(l("Asos: ____________________________________________.", "Основание: ____________________________________________.", "Reason: ____________________________________________.")), "both", first = 709, after = 600))
                sb.append(p(run("$date\t${l("Imzo", "Подпись", "Signature")}: $u"), tabR = tw))
            }
            Template.DOC_LETTER -> {
                sb.append(p(run(l("TASHKILOT NOMI", "НАЗВАНИЕ ОРГАНИЗАЦИИ", "ORGANIZATION NAME"), b = true, sz = sz + 4), "center"))
                sb.append(p(run(l("Manzil: ____________  Tel.: ____________  E-mail: ____________", "Адрес: ____________  Тел.: ____________  E-mail: ____________", "Address: ____________  Phone: ____________  E-mail: ____________"), sz = 20), "center", after = 200, line = true))
                sb.append(p(run("№ ______\t$date"), tabR = tw, before = 120, after = 360))
                sb.append(p(run(l("_________________________ga", "Кому: _________________________", "To: _________________________")), left = tw / 2, after = 360))
                sb.append(p(run(l("Hurmatli _________________________!", "Уважаемый(ая) _________________________!", "Dear _________________________,"), b = true), "center", after = 200))
                sb.append(p(run(l("Xat matnini shu yerga yozing.", "Введите текст письма здесь.", "Type the text of the letter here.")), "both", first = 709, after = 600))
                sb.append(p(run(l("Hurmat bilan,", "С уважением,", "Sincerely,")), after = 120))
                sb.append(p(run("${l("Lavozim", "Должность", "Position")}: $u\t$u"), tabR = tw))
            }
            Template.DOC_RESUME -> {
                fun h(x: String) = sb.append(p(run(x, b = true, sz = sz + 2, color = "1F3864"), before = 280, after = 120, line = true))
                fun kv(k: String) = sb.append(p(run("$k: ", b = true) + run(u)))
                sb.append(p(run(l("FAMILIYA ISM SHARIF", "ФАМИЛИЯ ИМЯ ОТЧЕСТВО", "FULL NAME"), b = true, sz = sz + 12), after = 60))
                sb.append(p(run(l("Lavozim yoki mutaxassislik", "Должность или специальность", "Position or profession"), color = "595959"), after = 120))
                kv(l("Tug'ilgan sana", "Дата рождения", "Date of birth")); kv(l("Telefon", "Телефон", "Phone")); kv("E-mail"); kv(l("Manzil", "Адрес", "Address"))
                h(l("Ish tajribasi", "Опыт работы", "Work experience"))
                repeat(2) {
                    sb.append(p(run("20__ – 20__   ", b = true) + run(l("Tashkilot, lavozim", "Организация, должность", "Company, position"), b = true)))
                    sb.append(p(run(l("Asosiy vazifalar va natijalar", "Основные обязанности и результаты", "Key duties and results")), after = 120))
                }
                h(l("Ma'lumoti", "Образование", "Education"))
                sb.append(p(run("20__ – 20__   ", b = true) + run(l("O'quv yurti, yo'nalish", "Учебное заведение, направление", "Institution, field of study"))))
                h(l("Tillar", "Языки", "Languages"))
                sb.append(p(run(l("O'zbek tili – ona tili; rus tili – ____; ingliz tili – ____", "Узбекский – родной; русский – ____; английский – ____", "Uzbek – native; Russian – ____; English – ____"))))
                h(l("Ko'nikmalar", "Навыки", "Skills"))
                sb.append(p(run(l("Word, Excel, PowerPoint, ____", "Word, Excel, PowerPoint, ____", "Word, Excel, PowerPoint, ____"))))
            }
            Template.DOC_CONTRACT -> {
                fun h(n: Int, x: String) = sb.append(p(run("$n. $x", b = true), "center", before = 200, after = 80))
                fun c(x: String) = sb.append(p(run(x), "both", first = 567))
                sb.append(p(run(l("SHARTNOMA № ____", "ДОГОВОР № ____", "CONTRACT No. ____"), b = true, sz = sz + 2), "center", after = 160))
                sb.append(p(run("${l("________ sh.", "г. ________", "City: ________")}\t$date"), tabR = tw, after = 160))
                c(l("Bir tomondan \"____________\" (keyingi o'rinlarda – Buyurtmachi) nomidan ____________ va ikkinchi tomondan \"____________\" (keyingi o'rinlarda – Ijrochi) nomidan ____________ quyidagilar haqida mazkur shartnomani tuzdilar:",
                    "«____________» (далее – Заказчик) в лице ____________, с одной стороны, и «____________» (далее – Исполнитель) в лице ____________, с другой стороны, заключили настоящий договор о нижеследующем:",
                    "\"____________\" (the Customer), represented by ____________, and \"____________\" (the Contractor), represented by ____________, have entered into this contract as follows:"))
                h(1, l("Shartnoma predmeti", "Предмет договора", "Subject")); c(l("1.1. Ijrochi ____________ bajarish majburiyatini oladi, Buyurtmachi esa uni qabul qiladi va haq to'laydi.", "1.1. Исполнитель обязуется выполнить ____________, а Заказчик – принять и оплатить.", "1.1. The Contractor shall perform ____________, and the Customer shall accept and pay for it."))
                h(2, l("Narxi va to'lov tartibi", "Цена и порядок расчётов", "Price and payment")); c(l("2.1. Shartnoma summasi ____________ so'mni tashkil etadi.", "2.1. Сумма договора составляет ____________ сум.", "2.1. The contract amount is ____________.")); c(l("2.2. To'lov ____ kun ichida amalga oshiriladi.", "2.2. Оплата производится в течение ____ дней.", "2.2. Payment is due within ____ days."))
                h(3, l("Tomonlarning huquq va majburiyatlari", "Права и обязанности сторон", "Rights and obligations")); c("3.1. ________________________________________")
                h(4, l("Javobgarlik va nizolarni hal qilish", "Ответственность и разрешение споров", "Liability and disputes")); c("4.1. ________________________________________")
                h(5, l("Tomonlarning rekvizitlari va imzolari", "Реквизиты и подписи сторон", "Details and signatures"))
                val half = tw / 2
                fun cell(x: String) = "<w:tc><w:tcPr><w:tcW w:w=\"$half\" w:type=\"dxa\"/></w:tcPr>" + p(run(x, b = true)) +
                    listOf(l("Manzil", "Адрес", "Address"), l("H/r", "Р/с", "Account"), l("STIR", "ИНН", "Tax ID"), l("Imzo", "Подпись", "Signature")).joinToString("") { p(run("$it: ________________")) } + "</w:tc>"
                sb.append("<w:tbl><w:tblPr><w:tblW w:w=\"${half * 2}\" w:type=\"dxa\"/><w:tblLayout w:type=\"fixed\"/></w:tblPr><w:tblGrid><w:gridCol w:w=\"$half\"/><w:gridCol w:w=\"$half\"/></w:tblGrid><w:tr>")
                sb.append(cell(l("BUYURTMACHI", "ЗАКАЗЧИК", "CUSTOMER"))).append(cell(l("IJROCHI", "ИСПОЛНИТЕЛЬ", "CONTRACTOR"))).append("</w:tr></w:tbl><w:p/>")
            }
            else -> {}
        }
        return sb.toString()
    }

    // ---------------------------------------------------------------- Excel

    /** Uslublar: 0 oddiy, 1 sarlavha, 2 jadval boshi, 3 katak, 4 pul, 5 jami yozuvi, 6 jami pul, 7 markaz katak, 8 sana. */
    private const val STYLES = """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><numFmts count="1"><numFmt numFmtId="164" formatCode="dd\.mm\.yyyy"/></numFmts><fonts count="3"><font><sz val="11"/><color theme="1"/><name val="Calibri"/><family val="2"/><scheme val="minor"/></font><font><b/><sz val="14"/><color theme="1"/><name val="Calibri"/><family val="2"/><scheme val="minor"/></font><font><b/><sz val="11"/><color theme="1"/><name val="Calibri"/><family val="2"/><scheme val="minor"/></font></fonts><fills count="4"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FFE8EEF9"/><bgColor indexed="64"/></patternFill></fill><fill><patternFill patternType="solid"><fgColor rgb="FFF3F4F6"/><bgColor indexed="64"/></patternFill></fill></fills><borders count="2"><border><left/><right/><top/><bottom/><diagonal/></border><border><left style="thin"><color rgb="FFB8BEC9"/></left><right style="thin"><color rgb="FFB8BEC9"/></right><top style="thin"><color rgb="FFB8BEC9"/></top><bottom style="thin"><color rgb="FFB8BEC9"/></bottom><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="9"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf><xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf><xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/><xf numFmtId="3" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/><xf numFmtId="0" fontId="2" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/><xf numFmtId="3" fontId="2" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/><xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="center"/></xf><xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>"""

    private fun col(c: Int): String { var n = c + 1; var s = ""; while (n > 0) { s = ('A' + (n - 1) % 26) + s; n = (n - 1) / 26 }; return s }

    private class Sheet {
        val rows = sortedMapOf<Int, StringBuilder>()
        val merges = ArrayList<String>()
        var widths: List<Double> = emptyList()
        var freeze = 0
        fun set(r: Int, c: Int, v: Any?, s: Int = 0) {
            val sb = rows.getOrPut(r) { StringBuilder() }
            val a = "<c r=\"${col(c)}${r + 1}\" s=\"$s\""
            sb.append(when {
                v == null -> "$a/>"
                v is Number -> "$a><v>$v</v></c>"
                v is String && v.startsWith("=") -> "$a><f>${esc(v.drop(1))}</f></c>"
                else -> "$a t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(v.toString())}</t></is></c>"
            })
        }
    }

    fun excel(t: Template, spec: PageSpec, lang: String, sheets: Int = 1): ByteArray {
        fun l(uz: String, ru: String, en: String) = when (lang) { "ru" -> ru; "en" -> en; else -> uz }
        val sh = Sheet()
        var name = l("Varaq1", "Лист1", "Sheet1")
        when (t) {
            Template.XLS_BUDGET -> {
                name = l("Kirim-chiqim", "Доходы-расходы", "Budget")
                sh.set(0, 0, l("Kirim va chiqim hisobi", "Учёт доходов и расходов", "Income and expenses"), 1); sh.merges += "A1:F1"
                listOf(l("Sana", "Дата", "Date"), l("Izoh", "Описание", "Description"), l("Turi", "Категория", "Category"), l("Kirim", "Доход", "Income"), l("Chiqim", "Расход", "Expense"), l("Qoldiq", "Остаток", "Balance")).forEachIndexed { i, x -> sh.set(2, i, x, 2) }
                for (r in 3..32) { sh.set(r, 0, null, 8); sh.set(r, 1, null, 3); sh.set(r, 2, null, 3); sh.set(r, 3, null, 4); sh.set(r, 4, null, 4); sh.set(r, 5, "=IF(COUNT(D${r + 1}:E${r + 1})=0,\"\",SUM(D$4:D${r + 1})-SUM(E$4:E${r + 1}))", 4) }
                sh.set(33, 0, l("Jami", "Итого", "Total"), 5); sh.set(33, 1, null, 5); sh.set(33, 2, null, 5); sh.set(33, 3, "=SUM(D4:D33)", 6); sh.set(33, 4, "=SUM(E4:E33)", 6); sh.set(33, 5, "=D34-E34", 6)
                sh.widths = listOf(12.0, 30.0, 16.0, 15.0, 15.0, 16.0); sh.freeze = 3
            }
            Template.XLS_INVOICE -> {
                name = l("Hisob-faktura", "Счёт", "Invoice")
                sh.set(0, 0, l("HISOB-FAKTURA № ____", "СЧЁТ-ФАКТУРА № ____", "INVOICE No. ____"), 1); sh.merges += "A1:F1"
                sh.set(1, 0, l("Sana:", "Дата:", "Date:")); sh.set(1, 1, SimpleDateFormat("dd.MM.yyyy", Locale.US).format(Date()))
                sh.set(2, 0, l("Sotuvchi:", "Продавец:", "Seller:")); sh.set(3, 0, l("Xaridor:", "Покупатель:", "Buyer:"))
                listOf("№", l("Mahsulot yoki xizmat", "Товар или услуга", "Item or service"), l("Birlik", "Ед.", "Unit"), l("Soni", "Кол-во", "Qty"), l("Narxi", "Цена", "Price"), l("Summa", "Сумма", "Amount")).forEachIndexed { i, x -> sh.set(5, i, x, 2) }
                for (r in 6..20) { sh.set(r, 0, r - 5, 7); sh.set(r, 1, null, 3); sh.set(r, 2, null, 7); sh.set(r, 3, null, 4); sh.set(r, 4, null, 4); sh.set(r, 5, "=IF(COUNT(D${r + 1}:E${r + 1})<2,\"\",D${r + 1}*E${r + 1})", 4) }
                for (c in 0..4) sh.set(21, c, if (c == 0) l("Jami", "Итого", "Total") else null, 5); sh.set(21, 5, "=SUM(F7:F21)", 6)
                sh.set(23, 0, l("Rahbar: ____________", "Руководитель: ____________", "Director: ____________")); sh.set(23, 3, l("Bosh hisobchi: ____________", "Гл. бухгалтер: ____________", "Accountant: ____________"))
                sh.widths = listOf(11.0, 36.0, 9.0, 10.0, 14.0, 16.0); sh.freeze = 6
            }
            Template.XLS_ATTENDANCE -> {
                name = l("Davomat", "Посещаемость", "Attendance")
                val cal = Calendar.getInstance()
                val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
                val last = days + 2
                sh.set(0, 0, l("Davomat jadvali", "Табель посещаемости", "Attendance sheet") + " – " + SimpleDateFormat("MM.yyyy", Locale.US).format(cal.time), 1); sh.merges += "A1:${col(last)}1"
                sh.set(2, 0, "№", 2); sh.set(2, 1, l("F.I.Sh.", "Ф.И.О.", "Full name"), 2)
                for (d in 1..days) sh.set(2, d + 1, d, 2)
                sh.set(2, last, l("Keldi", "Явок", "Present"), 2)
                for (r in 3..27) { sh.set(r, 0, r - 2, 7); sh.set(r, 1, null, 3); for (d in 1..days) sh.set(r, d + 1, null, 7); sh.set(r, last, "=COUNTIF(C${r + 1}:${col(days + 1)}${r + 1},\"+\")", 7) }
                sh.set(28, 0, l("Belgilar: + keldi, – kelmadi, k – kasal, t – ta'til", "Обозначения: + присутствовал, – отсутствовал, б – болен, о – отпуск", "Marks: + present, – absent, s – sick, v – vacation"))
                sh.widths = listOf(5.0, 30.0) + List(days) { 3.7 } + 8.0; sh.freeze = 3
            }
            else -> {}
        }
        val n = sheets.coerceIn(1, 12)
        val files = OfficeEditor.unzip(OfficeEditor.newXlsx(name))
        files["xl/styles.xml"] = ("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\r\n$STYLES").toByteArray()
        val s1 = files.getValue("xl/worksheets/sheet1.xml").toString(Charsets.UTF_8)
        var x = s1
        if (sh.rows.isNotEmpty()) {
            val pane = if (sh.freeze > 0) "<sheetView tabSelected=\"1\" workbookViewId=\"0\"><pane ySplit=\"${sh.freeze}\" topLeftCell=\"A${sh.freeze + 1}\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView>" else null
            if (pane != null) x = x.replace("<sheetView tabSelected=\"1\" workbookViewId=\"0\"/>", pane)
            x = x.replace("<sheetData/>", "<cols>" + sh.widths.mapIndexed { i, w -> "<col min=\"${i + 1}\" max=\"${i + 1}\" width=\"$w\" customWidth=\"1\"/>" }.joinToString("") + "</cols><sheetData>" +
                sh.rows.entries.joinToString("") { (r, c) -> "<row r=\"${r + 1}\"${if (r == 0) " ht=\"24\" customHeight=\"1\"" else ""}>$c</row>" } + "</sheetData>" +
                (if (sh.merges.isEmpty()) "" else "<mergeCells count=\"${sh.merges.size}\">" + sh.merges.joinToString("") { "<mergeCell ref=\"$it\"/>" } + "</mergeCells>"))
        }
        files["xl/worksheets/sheet1.xml"] = x.toByteArray()
        if (n > 1) {
            var ct = files.getValue("[Content_Types].xml").toString(Charsets.UTF_8)
            var rel = files.getValue("xl/_rels/workbook.xml.rels").toString(Charsets.UTF_8)
            var wb = files.getValue("xl/workbook.xml").toString(Charsets.UTF_8)
            for (i in 2..n) {
                files["xl/worksheets/sheet$i.xml"] = s1.replace(" tabSelected=\"1\"", "").toByteArray()
                ct = ct.replace("</Types>", "<Override PartName=\"/xl/worksheets/sheet$i.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/></Types>")
                rel = rel.replace("</Relationships>", "<Relationship Id=\"rId${i + 10}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet$i.xml\"/></Relationships>")
                wb = wb.replace("</sheets>", "<sheet name=\"${esc(l("Varaq", "Лист", "Sheet"))}$i\" sheetId=\"$i\" r:id=\"rId${i + 10}\"/></sheets>")
            }
            files["[Content_Types].xml"] = ct.toByteArray(); files["xl/_rels/workbook.xml.rels"] = rel.toByteArray(); files["xl/workbook.xml"] = wb.toByteArray()
        }
        return OfficeEditor.pageSetup(OfficeEditor.zip(files), "xlsx", spec)
    }

    fun slides(blank: ByteArray, s: Slide): ByteArray = OfficeEditor.slideSize(blank, s.cx, s.cy)
}
