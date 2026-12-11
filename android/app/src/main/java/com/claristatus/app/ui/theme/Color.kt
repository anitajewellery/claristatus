package com.claristatus.app.ui.theme

import androidx.compose.ui.graphics.Color

// Premium Emerald & Obsidian Palette
val EmeraldPrimary = Color(0xFF00E676)
val EmeraldLight = Color(0xFF69F0AE)
// Blue accent (UI pack C5: previously misnamed as an emerald).
val AccentBlue = Color(0xFF00B0FF)

val ObsidianBackground = Color(0xFF0F141C)
val ObsidianSurface = Color(0xFF192231)
val ObsidianCard = Color(0xFF222D40)
val ObsidianBorder = Color(0xFF2D3C55)

val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)

// Warning amber (Material Amber 500) for the "PC not found" state in
// CompanionSendDialog. Referenced at CompanionSendDialog.kt:208 but
// never defined on main — the app did not compile without it (UI
// pack A1).
val WarningYellow = Color(0xFFFFC107)
val ErrorRed = Color(0xFFFF5252)
val SuccessGreen = Color(0xFF00E676)
val BadgeHd = Color(0xFF7C4DFF)

// Editor card palette (UI pack C1). The card is a light sheet over the
// dark Obsidian UI, so it keeps its own light colours; these tokens are
// the exact values the card hard-coded before, moved here unchanged.
// EditorEmerald (0xFF10B981) is deliberately not EmeraldPrimary
// (0xFF00E676): the card's green differs, and unifying them would be a
// visual change, not tokenisation.
val EditorCardBackground = Color(0xFFF1F5F9)
val EditorPanelBackground = Color(0xFFF8FAFC)
val EditorBorderLight = Color(0xFFE2E8F0)
val EditorBorder = Color(0xFFCBD5E1)
val EditorInk = Color(0xFF1E293B)
val EditorInkStrong = Color(0xFF0F172A)
val EditorTextLabel = Color(0xFF334155)
val EditorTextMuted = Color(0xFF64748B)
val EditorMutedFill = Color(0xFF94A3B8)
val EditorSelectionBlue = Color(0xFF2563EB)
val EditorEmerald = Color(0xFF10B981)
val EditorBadgeRed = Color(0xFFEF4444)
