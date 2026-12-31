package shop.terramoor.github.io.settings

import android.content.SharedPreferences
import kotlin.math.roundToInt

internal enum class CapsuleTuning(
    val key: String, val range: IntRange, val default: Int, val step: Int = 1, val since: Int = 1,
) {
    FIRST_ROW_SIZE("title_size", 9..14, 12),
    SECOND_ROW_SIZE("translation_size", 7..11, 8),
    FIRST_ROW_OPACITY("title_opacity", 50..100, 100, 5),
    SECOND_ROW_OPACITY("translation_opacity", 40..100, 80, 5),
    ISLAND_WIDTH("island_width", 156..202, 170, 2),
    BLUR("artwork_blur", 0..24, 5),
    ARTWORK_DIM("artwork_dim", 0..80, 0, 5),
    TINT_STRENGTH("tint_strength", 25..100, 100, 25, since = 8),
    TEXTURE_BRIGHTNESS("texture_brightness", 0..100, 70, since = 11),
    TEXTURE_CONTRAST("texture_contrast", 0..200, 100, since = 11),
    TEXTURE_SATURATION("texture_saturation", 0..200, 200, since = 11),
    TEXTURE_BLUR("texture_blur", 0..100, 100, since = 11);

    fun normalize(value: Int): Int {
        val bounded = value.coerceIn(range)
        if (this != TINT_STRENGTH) return bounded
        return range.first + ((bounded - range.first) / step.toDouble()).roundToInt() * step
    }
}

internal enum class LyricAlignment { CENTER, LEFT }
internal enum class LineMotion {
    NONE, UP, FADE;

    companion object {
        fun fromStored(value: String?): LineMotion? =
            if (value == "DOWN") UP else entries.firstOrNull { it.name == value }
    }
}
internal enum class NoLyricsMode { EMPTY, TRACK }
internal enum class PauseBehavior { KEEP_CURRENT, RESTORE_NATIVE }
internal enum class SecondRowContent { TRANSLATION, ROMANIZATION, LYRIC }
internal enum class LyricSwitchMode { AFTER_END, AT_NEXT_START }
internal enum class MissingTranslationMode { SINGLE_LINE, DOUBLE_LYRICS }
internal enum class LyricSourceMode { AUTO, APPLE_MUSIC, BETTER_LYRICS, YOUTUBE_MUSIC, LRCLIB, KUGOU, QQ_MUSIC, LYRICS_OVH, YOUTUBE_CAPTIONS, EXTERNAL_ONLY }
internal enum class TranslateTargetLang(val code: String, val label: String) {
    SYSTEM("system", "System"),
    VI("vi", "Tiếng Việt"),
    EN("en", "English"),
    ZH_CN("zh-CN", "中文 (简体)"),
    ZH_TW("zh-TW", "中文 (繁體)"),
    JA("ja", "日本語"),
    KO("ko", "한국어"),
    ES("es", "Español"),
    FR("fr", "Français"),
    DE("de", "Deutsch"),
    RU("ru", "Русский"),
    ID("id", "Bahasa Indonesia"),
    TH("th", "ภาษาไทย");

    fun resolveCode(): String {
        if (this != SYSTEM) return code
        val loc = java.util.Locale.getDefault()
        return when (loc.language) {
            "zh" -> if (loc.country.equals("TW", true) || loc.country.equals("HK", true) || loc.script.equals("Hant", true)) "zh-TW" else "zh-CN"
            else -> loc.language.ifBlank { "en" }
        }
    }
}
internal enum class LyricTintMode {
    MEDIAN_CUT, WALLPAPER, OKLCH, TEXTURE, GRADIENT;

    companion object {
        fun fromStored(value: String?): LyricTintMode? = when (value) {
            "MEDIAN_CUT", "WALLPAPER", "OKLCH" -> OKLCH
            "TEXTURE" -> TEXTURE
            "GRADIENT" -> GRADIENT
            else -> null
        }
    }
}

