package com.sadalisan.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

object ModelManager {
    fun dir(ctx: Context, code: String) = File(ctx.filesDir, "vosk/$code")
    fun installed(ctx: Context, code: String) = File(dir(ctx, code), ".ok").exists()
    fun delete(ctx: Context, code: String) {
        dir(ctx, code).deleteRecursively()
    }

    suspend fun download(ctx: Context, lang: VoskLang, onProgress: (Int) -> Unit) =
        withContext(Dispatchers.IO) {
            val zip = File(ctx.cacheDir, "${lang.code}.zip")
            val target = dir(ctx, lang.code)
            target.deleteRecursively()
            target.mkdirs()
            try {
                val conn = URL(lang.url).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                conn.connect()
                if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
                val total = conn.contentLengthLong
                conn.inputStream.use { ins ->
                    FileOutputStream(zip).use { out ->
                        val b = ByteArray(65536)
                        var read = 0L
                        while (true) {
                            val n = ins.read(b)
                            if (n < 0) break
                            out.write(b, 0, n)
                            read += n
                            if (total > 0) onProgress((read * 90 / total).toInt())
                        }
                    }
                }
                val root = target.canonicalPath
                ZipInputStream(FileInputStream(zip)).use { zin ->
                    var e = zin.nextEntry
                    while (e != null) {
                        val name = e.name.substringAfter('/', "")
                        if (name.isNotEmpty()) {
                            val f = File(target, name)
                            if (!f.canonicalPath.startsWith(root)) throw SecurityException("bad zip")
                            if (e.isDirectory) {
                                f.mkdirs()
                            } else {
                                f.parentFile?.mkdirs()
                                FileOutputStream(f).use { zin.copyTo(it) }
                            }
                        }
                        e = zin.nextEntry
                    }
                }
                File(target, ".ok").writeText("1")
                onProgress(100)
            } catch (t: Throwable) {
                target.deleteRecursively()
                throw t
            } finally {
                zip.delete()
            }
        }
}
