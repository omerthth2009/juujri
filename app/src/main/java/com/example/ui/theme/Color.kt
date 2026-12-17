package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// -----------------------------------------------------------------------------
// Wesal Unified Color Palette — Frost Glass (Cool Gray + Azure Mist) & Night Indigo
// -----------------------------------------------------------------------------

// Dark Surface Ladder (Layered Midnight Indigo Slate)
val ObsidianCanvasVoid = Color(0xFF090D16)       // Deepest app canvas & scrim base
val ObsidianCanvasBase = Color(0xFF0D1320)       // Primary dark screen background
val ObsidianSurfaceBase = Color(0xFF131B2B)      // Header / navigation dock / base containers
val ObsidianSurfaceGrouped = Color(0xFF172033)   // Grouped panels & list sections
val ObsidianSurfaceElevated = Color(0xFF1D283E)  // Bottom sheets, dialogs, popovers
val ObsidianSurfaceOverlay = Color(0xFF24314B)   // Pressed/active elevated controls
val ObsidianSurfaceInput = Color(0xFF111826)     // Recessed text inputs & search pills

// Dark Hairlines & Lighting
val ObsidianBorderHairline = Color(0xFF29354D)
val ObsidianBorderSubtle = Color(0xFF1E283C)
val ObsidianShadowAmbient = Color(0x52030712)

// Dark Ink Hierarchy (High-contrast neutral silver/alabaster)
val ObsidianInkPrimary = Color(0xFFF3F6FC)       // Headings, display names, message body
val ObsidianInkSecondary = Color(0xFFAAB6C9)     // Subtitles, message previews, descriptions
val ObsidianInkMuted = Color(0xFF76859C)         // Timestamps, captions, metadata counters
val ObsidianInkDisabled = Color(0xFF4C596E)      // Disabled labels & controls

// Signature Night Accent (Electric Azure Indigo — replacing WhatsApp green)
val EmeraldJadeSolid = Color(0xFF3B7BF2)         // Primary buttons, active FAB, unread pill
val EmeraldJadeInk = Color(0xFF6BA3FF)           // Active nav text, @handles, focused borders
val EmeraldJadeBright = Color(0xFF5692FA)        // Subtle gradient end / shimmer accent
val EmeraldJadeSoft = Color(0xFF192948)          // Selected chip & tonal container fill
val EmeraldJadeOnSoft = Color(0xFFD6E6FF)        // Ink inside tonal container

// Light Surface Ladder (Signature Cool Gray + Subtle Light Blue on Frosted White Glass)
val AlabasterCanvasBase = Color(0xFFF2F5FA)      // Crisp airy cool-gray base with subtle sky hint
val AlabasterSurfaceBase = Color(0xFAFFFFFF)     // Crisp frosted white-glass header & floating dock
val AlabasterSurfaceGrouped = Color(0xFFF9FBFE)  // Soft luminous white-gray glass panels
val AlabasterSurfaceElevated = Color(0xFFFFFFFF) // Elevated popovers & sheets
val AlabasterSurfaceInput = Color(0xFFE9EFF7)    // Cool silver-blue search & composer pills

val AlabasterBorderHairline = Color(0xFFD3DFEE)  // Crisp silver-blue glass rim border
val AlabasterBorderSubtle = Color(0xFFE2EAF4)
val AlabasterShadowAmbient = Color(0x181E3A5F)   // Cool slate-blue soft ambient shadow

val AlabasterInkPrimary = Color(0xFF0F172A)      // Crisp deep slate-navy (ultra legible)
val AlabasterInkSecondary = Color(0xFF475569)    // Clean cool slate gray
val AlabasterInkMuted = Color(0xFF7A879A)        // Subtle metadata timestamps
val AlabasterInkDisabled = Color(0xFFA2AEBF)

val AlabasterAccentSolid = Color(0xFF2B6CE6)     // Signature Wesal Azure
val AlabasterAccentInk = Color(0xFF1D54C4)       // Crisp interactive azure ink on white glass

// Message Bubble Tokens
val SentBubbleContent = Color(0xFFFFFFFF)
val SentBubbleSubtext = Color(0xFFDCEBFF)

// Semantic State Colors (Consistent across every screen)
val SemanticSuccess = Color(0xFF16A34A)
val SemanticWarning = Color(0xFFD97706)
val SemanticError = Color(0xFFE5484D)
val SemanticInfo = Color(0xFF0EA5E9)
val ReadCheckTint = Color(0xFF7DD3FC)
val StatusSeenMuted = Color(0xFF7A879A)
val ReactionChipBgDark = Color(0xFF1D283E)
val MediaScrimDark = Color(0xD6080B12)

// Harmonized avatar hues (crisp modern slate/azure/berry palette)
val AvatarPalette = listOf(
    Color(0xFF2B6CE6),
    Color(0xFF0284C7),
    Color(0xFF4F46E5),
    Color(0xFF0D9488),
    Color(0xFF3B82F6),
    Color(0xFF475569),
    Color(0xFF7C3AED),
    Color(0xFFB45309),
    Color(0xFFBE185D),
    Color(0xFF1D4ED8),
    Color(0xFF334155),
    Color(0xFF0369A1),
)