internal data class CapsuleSettings(
    val enabled: Boolean = true,
    val doubleLine: Boolean = true,
    val secondRowContent: SecondRowContent = SecondRowContent.TRANSLATION,
    val swapTranslation: Boolean = false,
    val wordLyrics: Boolean = true,
    val cameraWordAvoidance: Boolean = false,
    val introDots: Boolean = true,
    val missingTranslationMode: MissingTranslationMode = MissingTranslationMode.SINGLE_LINE,
    val fallbackSingleLineExpand: Boolean = true,
    val artwork: Boolean = true,
    val lyricTintEnabled: Boolean = true,
    val lyricTintMode: LyricTintMode = LyricTintMode.GRADIENT,
    val showCover: Boolean = true,
    val showWaveform: Boolean = true,
    val lyricAlignment: LyricAlignment = LyricAlignment.LEFT,
    val cameraFade: Boolean = true,
    val motion: LineMotion = LineMotion.UP,
    val noLyricsMode: NoLyricsMode = DEFAULT_NO_LYRICS_MODE,
    val pauseBehavior: PauseBehavior = PauseBehavior.KEEP_CURRENT,
    val lyricSourceMode: LyricSourceMode = LyricSourceMode.AUTO,
    val enabledLyricSources: Set<String> = DEFAULT_ENABLED_LYRIC_SOURCES,
    val interpolateWordLyrics: Boolean = false,
    val autoTranslateVi: Boolean = true,
    val translateTargetLang: TranslateTargetLang = TranslateTargetLang.SYSTEM,
    val lockscreenBridge: Boolean = true,
    val lockscreenLyricArea: Boolean = true,
    val aodUnlockWhitelist: Boolean = true,
    val keepLockscreenOnInLyrics: Boolean = false,
    val customOverlayTuning: Boolean = false,
    val aodDoubleLine: Boolean = true,
    val aodSecondRowContent: SecondRowContent = SecondRowContent.TRANSLATION,
    val aodIntroDots: Boolean = true,
    val aodMotion: LineMotion = LineMotion.UP,
    val aodLyricAlignment: LyricAlignment = LyricAlignment.CENTER,
    val lockscreenDoubleLine: Boolean = true,
    val lockscreenSecondRowNewline: Boolean = false,
    val lockscreenSecondRowScale: Int = 100,
    val lockscreenSecondRowContent: SecondRowContent = SecondRowContent.TRANSLATION,
    val lockscreenIntroDots: Boolean = true,
    val lockscreenMotion: LineMotion = LineMotion.UP,
    val lockscreenLyricAlignment: LyricAlignment = LyricAlignment.CENTER,
    val autoClearCache: Boolean = false,
    val appWhitelistEnabled: Boolean = false,
    val appWhitelistPackages: Set<String> = emptySet(),
    private val tuning: Map<CapsuleTuning, Int> = emptyMap(),
) {

    fun allowsApp(packageName: String?): Boolean =
        !appWhitelistEnabled || (packageName != null && packageName in appWhitelistPackages)

    fun forAod(): CapsuleSettings = if (!customOverlayTuning) this else copy(
        doubleLine = aodDoubleLine,
        secondRowContent = aodSecondRowContent,
        introDots = aodIntroDots,
        motion = aodMotion,
        lyricAlignment = aodLyricAlignment,
    )

    fun forLockscreen(): CapsuleSettings = if (!customOverlayTuning) this else copy(
        doubleLine = lockscreenDoubleLine,
        secondRowContent = lockscreenSecondRowContent,
        introDots = lockscreenIntroDots,
        motion = lockscreenMotion,
        lyricAlignment = lockscreenLyricAlignment,
    )

    val needsRomanization: Boolean
        get() = (doubleLine && secondRowContent == SecondRowContent.ROMANIZATION) ||
            (customOverlayTuning && lockscreenBridge && aodDoubleLine && aodSecondRowContent == SecondRowContent.ROMANIZATION) ||
            (customOverlayTuning && (lockscreenLyricArea || lockscreenBridge) && lockscreenDoubleLine && lockscreenSecondRowContent == SecondRowContent.ROMANIZATION)

    fun withTuning(values: Map<CapsuleTuning, Int>): CapsuleSettings = copy(tuning = tuning + values)

    operator fun get(option: CapsuleTuning): Int = tuning[option] ?: option.default

    fun effectiveFirstRowSize(missingTranslationSingleLine: Boolean): Int =
        (get(CapsuleTuning.FIRST_ROW_SIZE) + if (missingTranslationSingleLine && fallbackSingleLineExpand) 2 else 0)
            .coerceAtMost(CapsuleTuning.FIRST_ROW_SIZE.range.last)

    val secondRowSizeRange: IntRange
        get() = CapsuleTuning.SECOND_ROW_SIZE.range.let { it.first..minOf(it.last, 23 - get(CapsuleTuning.FIRST_ROW_SIZE)) }

    val effectiveSecondRowSize: Int
        get() = get(CapsuleTuning.SECOND_ROW_SIZE).coerceIn(secondRowSizeRange)

    companion object {
        const val GROUP = "capsule"
        const val ENABLED = "enabled"
        const val LEGACY_TRANSLATION = "translation"
        const val DOUBLE_LINE = "double_line"
        const val SECOND_ROW_CONTENT = "second_row_content"
        const val SWAP_TRANSLATION = "swap_translation"
        const val WORD_LYRICS = "word_lyrics"
        const val CAMERA_WORD_AVOIDANCE = "camera_word_avoidance"
        const val INTRO_DOTS = "intro_dots"
        const val MISSING_TRANSLATION_MODE = "missing_translation_mode"
        const val FALLBACK_SINGLE_LINE_EXPAND = "fallback_single_line_expand"
        const val ARTWORK = "artwork"
        const val LYRIC_TINT_ENABLED = "lyric_tint_enabled"
        const val LYRIC_TINT_MODE = "lyric_tint_mode"
        const val LEGACY_WHITE_TINT = "WHITE"
        const val LEGACY_FIRST_ROW_TINT = "first_row_tint"
        const val LEGACY_SECOND_ROW_TINT = "second_row_tint"
        val retiredTintKeys = listOf(LEGACY_FIRST_ROW_TINT, LEGACY_SECOND_ROW_TINT,
            "tint_saturation", "tint_lightness", "tint_hue", "tint_contrast")

        fun migrateTintStrength(first: Int, second: Int): Int = CapsuleTuning.TINT_STRENGTH.normalize(
            ((first.coerceIn(0..100) + second.coerceIn(0..100)) / 2.0).roundToInt(),
        )
        // Preserve the original default blend with the native capsule surface.
        const val ARTWORK_BACKGROUND_ALPHA = 191
        const val SHOW_COVER = "show_cover"
        const val SHOW_WAVEFORM = "show_waveform"
        const val LYRIC_ALIGNMENT = "lyric_alignment"
        const val CAMERA_FADE = "camera_fade"
        const val MOTION = "line_motion"
        const val NO_LYRICS = "no_lyrics_mode"
        const val PAUSE_BEHAVIOR = "pause_behavior"
        const val LYRIC_SOURCE_MODE = "lyric_source_mode"
        const val ENABLED_LYRIC_SOURCES = "enabled_lyric_sources"
        val DEFAULT_ENABLED_LYRIC_SOURCES = setOf(
            "APPLE_MUSIC", "BETTER_LYRICS", "YOUTUBE_MUSIC", "LRCLIB", "KUGOU", "QQ_MUSIC", "LYRICS_OVH",
        )
        const val INTERPOLATE_WORD_LYRICS = "interpolate_word_lyrics"
        const val AUTO_TRANSLATE_VI = "auto_translate_vi"
        const val TRANSLATE_TARGET_LANG = "translate_target_lang"
        const val LOCKSCREEN_BRIDGE = "lockscreen_bridge"
        const val LOCKSCREEN_LYRIC_AREA = "lockscreen_lyric_area"
        const val AOD_UNLOCK_WHITELIST = "aod_unlock_whitelist"
        const val KEEP_LOCKSCREEN_ON_IN_LYRICS = "keep_lockscreen_on_in_lyrics"
        const val CUSTOM_OVERLAY_TUNING = "custom_overlay_tuning"
        const val AOD_DOUBLE_LINE = "aod_double_line"
        const val AOD_SECOND_ROW_CONTENT = "aod_second_row_content"
        const val AOD_INTRO_DOTS = "aod_intro_dots"
        const val AOD_MOTION = "aod_motion"
        const val AOD_LYRIC_ALIGNMENT = "aod_lyric_alignment"
        const val LOCKSCREEN_DOUBLE_LINE = "lockscreen_double_line"
        const val LOCKSCREEN_SECOND_ROW_NEWLINE = "lockscreen_second_row_newline"
        const val LOCKSCREEN_SECOND_ROW_SCALE = "lockscreen_second_row_scale"
        const val LOCKSCREEN_SECOND_ROW_CONTENT = "lockscreen_second_row_content"
        const val LOCKSCREEN_INTRO_DOTS = "lockscreen_intro_dots"
        const val LOCKSCREEN_MOTION = "lockscreen_motion"
        const val LOCKSCREEN_LYRIC_ALIGNMENT = "lockscreen_lyric_alignment"
        const val AUTO_CLEAR_CACHE = "auto_clear_cache"
        const val APP_WHITELIST_ENABLED = "app_whitelist_enabled"
        const val APP_WHITELIST_PACKAGES = "app_whitelist_packages"
        private val DEFAULT_NO_LYRICS_MODE = NoLyricsMode.TRACK

        fun encodePackageSet(packages: Set<String>): String =
            packages.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString("\n")

        fun decodePackageSet(raw: String?): Set<String> =
            raw.orEmpty().lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toSet()

        private val defaults = CapsuleSettings()
        fun read(prefs: SharedPreferences): CapsuleSettings {
            val storedTintMode = prefs.getString(LYRIC_TINT_MODE, null)
            return defaults.copy(
                enabled = prefs.getBoolean(ENABLED, defaults.enabled),
                doubleLine = if (prefs.contains(DOUBLE_LINE)) prefs.getBoolean(DOUBLE_LINE, defaults.doubleLine)
                    else prefs.getBoolean(LEGACY_TRANSLATION, defaults.doubleLine),
                secondRowContent = prefs.enumValue(SECOND_ROW_CONTENT, defaults.secondRowContent),
                swapTranslation = prefs.getBoolean(SWAP_TRANSLATION, defaults.swapTranslation),
                wordLyrics = prefs.getBoolean(WORD_LYRICS, defaults.wordLyrics),
                cameraWordAvoidance = prefs.getBoolean(CAMERA_WORD_AVOIDANCE, defaults.cameraWordAvoidance),
                introDots = prefs.getBoolean(INTRO_DOTS, defaults.introDots),
                missingTranslationMode = prefs.enumValue(MISSING_TRANSLATION_MODE, defaults.missingTranslationMode),
                fallbackSingleLineExpand = prefs.getBoolean(FALLBACK_SINGLE_LINE_EXPAND, defaults.fallbackSingleLineExpand),
                artwork = prefs.getBoolean(ARTWORK, defaults.artwork),
                lyricTintEnabled = prefs.getBoolean(LYRIC_TINT_ENABLED,
                    defaults.lyricTintEnabled && storedTintMode != LEGACY_WHITE_TINT),
                lyricTintMode = if (storedTintMode == LEGACY_WHITE_TINT) LyricTintMode.OKLCH
                    else LyricTintMode.fromStored(storedTintMode) ?: defaults.lyricTintMode,
                showCover = prefs.getBoolean(SHOW_COVER, defaults.showCover),
                showWaveform = prefs.getBoolean(SHOW_WAVEFORM, defaults.showWaveform),
                lyricAlignment = prefs.enumValue(LYRIC_ALIGNMENT, defaults.lyricAlignment),
                cameraFade = prefs.getBoolean(CAMERA_FADE, defaults.cameraFade),
                motion = LineMotion.fromStored(prefs.getString(MOTION, null)) ?: defaults.motion,
                noLyricsMode = prefs.enumValue(NO_LYRICS, defaults.noLyricsMode),
                pauseBehavior = prefs.enumValue(PAUSE_BEHAVIOR, defaults.pauseBehavior),
                lyricSourceMode = prefs.enumValue(LYRIC_SOURCE_MODE, defaults.lyricSourceMode),
                enabledLyricSources = if (prefs.contains(ENABLED_LYRIC_SOURCES)) {
                    decodePackageSet(prefs.getString(ENABLED_LYRIC_SOURCES, null))
                } else {
                    defaults.enabledLyricSources
                },
                interpolateWordLyrics = prefs.getBoolean(INTERPOLATE_WORD_LYRICS, defaults.interpolateWordLyrics),
                autoTranslateVi = prefs.getBoolean(AUTO_TRANSLATE_VI, defaults.autoTranslateVi),
                translateTargetLang = prefs.enumValue(TRANSLATE_TARGET_LANG, defaults.translateTargetLang),
                lockscreenBridge = prefs.getBoolean(LOCKSCREEN_BRIDGE, defaults.lockscreenBridge),
                lockscreenLyricArea = prefs.getBoolean(LOCKSCREEN_LYRIC_AREA, defaults.lockscreenLyricArea),
                aodUnlockWhitelist = prefs.getBoolean(AOD_UNLOCK_WHITELIST, defaults.aodUnlockWhitelist),
                keepLockscreenOnInLyrics = prefs.getBoolean(KEEP_LOCKSCREEN_ON_IN_LYRICS, defaults.keepLockscreenOnInLyrics),
                customOverlayTuning = prefs.getBoolean(CUSTOM_OVERLAY_TUNING, defaults.customOverlayTuning),
                aodDoubleLine = prefs.getBoolean(AOD_DOUBLE_LINE, defaults.aodDoubleLine),
                aodSecondRowContent = prefs.enumValue(AOD_SECOND_ROW_CONTENT, defaults.aodSecondRowContent),
                aodIntroDots = prefs.getBoolean(AOD_INTRO_DOTS, defaults.aodIntroDots),
                aodMotion = LineMotion.fromStored(prefs.getString(AOD_MOTION, null)) ?: defaults.aodMotion,
                aodLyricAlignment = prefs.enumValue(AOD_LYRIC_ALIGNMENT, defaults.aodLyricAlignment),
                lockscreenDoubleLine = prefs.getBoolean(LOCKSCREEN_DOUBLE_LINE, defaults.lockscreenDoubleLine),
                lockscreenSecondRowNewline = prefs.getBoolean(LOCKSCREEN_SECOND_ROW_NEWLINE, defaults.lockscreenSecondRowNewline),
                lockscreenSecondRowScale = prefs.getInt(LOCKSCREEN_SECOND_ROW_SCALE, defaults.lockscreenSecondRowScale),
                lockscreenSecondRowContent = prefs.enumValue(LOCKSCREEN_SECOND_ROW_CONTENT, defaults.lockscreenSecondRowContent),
                lockscreenIntroDots = prefs.getBoolean(LOCKSCREEN_INTRO_DOTS, defaults.lockscreenIntroDots),
                lockscreenMotion = LineMotion.fromStored(prefs.getString(LOCKSCREEN_MOTION, null)) ?: defaults.lockscreenMotion,
                lockscreenLyricAlignment = prefs.enumValue(LOCKSCREEN_LYRIC_ALIGNMENT, defaults.lockscreenLyricAlignment),
                autoClearCache = prefs.getBoolean(AUTO_CLEAR_CACHE, defaults.autoClearCache),
                appWhitelistEnabled = prefs.getBoolean(APP_WHITELIST_ENABLED, defaults.appWhitelistEnabled),
                appWhitelistPackages = decodePackageSet(prefs.getString(APP_WHITELIST_PACKAGES, null)),
                tuning = CapsuleTuning.entries.associateWith { option ->
                    if (option == CapsuleTuning.TINT_STRENGTH && !prefs.contains(option.key) &&
                        (prefs.contains(LEGACY_FIRST_ROW_TINT) || prefs.contains(LEGACY_SECOND_ROW_TINT))) {
                        migrateTintStrength(prefs.getInt(LEGACY_FIRST_ROW_TINT, 60), prefs.getInt(LEGACY_SECOND_ROW_TINT, 45))
                    } else option.normalize(prefs.getInt(option.key, option.default))
                },
            )
        }

        private inline fun <reified T : Enum<T>> SharedPreferences.enumValue(key: String, fallback: T): T {
            val value = getString(key, null)
            return enumValues<T>().firstOrNull { it.name == value } ?: fallback
        }
    }
}
