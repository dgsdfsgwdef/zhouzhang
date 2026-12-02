package app.zhouzhang.core

import net.lingala.zip4j.io.inputstream.ZipInputStream as Zip4jInput
import java.io.ByteArrayInputStream

class NeedPasswordException(message: String) : Exception(message)

object ZipUtil {

    data class Entry(val name: String, val bytes: ByteArray)

    fun isZip(bytes: ByteArray): Boolean =
        bytes.size > 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

    fun extractFirst(bytes: ByteArray, password: String?): Entry {
        if (bytes.size > Limits.MAX_INPUT_BYTES) {
            throw InputTooLargeException("压缩包超过 ${Limits.MAX_INPUT_BYTES / 1024 / 1024} MB")
        }

        var entries = 0
        try {
            Zip4jInput(ByteArrayInputStream(bytes), password?.toCharArray()).use { zis ->
                var e = zis.nextEntry
                while (e != null) {
                    if (++entries > Limits.MAX_ZIP_ENTRIES) {
                        throw InputTooLargeException("压缩包条目过多，已中止")
                    }

                    val name = e.fileName
                    val wanted = !e.isDirectory &&
                            (name.endsWith(".csv", true) || name.endsWith(".xlsx", true))

                    if (wanted) {
                        if (e.uncompressedSize > Limits.MAX_ENTRY_BYTES) {
                            throw InputTooLargeException("压缩包内文件解压后超过上限，已中止")
                        }
                        return Entry(name, zis.readCapped(Limits.MAX_ENTRY_BYTES))
                    }
                    e = zis.nextEntry
                }
            }
        } catch (ex: InputTooLargeException) {
            throw ex
        } catch (ex: Exception) {
            throw if (password.isNullOrEmpty()) {
                NeedPasswordException("这个账单压缩包有密码，请输入解压密码")
            } else {
                NeedPasswordException("密码不对，再试一次")
            }
        }
        throw IllegalStateException("压缩包里没找到 CSV 或 XLSX 文件")
    }
}
