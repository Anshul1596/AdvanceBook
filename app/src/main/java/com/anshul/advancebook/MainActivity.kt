package com.anshul.advancebook

import android.app.*
import android.content.*
import android.content.res.ColorStateList
import android.database.sqlite.*
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.*

data class Entry(val id: Long, val hotel: String, val code: String, val name: String,
                 val advance: Long, val rent: Long, val medium: String)

class Db(c: Context) : SQLiteOpenHelper(c, "advances.db", null, 2) {
    override fun onCreate(d: SQLiteDatabase) {
        d.execSQL("CREATE TABLE adv(id INTEGER PRIMARY KEY, hotel TEXT, code TEXT, amount INTEGER, date TEXT)")
        onUpgrade(d, 1, 2)
    }
    override fun onUpgrade(d: SQLiteDatabase, a: Int, b: Int) {
        d.execSQL("ALTER TABLE adv ADD COLUMN name TEXT DEFAULT ''")
        d.execSQL("ALTER TABLE adv ADD COLUMN rent INTEGER DEFAULT 0")
        d.execSQL("ALTER TABLE adv ADD COLUMN medium TEXT DEFAULT 'Online'")
        d.execSQL("CREATE TABLE hotels(name TEXT UNIQUE COLLATE NOCASE)")
        listOf("Taj Hotel Rishikesh", "Anandkashi Rishikesh", "Aloha Hotel, Rishikesh").forEach {
            d.execSQL("INSERT INTO hotels VALUES(?)", arrayOf(it))
        }
        d.execSQL("UPDATE adv SET hotel='Anandkashi Rishikesh' WHERE hotel='Anand Kashi Rishikesh'")
        d.execSQL("UPDATE adv SET hotel='Aloha Hotel, Rishikesh' WHERE hotel='Aloha Hotel Rishikesh'")
    }
    fun hotels(): List<String> = readableDatabase.rawQuery("SELECT name FROM hotels ORDER BY rowid", null).use {
        val out = mutableListOf<String>(); while (it.moveToNext()) out.add(it.getString(0)); out
    }
    fun addHotel(n: String) = writableDatabase.execSQL("INSERT OR IGNORE INTO hotels VALUES(?)", arrayOf(n))
    fun save(e: Entry) {
        val v = ContentValues().apply {
            put("hotel", e.hotel); put("code", e.code); put("name", e.name)
            put("amount", e.advance); put("rent", e.rent); put("medium", e.medium)
        }
        if (e.id == 0L) { v.put("date", LocalDate.now().toString()); writableDatabase.insertOrThrow("adv", null, v) }
        else writableDatabase.update("adv", v, "id=?", arrayOf("${e.id}"))
    }
    fun delete(id: Long) { writableDatabase.delete("adv", "id=?", arrayOf("$id")) }
    fun nameOf(code: String): String? = readableDatabase.rawQuery(
        "SELECT name FROM adv WHERE code=? AND name<>'' ORDER BY id DESC LIMIT 1", arrayOf(code))
        .use { if (it.moveToFirst()) it.getString(0) else null }
    fun list(end: LocalDate): List<Entry> = readableDatabase.rawQuery(
        "SELECT id,hotel,code,name,amount,rent,medium FROM adv WHERE date BETWEEN ? AND ? ORDER BY id",
        arrayOf("${end.minusMonths(1).plusDays(1)}", "$end")).use {
        val out = mutableListOf<Entry>()
        while (it.moveToNext()) out.add(Entry(it.getLong(0), it.getString(1), it.getString(2), it.getString(3) ?: "",
            it.getLong(4), it.getLong(5), it.getString(6)))
        out
    }
}

class Cell(val value: Any?, val style: Int, val formula: String? = null)

