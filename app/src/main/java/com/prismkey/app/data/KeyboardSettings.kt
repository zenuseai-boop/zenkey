package com.prismkey.app.data

enum class KeyboardStyle { GLASS, MOCHI }
enum class KeyTheme { SMOKE, LIGHT, NIGHT }

/**
 * Everything the user can control about the keyboard's size, look and behaviour.
 * Stored by PrefsManager, applied live by both the keyboard service and the in-app preview.
 */
data class KeyboardSettings(
    val style: KeyboardStyle = KeyboardStyle.GLASS,
    val floatingMode: Boolean = true,
    /** Keyboard width as % of available width (70..100). */
    val widthPct: Int = 100,
    /** Key height as % of key width (80..170). 100 = perfect circles like the design. */
    val keyHeightPct: Int = 100,
    /** Gap between keys in dp (2..12). */
    val keyGapDp: Int = 5,
    /** 100 = fully round keys, 0 = square keys. */
    val roundnessPct: Int = 100,
    /** Key label size (80..140 %). */
    val fontScalePct: Int = 100,
    /** Extra space under the keyboard in dp (0..64). */
    val bottomMarginDp: Int = 0,
    /** Horizontal position: -1 = left, 0 = centre, 1 = right. */
    val posX: Float = 0f,
    /** Vertical floating lift in dp (0 = docked at bottom, up to 260dp upward for games/floating). */
    val posY: Float = 0f,
    val theme: KeyTheme = KeyTheme.SMOKE,
    /** Panel opacity (30..100 %). */
    val glassOpacityPct: Int = 72,
    /** Glass blur behind the keyboard (Android 12+), 0 = off. */
    val blurRadius: Int = 40,
    val showSuggestions: Boolean = true,
    val showShortcuts: Boolean = true,
    val showHandle: Boolean = true,
    val hapticEnabled: Boolean = true,
    val hapticMs: Int = 12,
    val soundEnabled: Boolean = false,
    /** Fix obvious English typos when space is pressed (backspace right after = undo). */
    val autoCorrect: Boolean = true
)
