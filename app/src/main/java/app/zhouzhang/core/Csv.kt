package app.zhouzhang.core

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

object Csv {

    fun parse(text: String): List<List<String>> =
        parse(text, Limits.MAX_ROWS, Limits.MAX_CELLS, Limits.MAX_CELL_CHARS)

    fun parse(text: String, maxRows: Int, maxCells: Int, maxCellChars: Int): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        var cells = 0
        val n = text.length

        fun endCell() {
            row.add(sb.toString())
            sb.clear()
            if (++cells > maxCells) throw InputTooLargeException("单元格数量超过 $maxCells，已中止")
        }

        while (i < n) {
            val c = text[i]
            if (inQuotes) {
                when {
                    c == '"' && i + 1 < n && text[i + 1] == '"' -> {
                        if (sb.length < maxCellChars) sb.append('"')
                        i++
                    }
                    c == '"' && (i + 1 >= n || text[i + 1] == ',' ||
                            text[i + 1] == '\n' || text[i + 1] == '\r') -> {
                        inQuotes = false
                    }
                    else -> if (sb.length < maxCellChars) sb.append(c)
                }
            } else {
                when {
                    c == '"' && sb.isEmpty() -> inQuotes = true
                    c == ',' -> endCell()
                    c == '\r' -> {  }
                    c == '\n' -> {
                        endCell()
                        rows.add(row)
                        if (rows.size > maxRows) throw InputTooLargeException("行数超过 $maxRows，已中止")
                        row = ArrayList()
                    }
                    else -> if (sb.length < maxCellChars) sb.append(c)
                }
            }
            i++
        }

        if (sb.isNotEmpty() || row.isNotEmpty()) {
            row.add(sb.toString())
            rows.add(row)
            if (rows.size > maxRows) throw InputTooLargeException("行数超过 $maxRows，已中止")
        }
        return rows
    }

    data class Decoded(val text: String, val encoding: String)

    fun decode(bytes: ByteArray): Decoded {
        return try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val text = decoder.decode(ByteBuffer.wrap(bytes)).toString()
            Decoded(text.removePrefix("\uFEFF"), "UTF-8")
        } catch (e: CharacterCodingException) {
            Decoded(String(bytes, Charset.forName("GB18030")), "GB18030")
        }
    }
}
