package io.github.mightyx3n.simpletv.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import org.xmlpull.v1.XmlPullParser

/**
 * Opens a maker's settings screen the way the TV's own system does. Some screens (Xiaomi's keystone and focus, for one)
 * close straight away unless they are started with the action their manifest lists, so the action is read from the
 * app's own AndroidManifest on the TV rather than guessed or written into SimpleTV.
 */
object ScreenIntents {
    private const val ANDROID = "http://schemas.android.com/apk/res/android"
    private val cache = HashMap<String, Map<String, List<String>>>()

    fun intent(ctx: Context, pkg: String, cls: String): Intent {
        val actions = synchronized(cache) { cache.getOrPut(pkg) { runCatching { readActions(ctx, pkg) }.getOrDefault(emptyMap()) } }[cls].orEmpty()
        // The screen's own action; MAIN only when it lists nothing else
        val action = actions.firstOrNull { it != Intent.ACTION_MAIN } ?: actions.firstOrNull()
        return Intent().setComponent(ComponentName(pkg, cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply { if (action != null) setAction(action) }
    }

    /** Activity (and activity-alias) class → the actions of its intent filters, from the app's binary manifest. */
    private fun readActions(ctx: Context, pkg: String): Map<String, List<String>> {
        val assets = ctx.createPackageContext(pkg, 0).assets
        // The package's own manifest; cookie 0 could return the framework's, so each loaded APK is tried
        for (cookie in 1..16) {
            val p = runCatching { assets.openXmlResourceParser(cookie, "AndroidManifest.xml") }.getOrNull() ?: continue
            p.use { parser ->
                val out = HashMap<String, MutableList<String>>()
                var current: String? = null
                var manifestPkg: String? = null
                while (true) {
                    when (parser.next()) {
                        XmlPullParser.END_DOCUMENT -> break
                        XmlPullParser.START_TAG -> when (parser.name) {
                            "manifest" -> manifestPkg = parser.getAttributeValue(null, "package")
                            "activity", "activity-alias" -> current = parser.getAttributeValue(ANDROID, "name")?.let { n ->
                                if (n.startsWith(".")) pkg + n else if (!n.contains('.')) "$pkg.$n" else n
                            }
                            "action" -> current?.let { c -> parser.getAttributeValue(ANDROID, "name")?.let { out.getOrPut(c) { mutableListOf() } += it } }
                        }
                        XmlPullParser.END_TAG -> if (parser.name == "activity" || parser.name == "activity-alias") current = null
                    }
                }
                if (manifestPkg == pkg) return out
            }
        }
        return emptyMap()
    }
}
