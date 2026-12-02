package io.github.mightyx3n.simpletv.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Base64

@Serializable
enum class Preset { LIGHT, BARE_MINIMUM, CUSTOM }

@Serializable
data class ChannelSetup(
    val ownPlaylistUrl: String = "",
    val ownGuideUrl: String = "",
)

/** The choices made in setup, on the TV or in the desktop installer. Also the format of saved profiles. */
@Serializable
data class SetupConfig(
    val preset: Preset = Preset.LIGHT,
    /** Category ids to turn off (see [Debloat.categories]); used when preset is CUSTOM. */
    val turnOff: Set<String> = emptySet(),
    /** Extra single packages ticked by hand. */
    val extraPackages: Set<String> = emptySet(),
    /** Apps switched Off, app by app (see [Debloat.appGroups]). Null: older setups that chose categories. */
    val offApps: List<String>? = null,
    val channels: ChannelSetup = ChannelSetup(),
    /** "package/activity" of maker settings screens to show in SimpleTV's settings. Not stored in profiles. */
    val shownMakerScreens: List<String> = emptyList(),
    /** True: the TV only receives the choices and the person finishes with the remote. */
    val finishOnTv: Boolean = false,
) {
    fun categoriesToTurnOff(): Set<String> = when (preset) {
        Preset.LIGHT -> Debloat.lightCategories
        Preset.BARE_MINIMUM -> Debloat.bareMinimumCategories
        Preset.CUSTOM -> turnOff
    }

    fun encode(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(json.encodeToString(serializer(), this).toByteArray())

    fun toJson(): String = pretty.encodeToString(serializer(), this)

    companion object {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        private val pretty = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }
        fun decode(b64: String): SetupConfig = json.decodeFromString(serializer(), String(Base64.getUrlDecoder().decode(b64)))
        fun fromJson(s: String): SetupConfig = json.decodeFromString(serializer(), s)
    }
}
