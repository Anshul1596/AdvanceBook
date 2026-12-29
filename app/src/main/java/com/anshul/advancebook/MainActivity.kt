package com.anshul.advancebook

import android.app.*
import android.content.*
import android.database.sqlite.*
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.zip.*

val HOTELS = listOf("Taj Hotel Rishikesh", "Aloha Hotel Rishikesh", "Anand Kashi Rishikesh")

data class Entry(val id: Long, val hotel: String, val code: String, val amount: Long, val date: String)

class Db(c: Context) : SQLiteOpenHelper(c, "advances.db", null, 1) {
    override fun onCreate(d: SQLiteDatabase) = d.execSQL(
        "CREATE TABLE adv(id INTEGER PRIMARY KEY, hotel TEXT, code TEXT, amount INTEGER, date TEXT)")
    override fun onUpgrade(d: SQLiteDatabase, a: Int, b: Int) {}
    fun add(hotel: String, code: String, amount: Long, date: LocalDate) {
        writableDatabase.insertOrThrow("adv", null, ContentValues().apply {
            put("hotel", hotel); put("code", code); put("amount", amount); put("date", date.toString())
        })
    }
    fun delete(id: Long) { writableDatabase.delete("adv", "id=?", arrayOf("$id")) }
    fun list(from: LocalDate, to: LocalDate, hotel: String?): List<Entry> {
        val out = mutableListOf<Entry>()
        readableDatabase.rawQuery(
            "SELECT id,hotel,code,amount,date FROM adv WHERE date BETWEEN ? AND ? ORDER BY date DESC, id DESC",
            arrayOf("$from", "$to")).use {
            while (it.moveToNext()) out.add(Entry(it.getLong(0), it.getString(1), it.getString(2), it.getLong(3), it.getString(4)))
        }
        return out.filter { hotel == null || it.hotel == hotel }
    }
}

