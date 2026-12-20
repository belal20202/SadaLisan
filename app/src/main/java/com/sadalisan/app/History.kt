package com.sadalisan.app

import android.content.Context
import java.io.File

object History {
    private fun f(ctx: Context) = File(ctx.filesDir, "history.tsv")
    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')

    @Synchronized
    fun add(ctx: Context, o: String, t: String) {
        val file = f(ctx)
        file.appendText("${System.currentTimeMillis()}\t${clean(o)}\t${clean(t)}\n")
        if (file.length() > 512_000) {
            val keep = file.readLines().takeLast(500)
            file.writeText(keep.joinToString("\n") + "\n")
        }
    }

    @Synchronized
    fun read(ctx: Context): List<Triple<Long, String, String>> {
        val file = f(ctx)
        if (!file.exists()) return emptyList()
        return file.readLines().takeLast(300).mapNotNull {
            val p = it.split("\t")
            if (p.size >= 3) Triple(p[0].toLongOrNull() ?: 0L, p[1], p[2]) else null
        }.reversed()
    }

    @Synchronized
    fun clear(ctx: Context) {
        f(ctx).delete()
    }
}
