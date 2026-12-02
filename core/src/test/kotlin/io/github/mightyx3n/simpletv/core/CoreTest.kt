package io.github.mightyx3n.simpletv.core

import org.kxml2.io.KXmlParser
import java.io.StringReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoreTest {
    private val danish = """
#EXTM3U x-tvg-url="https://epgshare01.online/epgshare01/epg_ripper_AL1.xml.gz, https://epgshare01.online/epgshare01/epg_ripper_DK1.xml.gz, https://epgshare01.online/epgshare01/epg_ripper_DE1.xml.gz"
#EXTINF:-1 tvg-name="DR1" tvg-logo="https://i.imgur.com/wEq8UnG.png" tvg-id="DR1.dk" tvg-chno="1" tvg-country="DK" group-title="Denmark",DR1 Ⓖ
https://drlive01texthls.akamaized.net/hls/live/2014186/drlive01text/master.m3u8
#EXTINF:-1 tvg-id="DR2.dk" tvg-chno="3" tvg-country="DK" group-title="Denmark",DR2, the second one
#EXTVLCOPT:http-user-agent=Mozilla/5.0
https://example.com/dr2.m3u8
""".trimIndent()

    @Test fun parsesFreeTvPlaylist() {
        val p = M3u.parse(danish)
        assertEquals(2, p.channels.size)
        val dr1 = p.channels[0]
        assertEquals("DR1", dr1.name)
        assertTrue(dr1.geoBlocked)
        assertEquals("DR1.dk", dr1.tvgId)
        assertEquals(1, dr1.number)
        assertEquals("DR2, the second one", p.channels[1].name)
        assertEquals("Mozilla/5.0", p.channels[1].userAgent)
        assertEquals(3, p.guideUrls.size)
    }

    @Test fun readsGuideStreamingAndFilters() {
        val xml = """<?xml version="1.0"?><tv>
<channel id="DR1.dk"><display-name>DR1</display-name></channel>
<programme start="20261201190000 +0100" stop="20261201193000 +0100" channel="DR1.dk"><title lang="da">TV Avisen</title><desc>Nyheder</desc></programme>
<programme start="20261201193000 +0100" stop="20261201200000 +0100" channel="OTHER"><title>Skip</title></programme>
<programme start="20261101190000 +0100" stop="20261101193000 +0100" channel="DR1.dk"><title>Old</title></programme>
</tv>"""
        val parser = KXmlParser().apply { setInput(StringReader(xml)) }
        val out = ArrayList<Programme>()
        val from = Xmltv.parseTime("20261201000000 +0000")!!
        val kept = Xmltv.read(parser, setOf("DR1.dk"), from, from + 7 * 86_400_000L) { out += it }
        assertEquals(1, kept)
        assertEquals("TV Avisen", out[0].title)
        assertEquals("Nyheder", out[0].description)
        assertEquals(Xmltv.parseTime("20261201180000 +0000"), out[0].startMs)
    }

    private val inv = Inventory(
        manufacturer = "Xiaomi", ownPackage = "io.github.mightyx3n.simpletv", sdk = 34,
        packages = listOf(
            PackageEntry("com.google.android.apps.tv.launcherx", system = true, home = true),
            PackageEntry("com.google.android.tungsten.setupwraith", system = true, home = true),
            PackageEntry("io.github.mightyx3n.korie", home = true, launchable = true),
            PackageEntry("com.android.tv.provision", system = true, home = true),
            PackageEntry("com.android.managedprovisioning", system = true, home = true),
            PackageEntry("com.google.android.apps.tv.dreamx", system = true),
            PackageEntry("com.google.android.katniss", system = true),
            PackageEntry("com.android.vending", system = true, launchable = true),
            PackageEntry("com.netflix.ninja", label = "Netflix", system = true, launchable = true),
            PackageEntry("com.mitv.appstore", label = "Mi Store", system = true, launchable = true),
            PackageEntry("com.xiaomi.projector.keystone", label = "Keystone", system = true),
            PackageEntry("com.xiaomi.tvinput", system = true, tvInput = true),
            PackageEntry("com.android.tv.settings", system = true, launchable = true),
            PackageEntry("io.github.mightyx3n.simpletv", home = true, launchable = true),
        ),
        activities = listOf(
            ActivityEntry("com.xiaomi.projector.keystone", "com.xiaomi.projector.keystone.KeystoneActivity", "Focus & keystone"),
            ActivityEntry("com.xiaomi.projector.keystone", "com.xiaomi.projector.keystone.SettingsMainActivity", ""),
            ActivityEntry("com.android.settings", "com.android.settings.AccessibilityColorCorrectionActivity", "Accessibility color correction"),
            ActivityEntry("com.android.systemui", "com.android.systemui.MediaProjectionPermissionActivity", "Media projection permission"),
        ),
    )

    @Test fun findsMakerScreens() {
        val s = Debloat.findMakerScreens(inv)
        assertEquals(2, s.size)
        assertTrue(s[0].recognised); assertEquals("projector", s[0].kind)
        assertFalse(s[1].recognised); assertEquals("Unknown Xiaomi screen", s[1].title)
    }

    @Test fun lightPlanKeepsStoreStreamingAndProtected() {
        val screens = Debloat.findMakerScreens(inv)
        val plan = Debloat.plan(inv, SetupConfig(preset = Preset.LIGHT), screens, "io.github.mightyx3n.simpletv/.home.HomeActivity")
        val names = plan.disable.map { it.name }.toSet()
        assertTrue("com.google.android.apps.tv.launcherx" in names)
        assertTrue("com.google.android.apps.tv.dreamx" in names)
        assertTrue("com.mitv.appstore" in names)
        assertFalse("com.android.vending" in names)
        assertFalse("com.netflix.ninja" in names)
        assertFalse("com.xiaomi.projector.keystone" in names)
        assertFalse("com.xiaomi.tvinput" in names)
        assertFalse("io.github.mightyx3n.simpletv" in names)
        assertFalse("com.android.tv.settings" in names)
        assertFalse("com.android.tv.provision" in names) // setup apps have a home screen but aren't launchers
        assertFalse("com.android.managedprovisioning" in names)
        assertEquals("cmd package set-home-activity io.github.mightyx3n.simpletv/.home.HomeActivity", plan.commands.first())
    }

    @Test fun bareMinimumAddsStoreAndStreaming() {
        val plan = Debloat.plan(inv, SetupConfig(preset = Preset.BARE_MINIMUM), Debloat.findMakerScreens(inv), "x/.y")
        val names = plan.disable.map { it.name }.toSet()
        assertTrue("com.android.vending" in names)
        assertTrue("com.netflix.ninja" in names)
    }

    @Test fun redoListsAlreadyOffAppsAndTurnsUntickedBackOn() {
        // An earlier setup turned off the Play Store (Bare minimum) and Google's launcher
        val pkgs = inv.packages.map { if (it.name == "com.android.vending" || it.name == "com.google.android.apps.tv.launcherx") it.copy(enabled = false) else it }
        val redo = inv.copy(packages = pkgs, turnedOff = listOf("com.android.vending", "com.google.android.apps.tv.launcherx"))
        // Already-off apps still count in their categories, so they show (ticked) and can be unticked
        assertTrue(Debloat.packagesFor("playstore", redo, emptyList()).any { it.name == "com.android.vending" })
        // Light this time: the Play Store goes back on, the launcher stays off without a second disable
        val plan = Debloat.plan(redo, SetupConfig(preset = Preset.LIGHT), Debloat.findMakerScreens(redo), "x/.y")
        assertEquals(listOf("com.android.vending"), plan.enable)
        assertTrue("pm enable com.android.vending" in plan.commands)
        assertFalse(plan.commands.any { it == "pm disable-user --user 0 com.google.android.apps.tv.launcherx" })
        assertTrue("com.google.android.apps.tv.launcherx" in Debloat.offAfter(redo, plan, emptyList()))
        // Setup never changes the USB-files permission: changing it stops SimpleTV mid-setup
        assertFalse(plan.commands.any { "MANAGE_EXTERNAL_STORAGE" in it })
    }

    @Test fun googleTvHomeGoesOffWithItsSetupAppFirstLikeKorie() {
        val home = "io.github.mightyx3n.simpletv/.home.HomeActivity"
        val plan = Debloat.plan(inv, SetupConfig(preset = Preset.LIGHT), Debloat.findMakerScreens(inv), home)
        val off = plan.commands.filter { it.startsWith("pm disable-user") }.map { it.substringAfterLast(' ') }
        // Google TV's setup app goes off before Google TV Home, or it keeps turning Home back on (the projector's loop)
        assertEquals(listOf("com.google.android.tungsten.setupwraith", "com.google.android.apps.tv.launcherx"), off.take(2))
        // Another launcher the person installed is left alone
        assertFalse("io.github.mightyx3n.korie" in off)
        // Set as Home again after, and Home is checked: the TV's own come back on if SimpleTV still isn't Home
        val check = plan.commands.last { "resolve-activity" in it }
        assertTrue(check.indexOf("launcherx") < check.indexOf("setupwraith"))
        assertTrue(Debloat.HOME_RESTORED in check)
        assertTrue(plan.commands.indexOf(check) > plan.commands.indexOfLast { it == "pm disable-user --user 0 com.google.android.apps.tv.launcherx" })
        // If Home was handed back, those two aren't counted as off
        val restored = Debloat.offAfter(inv, plan, off, homeRestored = true)
        assertFalse("com.google.android.apps.tv.launcherx" in restored); assertFalse("com.google.android.tungsten.setupwraith" in restored)
        // Undo: Google TV Home back on before its setup app
        val undo = Debloat.undoCommands(listOf("com.google.android.tungsten.setupwraith", "com.google.android.katniss", "com.google.android.apps.tv.launcherx"))
        assertTrue(undo.indexOf("pm enable com.google.android.apps.tv.launcherx") < undo.indexOf("pm enable com.google.android.tungsten.setupwraith"))
        // The install permission (which stops SimpleTV when changed) is only in the late list
        assertFalse(plan.commands.any { "REQUEST_INSTALL_PACKAGES" in it })
        assertTrue(plan.late.single().contains("|| appops set io.github.mightyx3n.simpletv REQUEST_INSTALL_PACKAGES allow"))
    }

    @Test fun nothingPresetTurnsEverythingBackOn() {
        val redo = inv.copy(turnedOff = listOf("com.google.android.apps.tv.dreamx"))
        val plan = Debloat.plan(redo, SetupConfig(preset = Preset.CUSTOM, turnOff = emptySet()), emptyList(), "x/.y")
        assertTrue(plan.disable.isEmpty())
        assertEquals(listOf("com.google.android.apps.tv.dreamx"), plan.enable)
    }

    @Test fun onOffListGroupsEveryAppAndPresetsOnlySetSwitches() {
        val screens = Debloat.findMakerScreens(inv)
        val groups = Debloat.appGroups(inv, screens)
        assertEquals(listOf("home", "voice", "store", "streaming", "maker"), groups.map { it.id })
        // Home first, its setup app right after; the label is what the TV reports
        assertEquals(listOf("com.google.android.apps.tv.launcherx", "com.google.android.tungsten.setupwraith"), groups[0].apps.map { it.pkg })
        assertEquals("Netflix", groups.first { it.id == "streaming" }.apps.single().label)
        assertEquals("XIAOMI APPS", groups.last().title)
        // Protected apps, inputs, settings, the maker's kept screens and other launchers are never in the list
        val listed = groups.flatMap { it.apps }.map { it.pkg }
        listOf("com.xiaomi.projector.keystone", "com.xiaomi.tvinput", "com.android.tv.settings", "io.github.mightyx3n.korie", "io.github.mightyx3n.simpletv")
            .forEach { assertFalse(it in listed, it) }
        // Light keeps the store and streaming apps on; Bare minimum turns everything off; Nothing off none
        val light = Debloat.startOff(Debloat.Start.LIGHT, groups)
        assertFalse("com.android.vending" in light); assertFalse("com.netflix.ninja" in light); assertTrue("com.mitv.appstore" in light)
        assertEquals(listed.toSet(), Debloat.startOff(Debloat.Start.BARE_MINIMUM, groups))
        assertEquals(Debloat.Start.LIGHT, Debloat.matchingStart(light, groups))
        assertEquals(null, Debloat.matchingStart(light - "com.mitv.appstore", groups))
        // Same plan as choosing Light the old way
        val byApps = Debloat.plan(inv, SetupConfig(offApps = light.toList()), screens, "x/.y")
        val byCats = Debloat.plan(inv, SetupConfig(preset = Preset.LIGHT), screens, "x/.y")
        assertEquals(byCats.disable.map { it.name }.toSet(), byApps.disable.map { it.name }.toSet())
        assertEquals(byCats.commands.toSet(), byApps.commands.toSet())
    }

    @Test fun homeAppsSwitchTogether() {
        val groups = Debloat.appGroups(inv, emptyList())
        // Switching Google TV Home off takes its setup app with it, and switching either on brings both back
        assertTrue("com.google.android.tungsten.setupwraith" in Debloat.linked(setOf("com.google.android.apps.tv.launcherx"), groups))
        assertTrue(Debloat.linked(setOf("com.google.android.tungsten.setupwraith"), groups).containsAll(groups[0].apps.map { it.pkg }))
        // Flipping one home switch flips them all, on and off
        val allHome = groups[0].apps.map { it.pkg }.toSet()
        assertEquals(allHome, Debloat.toggled(emptySet(), "com.google.android.apps.tv.launcherx", groups))
        assertEquals(emptySet(), Debloat.toggled(allHome, "com.google.android.apps.tv.launcherx", groups))
        assertEquals(setOf("com.android.vending"), Debloat.toggled(emptySet(), "com.android.vending", groups))
        // Only the setup app off and nothing else: the plan still keeps them together
        val plan = Debloat.plan(inv, SetupConfig(offApps = listOf("com.android.vending")), emptyList(), "x/.y")
        assertEquals(listOf("com.android.vending"), plan.disable.map { it.name })
        // Ambient off by switch: the black screensaver is set
        val amb = Debloat.plan(inv, SetupConfig(offApps = listOf("com.google.android.apps.tv.dreamx")), emptyList(), "x/.y")
        assertTrue(amb.commands.any { "BlackScreenDream" in it && it.startsWith("settings put") })
    }

    @Test fun configRoundTrip() {
        val c = SetupConfig(preset = Preset.CUSTOM, turnOff = setOf("home"), channels = ChannelSetup(ownPlaylistUrl = "https://example.com/list.m3u"))
        assertEquals(c, SetupConfig.decode(c.encode()))
    }
}