class MainActivity : Activity() {
    private val db by lazy { Db(this) }
    private val nice = DateTimeFormatter.ofPattern("d MMM yyyy")
    private val month = DateTimeFormatter.ofPattern("MMMM yyyy")
    private var date = LocalDate.now()
    // A month's sheet covers 27th of the previous month to the 26th
    private val current = LocalDate.now().let { if (it.dayOfMonth > 26) it.plusMonths(1) else it }.withDayOfMonth(26)
    private val cycles = (0L..11L).map { current.minusMonths(it) }
    private lateinit var hotel: Spinner
    private lateinit var cycle: Spinner
    private lateinit var filter: Spinner
    private lateinit var total: TextView
    private lateinit var rows: LinearLayout
    private val green = Color.rgb(20, 83, 72)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun text(s: String, size: Float = 16f) = TextView(this).apply {
        text = s; textSize = size; setPadding(0, dp(10), 0, dp(4))
    }
    private fun button(s: String, action: () -> Unit) = Button(this).apply {
        text = s; isAllCaps = false; textSize = 17f; minHeight = dp(52)
        setTextColor(Color.WHITE); backgroundTintList = android.content.res.ColorStateList.valueOf(green)
        setOnClickListener { action() }
    }
    private fun spinner(items: List<String>, onPick: () -> Unit = {}) = Spinner(this).apply {
        adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, items)
        minimumHeight = dp(48)
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, i: Int, id: Long) = onPick()
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(32)) }
        hotel = spinner(HOTELS)
        val code = EditText(this).apply { hint = "Employee code"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS; isSingleLine = true }
        val amount = EditText(this).apply { hint = "Amount (₹)"; inputType = InputType.TYPE_CLASS_NUMBER; textSize = 24f }
        lateinit var dateButton: Button
        dateButton = button("Date: ${date.format(nice)}") {
            DatePickerDialog(this, { _, y, m, d ->
                date = LocalDate.of(y, m + 1, d); dateButton.text = "Date: ${date.format(nice)}"
            }, date.year, date.monthValue - 1, date.dayOfMonth).show()
        }
        val save = button("Save advance") {
            val c = code.text.toString().trim().uppercase()
            val a = amount.text.toString().toLongOrNull() ?: 0L
            if (c.isEmpty()) code.error = "Enter the employee code"
            else if (a <= 0) amount.error = "Enter an amount"
            else {
                db.add(HOTELS[hotel.selectedItemPosition], c, a, date)
                Toast.makeText(this, "Saved ₹$a for $c", Toast.LENGTH_SHORT).show()
                code.text.clear(); amount.text.clear(); code.requestFocus(); refresh()
            }
        }
        cycle = spinner(cycles.map { it.format(month) }) { refresh() }
        filter = spinner(listOf("All hotels") + HOTELS) { refresh() }
        total = text("", 22f).apply { setTextColor(green) }
        rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listOf(text("Advance Book", 28f), text("Hotel"), hotel, code, amount, dateButton, save,
            text("Show and export"), cycle, filter, total, button("Export to Excel") { export() },
            text("Press and hold an entry to delete it", 13f), rows).forEach { page.addView(it) }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(page) })
    }

    private fun from(end: LocalDate) = end.minusMonths(1).plusDays(1)
    private fun selected(): List<Entry> {
        val end = cycles[cycle.selectedItemPosition.coerceAtLeast(0)]
        val f = filter.selectedItemPosition
        return db.list(from(end), end, if (f > 0) HOTELS[f - 1] else null)
    }

    private fun refresh() {
        if (!::rows.isInitialized || !::total.isInitialized) return
        val list = selected()
        total.text = "Total ₹${list.sumOf { it.amount }}"
        rows.removeAllViews()
        if (list.isEmpty()) rows.addView(text("No advances in this period yet."))
        list.forEach { e ->
            rows.addView(text("${e.code}    ₹${e.amount}\n${LocalDate.parse(e.date).format(nice)}, ${e.hotel}").apply {
                setOnLongClickListener {
                    AlertDialog.Builder(this@MainActivity).setMessage("Delete ₹${e.amount} for ${e.code}?")
                        .setPositiveButton("Delete") { _, _ -> db.delete(e.id); refresh() }
                        .setNegativeButton("Keep", null).show()
                    true
                }
            })
        }
    }

    private fun export() {
        if (selected().isEmpty()) { Toast.makeText(this, "Nothing to export for this period", Toast.LENGTH_SHORT).show(); return }
        val end = cycles[cycle.selectedItemPosition]
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            putExtra(Intent.EXTRA_TITLE, "Advance_${end.format(DateTimeFormatter.ofPattern("MMMM_yyyy"))}.xlsx")
        }, 1)
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        val uri: Uri = data?.data ?: return
        if (req != 1 || res != RESULT_OK) return
        try {
            val list = selected()
            val sum = list.sumOf { it.amount }
            val title = "Advance deduction: ${cycles[cycle.selectedItemPosition].format(month)}"
            val summary = mutableListOf<List<Any>>(listOf(title), listOf("Hotel", "Employee Code", "Total Advance"))
            list.groupBy { it.hotel to it.code }.toList()
                .sortedWith(compareBy({ it.first.first }, { it.first.second }))
                .forEach { (k, v) -> summary.add(listOf(k.first, k.second, v.sumOf { it.amount })) }
            summary.add(listOf("", "Grand Total", sum))
            val all = mutableListOf<List<Any>>(listOf("Date", "Hotel", "Employee Code", "Amount"))
            list.reversed().forEach { all.add(listOf(LocalDate.parse(it.date).format(nice), it.hotel, it.code, it.amount)) }
            contentResolver.openOutputStream(uri, "wt")!!.use { writeXlsx(ZipOutputStream(it), summary, all) }
            AlertDialog.Builder(this).setMessage("Excel sheet saved.")
                .setPositiveButton("Share") { _, _ ->
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = ClipData.newRawUri("", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }, "Share sheet"))
                }.setNegativeButton("Done", null).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    private fun sheet(rows: List<List<Any>>) =
        """<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><cols><col min="1" max="4" width="24" customWidth="1"/></cols><sheetData>""" +
        rows.joinToString("") { r -> "<row>" + r.joinToString("") {
            if (it is Long) "<c><v>$it</v></c>" else "<c t=\"inlineStr\"><is><t>${esc(it.toString())}</t></is></c>"
        } + "</row>" } + "</sheetData></worksheet>"

    private fun writeXlsx(zip: ZipOutputStream, summary: List<List<Any>>, all: List<List<Any>>) {
        val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val pkg = "http://schemas.openxmlformats.org/package/2006/relationships"
        val ct = "application/vnd.openxmlformats-officedocument.spreadsheetml"
        fun put(name: String, body: String) {
            zip.putNextEntry(ZipEntry(name)); zip.write(body.toByteArray()); zip.closeEntry()
        }
        put("[Content_Types].xml", """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="$ct.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="$ct.worksheet+xml"/><Override PartName="/xl/worksheets/sheet2.xml" ContentType="$ct.worksheet+xml"/></Types>""")
        put("_rels/.rels", """<Relationships xmlns="$pkg"><Relationship Id="rId1" Type="$rel/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
        put("xl/workbook.xml", """<workbook xmlns="$main" xmlns:r="$rel"><sheets><sheet name="Deductions" sheetId="1" r:id="rId1"/><sheet name="All entries" sheetId="2" r:id="rId2"/></sheets></workbook>""")
        put("xl/_rels/workbook.xml.rels", """<Relationships xmlns="$pkg"><Relationship Id="rId1" Type="$rel/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="$rel/worksheet" Target="worksheets/sheet2.xml"/></Relationships>""")
        put("xl/worksheets/sheet1.xml", sheet(summary))
        put("xl/worksheets/sheet2.xml", sheet(all))
        zip.finish()
    }
}
