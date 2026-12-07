package com.panl.installer.core

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

/**
 * 从 APK 里读 AndroidManifest 的几个关键字段（二进制 XML 解析）。
 *
 * 为什么需要它：**分片（split）APK** 在 ColorOS 17 上连
 * `PackageManager.getPackageArchiveInfo()` 都解析不出来（返回 null），
 * 于是界面上只能报「不是有效的安装包」。实际上这些包本身没坏 ——
 * 它们的 manifest 里没有 `<application>`，是主包的一部分
 * （小布助手更新时甩过来的 6 个 Qigsaw 插件就是这种）。
 *
 * 这里只做最小实现：定位 `AndroidManifest.xml` 条目，解析字符串池，
 * 然后取 `<manifest>` 元素上的 package / split / versionName / versionCode 四个属性。
 * 不解析资源引用、不处理 `<application>` 的任何内容 —— 那部分交给 PackageManager。
 */
internal object AxmlManifest {

    data class Info(
        val packageName: String,
        /** 分片名；主包（完整安装包）这里是 null。 */
        val split: String?,
        val versionName: String?,
        val versionCode: Long?
    ) {
        /** manifest 里没有 application 元素时 PackageManager 会拒解析，这里用 split 判断。 */
        val isSplit: Boolean get() = !split.isNullOrBlank()
    }

    fun read(apk: File): Info? = runCatching {
        ZipFile(apk).use { zf ->
            val entry = zf.getEntry("AndroidManifest.xml") ?: return null
            val bytes = zf.getInputStream(entry).use { it.readBytes() }
            parse(bytes)
        }
    }.getOrNull()

    // ---- AXML 常量 ----
    private const val RES_STRING_POOL = 0x0001
    private const val RES_XML_START_ELEMENT = 0x0102
    private const val TYPE_STRING = 0x03
    private const val UTF8_FLAG = 0x100

    private fun parse(data: ByteArray): Info? {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        if (data.size < 8) return null
        // 文件头：0x00080003 + 文件大小
        if (buf.getShort(0).toInt() and 0xFFFF != 0x0003) return null

        var strings: List<String>? = null
        var p = 8
        while (p + 8 <= data.size) {
            val type = buf.getShort(p).toInt() and 0xFFFF
            val headerSize = buf.getShort(p + 2).toInt() and 0xFFFF
            val size = buf.getInt(p + 4)
            if (size <= 0 || p + size > data.size) break

            when (type) {
                RES_STRING_POOL -> strings = readStringPool(buf, p)
                RES_XML_START_ELEMENT -> {
                    val info = readStartElement(buf, p, headerSize, strings ?: readStringPool(buf, 8) ?: return null)
                    // 只看第一个 <manifest>
                    if (info != null) return info
                }
            }
            p += size
        }
        return null
    }

    /** 读字符串池，返回索引 -> 字符串。 */
    private fun readStringPool(buf: ByteBuffer, start: Int): List<String>? {
        val count = buf.getInt(start + 8)
        val flags = buf.getInt(start + 16)
        val stringsStart = buf.getInt(start + 20)
        if (count <= 0 || count > 100_000) return null
        val utf8 = (flags and UTF8_FLAG) != 0
        val offsetsAt = start + 28
        val base = start + stringsStart

        val out = ArrayList<String>(count)
        for (i in 0 until count) {
            val off = base + buf.getInt(offsetsAt + i * 4)
            out += if (utf8) readUtf8(buf, off) else readUtf16(buf, off)
        }
        return out
    }

    private fun readUtf8(buf: ByteBuffer, at: Int): String {
        var p = at
        // 先读 UTF-16 长度（1-2 字节），再读 UTF-8 字节长度
        p += if (buf.get(p).toInt() and 0x80 != 0) 2 else 1
        var len = buf.get(p).toInt() and 0xFF
        if (len and 0x80 != 0) {
            len = ((len and 0x7F) shl 8) or (buf.get(p + 1).toInt() and 0xFF)
            p += 2
        } else {
            p += 1
        }
        val bytes = ByteArray(len)
        for (i in 0 until len) bytes[i] = buf.get(p + i)
        return String(bytes, Charsets.UTF_8)
    }

    private fun readUtf16(buf: ByteBuffer, at: Int): String {
        var p = at
        var len = buf.getShort(p).toInt() and 0xFFFF
        if (len and 0x8000 != 0) {
            len = ((len and 0x7FFF) shl 16) or (buf.getShort(p + 2).toInt() and 0xFFFF)
            p += 2
        }
        p += 2
        val bytes = ByteArray(len * 2)
        for (i in bytes.indices) bytes[i] = buf.get(p + i)
        return String(bytes, Charsets.UTF_16LE)
    }

    /** 读 <manifest> 的开始标签；不是 manifest 就返回 null。 */
    private fun readStartElement(
        buf: ByteBuffer,
        start: Int,
        headerSize: Int,
        strings: List<String>
    ): Info? {
        var p = start + headerSize
        // ResXMLTree_attrExt：ns(4) name(4) attributeStart(2) attributeSize(2) attributeCount(2) idIndex(2) classIndex(2) styleIndex(2)
        val nameIdx = buf.getInt(p + 4)
        val name = strings.getOrNull(nameIdx) ?: return null
        if (name != "manifest") return null

        val attrCount = buf.getShort(p + 12).toInt() and 0xFFFF
        val attrStart = buf.getShort(p + 8).toInt() and 0xFFFF
        var a = start + headerSize + attrStart

        var pkg: String? = null
        var split: String? = null
        var versionName: String? = null
        var versionCode: Long? = null

        for (i in 0 until attrCount) {
            val nameI = buf.getInt(a + 4)
            val rawValue = buf.getInt(a + 8)
            val dataType = buf.get(a + 15).toInt() and 0xFF
            val data = buf.getInt(a + 16)
            val attrName = strings.getOrNull(nameI)
            val value: String? = when {
                rawValue >= 0 -> strings.getOrNull(rawValue)
                dataType == TYPE_STRING -> strings.getOrNull(data)
                else -> null
            }
            when (attrName) {
                "package" -> pkg = value
                "split" -> split = value
                "versionName" -> versionName = value
                // versionCode 是整数，不是字符串
                "versionCode" -> versionCode = if (dataType == TYPE_STRING && value != null) {
                    value.toLongOrNull()
                } else {
                    data.toLong() and 0xFFFFFFFFL
                }
            }
            a += 20
        }
        if (pkg.isNullOrBlank()) return null
        return Info(pkg, split, versionName, versionCode)
    }
}
