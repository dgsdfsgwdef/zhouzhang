package app.zhouzhang.core

import java.io.ByteArrayOutputStream
import java.io.InputStream

object Limits {

    const val MAX_INPUT_BYTES = 32L * 1024 * 1024

    const val MAX_ENTRY_BYTES = 24L * 1024 * 1024

    const val MAX_ZIP_ENTRIES = 4096

    const val MAX_ROWS = 200_000

    const val MAX_COLUMNS = 512

    const val MAX_CELLS = 1_000_000

    const val MAX_CELL_CHARS = 8_192
}

class InputTooLargeException(message: String) : Exception(message)

fun InputStream.readCapped(max: Long): ByteArray {
    val out = ByteArrayOutputStream(minOf(max, 64L * 1024).toInt())
    val buf = ByteArray(8 * 1024)
    var total = 0L
    while (true) {
        val n = read(buf)
        if (n < 0) break
        total += n
        if (total > max) throw InputTooLargeException("解压后超过 ${max / 1024 / 1024} MB，已中止")
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}
