package app.zhouzhang.core

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

object Xlsx {

    private const val SHARED = "xl/sharedStrings.xml"

    fun read(bytes: ByteArray): List<List<String>> {
        if (bytes.size > Limits.MAX_INPUT_BYTES) {
            throw InputTooLargeException("表格文件超过 ${Limits.MAX_INPUT_BYTES / 1024 / 1024} MB")
        }

        var sharedBytes: ByteArray? = null
        var sheetBytes: ByteArray? = null
        var entries = 0

        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                if (++entries > Limits.MAX_ZIP_ENTRIES) {
                    throw InputTooLargeException("压缩包条目过多，已中止")
                }
                when {
                    e.name == SHARED -> sharedBytes = zis.readCapped(Limits.MAX_ENTRY_BYTES)
                    sheetBytes == null &&
                            e.name.startsWith("xl/worksheets/sheet") && e.name.endsWith(".xml") ->
                        sheetBytes = zis.readCapped(Limits.MAX_ENTRY_BYTES)
                }
                e = zis.nextEntry
            }
        }

        val sheet = sheetBytes ?: return emptyList()
        val shared = sharedBytes?.let { readShared(it) } ?: emptyList()
        return readSheet(sheet, shared)
    }

    private fun parser(input: InputStream): XmlPullParser {
        val f = XmlPullParserFactory.newInstance()
        f.isNamespaceAware = false
        val p = f.newPullParser()
        p.setInput(input, null)
        return p
    }

    private fun rejectDoctype(bytes: ByteArray) {
        val n = minOf(bytes.size, 8 * 1024)
        val head = String(bytes, 0, n, Charsets.ISO_8859_1).uppercase()
        if (head.contains("<!DOCTYPE") || head.contains("<!ENTITY")) {
            throw IllegalArgumentException("xlsx 中出现 DTD 声明，拒绝解析")
        }
    }

    private fun readShared(bytes: ByteArray): List<String> {
        rejectDoctype(bytes)
        val out = ArrayList<String>()
        val p = parser(ByteArrayInputStream(bytes))
        val sb = StringBuilder()
        var inSi = false
        var inT = false
        while (p.eventType != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "si" -> { inSi = true; sb.setLength(0) }
                    "t" -> inT = true
                }
                XmlPullParser.TEXT -> if (inSi && inT && sb.length < Limits.MAX_CELL_CHARS) sb.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "t" -> inT = false
                    "si" -> { inSi = false; out.add(sb.toString()) }
                }
            }
            p.next()
        }
        return out
    }

    private fun readSheet(input: ByteArray, shared: List<String>): List<List<String>> {
        rejectDoctype(input)
        val rows = ArrayList<List<String>>()
        val p = parser(ByteArrayInputStream(input))

        var row: ArrayList<String>? = null
        var ref: String? = null
        var type: String? = null
        val sb = StringBuilder()
        var inV = false
        var inT = false
        var cells = 0

        while (p.eventType != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "row" -> {
                        if (rows.size >= Limits.MAX_ROWS) {
                            throw InputTooLargeException("表格行数超过 ${Limits.MAX_ROWS} 行")
                        }
                        row = ArrayList()
                    }
                    "c" -> {
                        ref = p.getAttributeValue(null, "r")
                        type = p.getAttributeValue(null, "t")
                        sb.setLength(0)
                    }
                    "v" -> inV = true
                    "t" -> inT = true
                }

                XmlPullParser.TEXT -> if ((inV || inT) && sb.length < Limits.MAX_CELL_CHARS) sb.append(p.text)

                XmlPullParser.END_TAG -> when (p.name) {
                    "v" -> inV = false
                    "t" -> inT = false
                    "c" -> {
                        val r = row
                        val rf = ref
                        if (r != null && rf != null) {
                            val value = when (type) {
                                "s" -> sb.toString().trim().toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
                                else -> sb.toString()
                            }
                            val idx = colIndex(rf)
                            if (idx >= Limits.MAX_COLUMNS) {
                                throw InputTooLargeException("表格列号 $rf 超出上限，文件已损坏或经过构造")
                            }
                            val pad = idx - r.size
                            if (pad > 0) {
                                cells += pad
                                if (cells > Limits.MAX_CELLS) {
                                    throw InputTooLargeException("表格单元格数量异常，已中止")
                                }
                                while (r.size < idx) r.add("")
                            }
                            if (r.size == idx) { r.add(value); cells++ } else r[idx] = value
                        }
                        ref = null
                        type = null
                    }
                    "row" -> {
                        row?.let { rows.add(it) }
                        row = null
                    }
                }
            }
            p.next()
        }
        return rows
    }

    private fun colIndex(ref: String): Int {
        var n = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                n = n * 26 + (ch - 'A' + 1)
                if (n > Limits.MAX_COLUMNS * 26) return Limits.MAX_COLUMNS
            } else break
        }
        return (n - 1).coerceAtLeast(0)
    }
}
