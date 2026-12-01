package io.github.mightyx3n.simpletv.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A small log on the TV of what went wrong (crashes, setup steps, channels that didn't play),
 * shown in Settings › About › Problem log, so a problem on a real TV can be told back exactly.
 */
object ProblemLog {
    private const val MAX = 64 * 1024
    private lateinit var file: File

    fun init(ctx: Context) {
        file = File(ctx.filesDir, "problems.log")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { add("CRASH in ${t.name}: ${e.stackTraceToString().lines().take(25).joinToString("\n")}") }
            previous?.uncaughtException(t, e)
        }
    }

    @Synchronized
    fun add(line: String) {
        if (!::file.isInitialized) return
        runCatching {
            val stamp = SimpleDateFormat("dd MMM HH:mm:ss", Locale.ENGLISH).format(Date())
            file.appendText("$stamp  $line\n")
            if (file.length() > MAX) file.writeText(file.readText().takeLast(MAX / 2))
        }
    }

    fun read(): String = if (::file.isInitialized && file.exists()) file.readText() else ""

    fun clear() { if (::file.isInitialized) file.delete() }
}
