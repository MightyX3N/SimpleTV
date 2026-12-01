package io.github.mightyx3n.simpletv.setup

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.tv.TvInputService
import android.os.Build
import android.view.inputmethod.InputMethodManager
import io.github.mightyx3n.simpletv.core.ActivityEntry
import io.github.mightyx3n.simpletv.core.FreeTv
import io.github.mightyx3n.simpletv.core.Inventory
import io.github.mightyx3n.simpletv.core.PackageEntry
import java.util.Locale

/** Collects what setup needs to know about this TV. The desktop installer reads the same data through [InventoryProvider]. */
object InventoryCollector {
    @Suppress("DEPRECATION")
    fun collect(ctx: Context): Inventory {
        val pm = ctx.packageManager
        fun pkgsFor(i: Intent) = pm.queryIntentActivities(i, PackageManager.MATCH_DISABLED_COMPONENTS).map { it.activityInfo.packageName }.toSet()
        val launchable = pkgsFor(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)) +
            pkgsFor(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
        val homes = pkgsFor(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        val inputs = pm.queryIntentServices(Intent(TvInputService.SERVICE_INTERFACE), PackageManager.MATCH_DISABLED_COMPONENTS).map { it.serviceInfo.packageName }.toSet()
        val imes = (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).inputMethodList.map { it.packageName }.toSet()
        val launcherActivities = HashSet<String>()
        listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_HOME).forEach { c ->
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(c), PackageManager.MATCH_DISABLED_COMPONENTS).forEach { launcherActivities += it.activityInfo.name }
        }
        val installed = pm.getInstalledPackages(PackageManager.GET_ACTIVITIES or PackageManager.MATCH_DISABLED_COMPONENTS)
        val packages = ArrayList<PackageEntry>()
        val activities = ArrayList<ActivityEntry>()
        installed.forEach { pi ->
            val ai = pi.applicationInfo ?: return@forEach
            val system = ai.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            packages += PackageEntry(
                name = pi.packageName,
                label = runCatching { ai.loadLabel(pm).toString() }.getOrDefault(pi.packageName),
                system = system,
                enabled = ai.enabled,
                launchable = pi.packageName in launchable,
                home = pi.packageName in homes,
                tvInput = pi.packageName in inputs,
                keyboard = pi.packageName in imes,
            )
            if (system) pi.activities?.filter { it.exported && it.name !in launcherActivities && it.permission == null }?.forEach { a ->
                activities += ActivityEntry(pi.packageName, a.name, runCatching { a.loadLabel(pm).toString() }.getOrDefault("").let { if (it == packages.last().label) "" else it })
            }
        }
        return Inventory(
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            sdk = Build.VERSION.SDK_INT,
            ownPackage = ctx.packageName,
            country = countrySlug(),
            packages = packages,
            activities = activities,
            // SimpleTV's own record, plus apps marked "turned off by user" (pm disable-user), so apps turned off by an
            // earlier setup that never finished saving still show up and can be turned back on
            turnedOff = (io.github.mightyx3n.simpletv.data.Prefs.of(ctx).disabledPackages + packages.filter { !it.enabled }.map { it.name }.filter { n ->
                runCatching { pm.getApplicationEnabledSetting(n) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER }.getOrDefault(false)
            }).distinct(),
        )
    }

    /**
     * The TV's country as a Free-TV slug. The time zone says where the TV is (Europe/Copenhagen → Denmark) better
     * than the language, which is often US English; the language is the fallback.
     */
    fun countrySlug(): String {
        val region = runCatching { android.icu.util.TimeZone.getRegion(java.util.TimeZone.getDefault().id) }.getOrNull()
        val byZone = region?.takeIf { it.length == 2 && it != "001" }?.let { FreeTv.slugForCountryName(Locale("", it).getDisplayCountry(Locale.ENGLISH)) }
        return byZone?.takeIf { it.isNotBlank() } ?: FreeTv.slugForCountryName(Locale.getDefault().getDisplayCountry(Locale.ENGLISH))
    }

    fun deviceName(): String {
        val m = Build.MANUFACTURER.replaceFirstChar(Char::uppercaseChar)
        return if (Build.MODEL.startsWith(Build.MANUFACTURER, true)) Build.MODEL else "$m ${Build.MODEL}"
    }
}
