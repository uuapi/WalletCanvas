package com.uuapi.walletcanvas.hook

import java.io.File
import java.net.URLDecoder
import java.util.zip.ZipFile

/**
 * Minimal DEX reader used by the runtime auto-probe. It never hardcodes obfuscated class names:
 * candidates are recognised purely by structure — a fluent image-request builder that has model
 * setters accepting Object and String (both returning the builder itself) and an ImageView
 * target method, plus the Bitmap / Drawable setters Glide's RequestBuilder carries. On Google
 * Wallet 26.46 (R8-obfuscated Glide) the strict filter matches exactly one class out of 53k.
 */
object DexClasses {
    data class Candidates(val strict: List<String>, val relaxed: List<String>)

    private const val ACC_PUBLIC = 0x1
    private const val ACC_INTERFACE = 0x200
    private const val ACC_ABSTRACT = 0x400
    private const val OBJ = "Ljava/lang/Object;"
    private const val STR = "Ljava/lang/String;"
    private const val BITMAP = "Landroid/graphics/Bitmap;"
    private const val DRAWABLE = "Landroid/graphics/drawable/Drawable;"
    private const val IMAGE_VIEW = "Landroid/widget/ImageView;"
    private val DEX_NAME = Regex("""classes\d*\.dex""")

    /** APK paths backing this process. ClassLoader zip resources need no hidden API; the maps
     *  file is a fallback when a loader does not expose resources. */
    fun apkPaths(classLoader: ClassLoader): List<String> {
        val found = linkedSetOf<String>()
        for (name in arrayOf("AndroidManifest.xml", "classes.dex")) {
            val urls = runCatching { classLoader.getResources(name) }.getOrNull() ?: continue
            while (urls.hasMoreElements()) {
                val url = urls.nextElement().toString()
                val file = when {
                    url.startsWith("jar:") -> url.removePrefix("jar:").substringBefore('!')
                    url.startsWith("file:") -> url.removePrefix("file:").substringBefore('!')
                    else -> continue
                }
                val path = runCatching { URLDecoder.decode(file, "UTF-8") }.getOrDefault(file)
                if (path.endsWith(".apk") && File(path).isFile) found += path
            }
        }
        if (found.isEmpty()) {
            runCatching {
                val regex = Regex("""(/[^\s:]+\.apk)""")
                File("/proc/self/maps").forEachLine { line ->
                    regex.find(line)?.groupValues?.get(1)?.let { if (File(it).isFile) found += it }
                }
            }
        }
        return found.toList()
    }

    /** Scans every classes*.dex in [apkPath]; descriptor sets are merged across dex files. */
    fun findCandidates(apkPath: String): Candidates {
        val strict = linkedSetOf<String>()
        val relaxed = linkedSetOf<String>()
        ZipFile(apkPath).use { zip ->
            zip.entries().asSequence().filter { DEX_NAME.matches(it.name) }.forEach { entry ->
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                runCatching { Dex(bytes).scan(strict, relaxed) }
            }
        }
        return Candidates(strict.toList(), relaxed.toList())
    }

    /** "Lpkg/Name;" -> "pkg.Name" (null for arrays / primitives). */
    fun descriptorToName(descriptor: String): String? =
        if (descriptor.length > 2 && descriptor.startsWith("L") && descriptor.endsWith(";")) {
            descriptor.substring(1, descriptor.length - 1).replace('/', '.')
        } else null

    private class Dex(private val b: ByteArray) {
        private var pos = 0
        private var stringIdsOff = 0
        private var typeIdsOff = 0
        private var protoIdsOff = 0
        private var methodIdsOff = 0
        private val strings = HashMap<Int, String>(2048)
        private val protoParams = HashMap<Int, List<String>>(256)
        private val protoRet = HashMap<Int, String>(256)

        private fun u16(o: Int): Int = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
        private fun u32(o: Int): Int = (b[o].toInt() and 0xFF) or
            ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or
            ((b[o + 3].toInt() and 0xFF) shl 24)

        /** Reads an unsigned LEB128 at [pos] and advances it. */
        private fun uleb(): Int {
            var result = 0
            var shift = 0
            while (true) {
                val c = b[pos++].toInt() and 0xFF
                result = result or ((c and 0x7F) shl shift)
                if (c and 0x80 == 0) break
                shift += 7
            }
            return result
        }

        private fun string(idx: Int): String {
            strings[idx]?.let { return it }
            var o = u32(stringIdsOff + idx * 4)
            while (b[o].toInt() and 0x80 != 0) o++
            o++
            var end = o
            while (b[end].toInt() != 0) end++
            val s = String(b, o, end - o, Charsets.UTF_8)
            strings[idx] = s
            return s
        }

        private fun type(idx: Int): String = string(u32(typeIdsOff + idx * 4))

        private fun ret(protoIdx: Int): String = protoRet.getOrPut(protoIdx) {
            type(u32(protoIdsOff + protoIdx * 12 + 4))
        }

        private fun params(protoIdx: Int): List<String> = protoParams.getOrPut(protoIdx) {
            val paramsOff = u32(protoIdsOff + protoIdx * 12 + 8)
            if (paramsOff == 0) emptyList()
            else List(u32(paramsOff)) { i -> type(u16(paramsOff + 4 + i * 2)) }
        }

        fun scan(strict: MutableSet<String>, relaxed: MutableSet<String>) {
            if (b.size < 112 || b[0] != 'd'.code.toByte() || b[1] != 'e'.code.toByte() ||
                b[2] != 'x'.code.toByte() || b[3] != '\n'.code.toByte()
            ) return
            stringIdsOff = u32(60)
            typeIdsOff = u32(68)
            protoIdsOff = u32(76)
            methodIdsOff = u32(92)
            val classDefsSize = u32(96)
            val classDefsOff = u32(100)
            for (i in 0 until classDefsSize) {
                val off = classDefsOff + i * 32
                val access = u32(off + 4)
                val classDataOff = u32(off + 24)
                if (access and (ACC_INTERFACE or ACC_ABSTRACT) != 0 || access and ACC_PUBLIC == 0) continue
                if (classDataOff == 0) continue
                val desc = type(u32(off))
                pos = classDataOff
                val staticFields = uleb()
                val instanceFields = uleb()
                val directMethods = uleb()
                val virtualMethods = uleb()
                repeat(staticFields + instanceFields) { uleb(); uleb() }
                var objSelf = false
                var strSelf = false
                var bitmapSelf = false
                var drawableSelf = false
                var imageView = false
                repeat(2) { set ->
                    var idx = 0
                    repeat(if (set == 0) directMethods else virtualMethods) {
                        idx += uleb()
                        uleb() // access flags
                        uleb() // code offset
                        val moff = methodIdsOff + idx * 8
                        val protoIdx = u16(moff + 2)
                        val p = params(protoIdx)
                        if (IMAGE_VIEW in p) imageView = true
                        if (ret(protoIdx) == desc && p.size == 1) {
                            when (p[0]) {
                                OBJ -> objSelf = true
                                STR -> strSelf = true
                                BITMAP -> bitmapSelf = true
                                DRAWABLE -> drawableSelf = true
                            }
                        }
                    }
                }
                if (!objSelf || !strSelf) continue
                if (imageView) strict += desc
                if (bitmapSelf || drawableSelf) relaxed += desc
            }
        }
    }
}