class MainActivity : Activity() {
    private val db by lazy { Db(this) }
    private val month = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
    // Entries made after the 26th belong to the next month
    private val current = LocalDate.now().let { if (it.dayOfMonth > 26) it.plusMonths(1) else it }.withDayOfMonth(26)
    private val cycles = (0L..11L).map { current.minusMonths(it) }
    private val navy = Color.parseColor("#1F4E78")
    private val blue = Color.parseColor("#2E75B6")
    private val grey = Color.parseColor("#64748B")
    private val addNew = "+ Add another hotel"
    private var editing = 0L
    private var lastHotel = 0
    private lateinit var hotel: Spinner
    private lateinit var medium: Spinner
    private lateinit var cycle: Spinner
    private lateinit var code: EditText
    private lateinit var name: EditText
    private lateinit var advance: EditText
    private lateinit var rent: EditText
    private lateinit var saveButton: Button
    private lateinit var total: TextView
    private lateinit var rows: LinearLayout

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun shape(fill: Int, line: Int = fill) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(14).toFloat(); setStroke(dp(1), line)
    }
    private fun column(pad: Int = 0) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
    }
    private fun card() = column(16).apply {
        background = shape(Color.WHITE); elevation = dp(2).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(14), dp(10), dp(14), dp(4)) }
    }
    private fun text(s: String, size: Float = 15f, color: Int = Color.parseColor("#0F172A")) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); setPadding(0, dp(3), 0, dp(3))
    }
    private fun LinearLayout.label(s: String) = addView(text(s, 13f, grey).apply { setPadding(0, dp(10), 0, dp(4)) })
    private fun LinearLayout.input(label: String, type: Int): EditText {
        label(label)
        return EditText(this@MainActivity).apply {
            inputType = type; isSingleLine = true; textSize = 17f
            background = shape(Color.parseColor("#F8FAFC"), Color.parseColor("#CBD5E1"))
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }.also { addView(it) }
    }
    private fun LinearLayout.picker(label: String, items: List<String>, onPick: (Int) -> Unit = {}): Spinner {
        label(label)
        return Spinner(this@MainActivity).apply {
            background = shape(Color.parseColor("#F8FAFC"), Color.parseColor("#CBD5E1"))
            minimumHeight = dp(50); fill(this, items)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, i: Int, id: Long) = onPick(i)
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }.also { addView(it) }
    }
    private fun fill(s: Spinner, items: List<String>) {
        s.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)
    }
    private fun button(s: String, color: Int, action: () -> Unit) = Button(this).apply {
        text = s; isAllCaps = false; textSize = 17f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
        background = shape(color); minHeight = dp(52); stateListAnimator = null
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) }
        setOnClickListener { action() }
    }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        window.statusBarColor = navy
        val page = column().apply { setPadding(0, 0, 0, dp(32)) }
        page.addView(column(20).apply {
            setBackgroundColor(navy)
            addView(text("Advance Book", 26f, Color.WHITE).apply { typeface = Typeface.DEFAULT_BOLD })
            addView(text("New entries go to ${current.format(month)}", 14f, Color.parseColor("#BFDBFE")))
        })
        val words = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        val number = InputType.TYPE_CLASS_NUMBER
        page.addView(card().apply {
            hotel = picker("Hotel", db.hotels() + addNew) { i ->
                if (i == hotel.adapter.count - 1) newHotel() else lastHotel = i
            }
            code = input("Employee ID", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS)
            name = input("Employee name", words)
            advance = input("Advance amount (₹)", number)
            rent = input("Room rent (₹), if any", number)
            medium = picker("Payment medium", listOf("Online", "Cash"))
            saveButton = button("Save entry", blue) { save() }.also { addView(it) }
        })
        // Fill in the name when a known employee ID is typed
        code.setOnFocusChangeListener { _, focused ->
            if (!focused && name.text.isBlank()) db.nameOf(id())?.let { name.setText(it) }
        }
        page.addView(card().apply {
            cycle = picker("Month", cycles.map { it.format(month) }) { refresh() }
            total = text("", 24f, navy).apply { typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(14), 0, 0) }
            addView(total)
            addView(button("Export Excel sheet", navy) { export() })
        })
        rows = column()
        page.addView(rows)
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true; setBackgroundColor(Color.parseColor("#EEF2F7")); addView(page)
        })
        refresh()
    }

    private fun id() = code.text.toString().trim().uppercase()

    private fun newHotel() {
        hotel.setSelection(lastHotel)
        val box = EditText(this).apply { hint = "Hotel name"; isSingleLine = true }
        AlertDialog.Builder(this).setTitle("Add another hotel").setView(box)
            .setPositiveButton("Add") { _, _ ->
                val n = box.text.toString().trim()
                if (n.isNotEmpty()) {
                    db.addHotel(n)
                    fill(hotel, db.hotels() + addNew)
                    lastHotel = db.hotels().indexOfFirst { it.equals(n, true) }.coerceAtLeast(0)
                    hotel.setSelection(lastHotel)
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun save() {
        val a = advance.text.toString().toLongOrNull() ?: 0L
        val r = rent.text.toString().toLongOrNull() ?: 0L
        val n = name.text.toString().trim().ifEmpty { db.nameOf(id()) ?: "" }
        if (id().isEmpty()) { code.error = "Enter the employee ID"; return }
        if (n.isEmpty()) { name.error = "Enter the name"; return }
        if (a + r <= 0) { advance.error = "Enter advance or room rent"; return }
        db.save(Entry(editing, hotel.selectedItem.toString(), id(), n, a, r, medium.selectedItem.toString()))
        Toast.makeText(this, "Saved for $n", Toast.LENGTH_SHORT).show()
        clear(); refresh()
    }

    private fun clear() {
        editing = 0; saveButton.text = "Save entry"
        listOf(code, name, advance, rent).forEach { it.text.clear(); it.error = null }
        medium.setSelection(0); code.requestFocus()
    }

    private fun edit(e: Entry) {
        editing = e.id; saveButton.text = "Update entry"
        lastHotel = db.hotels().indexOf(e.hotel).coerceAtLeast(0); hotel.setSelection(lastHotel)
        code.setText(e.code); name.setText(e.name)
        advance.setText(e.advance.toString()); rent.setText(e.rent.toString())
        medium.setSelection(if (e.medium == "Cash") 1 else 0)
        code.requestFocus()
        (rows.parent.parent as ScrollView).smoothScrollTo(0, 0)
    }

    private fun refresh() {
        if (!::rows.isInitialized) return
        val list = db.list(cycles[cycle.selectedItemPosition.coerceAtLeast(0)])
        total.text = "₹${list.sumOf { it.advance + it.rent }}  •  ${list.size} entries"
        rows.removeAllViews()
        if (list.isEmpty()) rows.addView(text("No entries for this month yet.", 15f, grey).apply { setPadding(dp(20), dp(16), 0, 0) })
        list.reversed().forEach { e ->
            rows.addView(card().apply {
                addView(text("${e.name}  (${e.code})", 17f).apply { typeface = Typeface.DEFAULT_BOLD })
                addView(text(e.hotel, 13f, grey))
                addView(text("Advance ₹${e.advance}   Rent ₹${e.rent}   ${e.medium}", 15f, navy))
                setOnClickListener {
                    AlertDialog.Builder(this@MainActivity).setTitle(e.name)
                        .setPositiveButton("Edit") { _, _ -> edit(e) }
                        .setNegativeButton("Delete") { _, _ ->
                            AlertDialog.Builder(this@MainActivity).setMessage("Delete this entry for ${e.name}?")
                                .setPositiveButton("Delete") { _, _ -> db.delete(e.id); clear(); refresh() }
                                .setNegativeButton("Keep", null).show()
                        }.setNeutralButton("Cancel", null).show()
                }
            })
        }
    }

    private val mime = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    private fun export() {
        val end = cycles[cycle.selectedItemPosition]
        if (db.list(end).isEmpty()) { Toast.makeText(this, "Nothing to export", Toast.LENGTH_SHORT).show(); return }
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = mime
            putExtra(Intent.EXTRA_TITLE, "Advance_Deduction_and_Room_Rent_${end.format(month).replace(' ', '_')}.xlsx")
        }, 1)
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        val uri = data?.data ?: return
        if (req != 1 || res != RESULT_OK) return
        try {
            val end = cycles[cycle.selectedItemPosition]
            contentResolver.openOutputStream(uri, "wt")!!.use { writeXlsx(ZipOutputStream(it), db.list(end), end.format(month)) }
            AlertDialog.Builder(this).setMessage("Excel sheet saved.")
                .setPositiveButton("Share") { _, _ ->
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = mime; putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = ClipData.newRawUri("", uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }, "Share sheet"))
                }.setNegativeButton("Done", null).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    // Styles: 1 title, 2 header, 3 text, 4 centred, 5 amount, 6 total
    private fun writeXlsx(zip: ZipOutputStream, list: List<Entry>, label: String) {
        val xml = StringBuilder()
        val merges = mutableListOf<String>()
        var r = 2
        fun row(cells: List<Cell>, first: Char = 'A') {
            xml.append("<row r=\"$r\">")
            cells.forEachIndexed { i, c ->
                val at = "${first + i}$r"
                val v = c.value
                xml.append(when {
                    c.formula != null -> "<c r=\"$at\" s=\"${c.style}\"><f>${c.formula}</f><v>$v</v></c>"
                    v is Number -> "<c r=\"$at\" s=\"${c.style}\"><v>$v</v></c>"
                    else -> "<c r=\"$at\" s=\"${c.style}\" t=\"inlineStr\"><is><t>${esc(v?.toString() ?: "")}</t></is></c>"
                })
            }
            xml.append("</row>"); r++
        }
        fun title(s: String) {
            merges.add("A$r:H$r"); row(listOf(Cell(s, 1)) + List(7) { Cell(null, 1) }); r++
        }
        val summary = mutableListOf<Triple<String, Int, Long>>()
        db.hotels().forEach { h ->
            // One line per employee
            val people = list.filter { it.hotel == h }.groupBy { it.code }.values
            if (people.isEmpty()) return@forEach
            val hasAdvance = people.any { p -> p.any { it.advance > 0 } }
            val hasRent = people.any { p -> p.any { it.rent > 0 } }
            val kind = if (hasAdvance && hasRent) "Room Rent & Advance" else if (hasRent) "Room Rent" else "Advance"
            title("$h ($kind) - $label")
            row(listOf("S.No", "EmpCode", "Name", "Advance Amount", "Room Rent", "Total Amount", "Remark", "Medium").map { Cell(it, 2) })
            val start = r
            var sumA = 0L
            var sumR = 0L
            people.forEachIndexed { i, p ->
                val a = p.sumOf { it.advance }
                val rt = p.sumOf { it.rent }
                sumA += a; sumR += rt
                val c = p.first().code
                val empCode: Any = if (c.length <= 15 && !c.startsWith("0")) c.toLongOrNull() ?: c else c
                val remark = if (a > 0 && rt > 0) "Room Rent & Advance" else if (rt > 0) "Room Rent" else "Advance"
                row(listOf(Cell(i + 1, 4), Cell(empCode, 3), Cell(p.last().name, 3), Cell(a, 5), Cell(rt, 5),
                    Cell(a + rt, 5, "D$r+E$r"), Cell(remark, 3), Cell(p.map { it.medium }.distinct().joinToString(" / "), 4)))
            }
            val last = r - 1
            summary.add(Triple(h, r, sumA + sumR))
            row(listOf(Cell(null, 6), Cell(null, 6), Cell("Total", 6), Cell(sumA, 6, "SUM(D$start:D$last)"),
                Cell(sumR, 6, "SUM(E$start:E$last)"), Cell(sumA + sumR, 6, "SUM(F$start:F$last)"), Cell(null, 6), Cell(null, 6)))
            r += 2
        }
        title("Total Summary")
        row(listOf("S. No", "Hotel Name", "Amount").map { Cell(it, 2) }, 'B')
        val start = r
        summary.forEachIndexed { i, (h, line, sum) -> row(listOf(Cell(i + 1, 4), Cell(h, 3), Cell(sum, 5, "F$line")), 'B') }
        merges.add("B$r:C$r")
        row(listOf(Cell("TOTAL", 6), Cell(null, 6), Cell(summary.sumOf { it.third }, 6, "SUM(D$start:D${r - 1})")), 'B')

        val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val pkg = "http://schemas.openxmlformats.org/package/2006/relationships"
        val ct = "application/vnd.openxmlformats-officedocument.spreadsheetml"
        fun put(path: String, body: String) {
            zip.putNextEntry(ZipEntry(path)); zip.write(body.toByteArray()); zip.closeEntry()
        }
        put("[Content_Types].xml", """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="$ct.sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="$ct.styles+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="$ct.worksheet+xml"/></Types>""")
        put("_rels/.rels", """<Relationships xmlns="$pkg"><Relationship Id="rId1" Type="$rel/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
        put("xl/workbook.xml", """<workbook xmlns="$main" xmlns:r="$rel"><sheets><sheet name="Sheet1" sheetId="1" r:id="rId1"/></sheets></workbook>""")
        put("xl/_rels/workbook.xml.rels", """<Relationships xmlns="$pkg"><Relationship Id="rId1" Type="$rel/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="$rel/styles" Target="styles.xml"/></Relationships>""")
        fun xf(font: Int, fillId: Int, border: Int, num: Int, align: String) =
            """<xf numFmtId="$num" fontId="$font" fillId="$fillId" borderId="$border" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="$align" vertical="center"/></xf>"""
        fun solid(c: String) = """<fill><patternFill patternType="solid"><fgColor rgb="$c"/></patternFill></fill>"""
        fun font(size: Int, extra: String = "") = """<font>$extra<sz val="$size"/><name val="Calibri"/></font>"""
        val white = """<b/><color rgb="FFFFFFFF"/>"""
        put("xl/styles.xml", """<styleSheet xmlns="$main"><fonts count="4">${font(11)}${font(14, white)}${font(11, white)}${font(11, "<b/>")}</fonts><fills count="4"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill>${solid("FF1F4E78")}${solid("FF2E75B6")}</fills><borders count="2"><border/><border><left style="thin"/><right style="thin"/><top style="thin"/><bottom style="thin"/></border></borders><cellStyleXfs count="1"><xf/></cellStyleXfs><cellXfs count="7">${xf(0, 0, 0, 0, "general")}${xf(1, 2, 0, 0, "center")}${xf(2, 3, 1, 0, "center")}${xf(0, 0, 1, 0, "left")}${xf(0, 0, 1, 0, "center")}${xf(0, 0, 1, 3, "center")}${xf(3, 0, 1, 3, "center")}</cellXfs></styleSheet>""")
        val cols = listOf(6, 10, 26, 15, 12, 13, 22, 10).mapIndexed { i, w ->
            """<col min="${i + 1}" max="${i + 1}" width="$w" customWidth="1"/>""" }.joinToString("")
        put("xl/worksheets/sheet1.xml", """<worksheet xmlns="$main"><sheetPr><pageSetUpPr fitToPage="1"/></sheetPr><cols>$cols</cols><sheetData>$xml</sheetData><mergeCells count="${merges.size}">${merges.joinToString("") { "<mergeCell ref=\"$it\"/>" }}</mergeCells><pageSetup paperSize="9" fitToHeight="0"/></worksheet>""")
        zip.finish()
    }
}
