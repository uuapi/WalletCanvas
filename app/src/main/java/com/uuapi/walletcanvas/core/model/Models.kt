package com.uuapi.walletcanvas.core.model

/** Stable identity of a card, derived from its artwork URL and historical aliases. */
data class CardKey(
    val urlSha256: String,
    val canonicalUrl: String = "",
    val displayName: String? = null,
    val kind: CardKind = CardKind.UNKNOWN,
)

enum class CardKind { PAYMENT, TRANSIT, PASS, UNKNOWN }

data class CardInfo(
    val key: CardKey,
    val artUrl: String,
    val label: String,
    val kind: CardKind = CardKind.UNKNOWN,
    val lastSeenAt: Long = 0L,
    val appearanceCount: Int = 0,
)

data class LayerSpec(
    val name: String = "",
    val visible: Boolean = true,
    val x: Float = 0f,
    val y: Float = 0f,
    val scale: Float = 1f,
    val alpha: Float = 1f,
    /** shape | text | dot | image | sticker */
    val kind: String = "shape",
    /** Text for kind = text; built-in sticker id for kind = sticker. */
    val text: String = "",
    val color: Int = -1,
    /** Text size (for kind = text) as a fraction of card height. */
    val size: Float = 0.06f,
    val bold: Boolean = true,
    val shadow: Boolean = false,
    /** Text alignment around x: left | center | right */
    val align: String = "left",
    /** sans | serif | monospace | cursive */
    val typeface: String = "sans",
    /** Rotation in degrees around the layer anchor point. */
    val rotation: Float = 0f,
    /** App-private image path for kind = image (sticker). */
    val imagePath: String? = null,
)

/** Fractional rectangle (0..1 of card size): a mosaic redaction area, or the kept badge region. */
data class MosaicRect(
    val x: Float = 0.55f,
    val y: Float = 0.72f,
    val w: Float = 0.35f,
    val h: Float = 0.12f,
)

/** All editable inputs; custom bitmap is referenced by file path, never baked into a previous output. */
data class DesignSpec(
    val id: String,
    val name: String,
    val templateId: String = "custom",
    val sourcePath: String? = null,
    val layers: List<LayerSpec> = emptyList(),
    val brightness: Float = 1f,
    val shade: Float = 0f,
    val showCardName: Boolean = false,
    val cardName: String = "",
    val preserveOriginalBadge: Boolean = false,
    /** App-private path of the downloaded original card art; used for mask and badge retention. */
    val originalPath: String? = null,
    /** Optional photo-derived tint overlay colour (0 = disabled). */
    val tintColor: Int = 0,
    /** Draws a deterministic accent mark derived from the card key so look-alike cards differ. */
    val accentFromCard: Boolean = false,
    /** Custom two-colour gradient base (used when templateId == "gradient"). 0 = unset. */
    val gradientStart: Int = 0,
    val gradientEnd: Int = 0,
    val gradientAngle: Float = 45f,
    /** Redaction rectangles drawn as mosaic over the base image. */
    val mosaicRects: List<MosaicRect> = emptyList(),
    /** Photo orientation: rotation in degrees (0 / 90 / 180 / 270) and horizontal flip. */
    val photoRotation: Int = 0,
    val photoFlip: Boolean = false,
    /** Glossy diagonal highlight overlay and optional outline. */
    val shine: Boolean = false,
    val borderColor: Int = 0,
    /** Outline width as a fraction of card height; 0 = no border. */
    val borderWidth: Float = 0f,
    /** Top fraction of the original card art kept as badge overlay (0.08–0.5). */
    val badgeTopFraction: Float = 0.24f,
    /** Manual normalized rect of the original card art kept as badge overlay; null = top band. */
    val badgeRegion: MosaicRect? = null,
    val updatedAt: Long = System.currentTimeMillis(),
)

data class CardDesign(
    val cardKey: String,
    val listDesignId: String? = null,
    val tapDesignId: String? = null,
    val enabled: Boolean = true,
    val revision: Long = 0L,
    /** User label for grouping/search, e.g. "主力" / "公交". */
    val tag: String = "",
    /** Previous slot mappings encoded as "listId|tapId", newest last (max 5). */
    val history: List<String> = emptyList(),
    /** Per-card privacy: only this card is served the privacy artwork. */
    val hidden: Boolean = false,
    /** Per-card rotation: design ids picked by epoch day (empty = off). */
    val rotateDesignIds: List<String> = emptyList(),
)

data class BridgeConfig(
    val version: Int = 1,
    val globalMode: String = "normal", // normal | privacy | demo
    val activeTheme: String = "default",
    /** Fill colour of the privacy card (ARGB); 0 = built-in default #262A32. */
    val privacyColor: Int = 0,
    val cards: Map<String, CardDesign> = emptyMap(),
    val designs: Map<String, DesignSpec> = emptyMap(),
    val autoSkinNewCards: Boolean = false,
    val autoImageLoaderHook: Boolean = true,
    val rules: List<SkinRule> = emptyList(),
    val hookSignatures: List<HookSignatureSpec> = emptyList(),
)

data class SkinRule(
    val trigger: String = "dark_mode", // dark_mode | schedule | schedule_weekend | daily_rotate | charging | low_battery
    val theme: String = "night",
    val enabled: Boolean = false,
    /** For schedule: local-time window [startMinute, endMinute); -1 means unset. */
    val startMinute: Int = -1,
    val endMinute: Int = -1,
    /** For daily_rotate: candidate design ids rotated by epoch day. */
    val themes: List<String> = emptyList(),
    /** Bitmask Mon=bit0 … Sun=bit6; 127 = every day. */
    val daysMask: Int = 127,
    /** Additional windows encoded as "start-end" minutes of day, e.g. "1320-420". */
    val windows: List<String> = emptyList(),
)

/** M0-configurable hook site; real obfuscated signatures are filled by on-device probing. */
data class HookSignatureSpec(
    val className: String,
    val methodName: String,
    val parameterTypes: List<String> = emptyList(),
    val urlArgIndex: Int = 0,
    val replaceMode: String = "arg", // arg | result | observe (passive, records URLs in seen.json)
    val enabled: Boolean = true,
    /** Optional context override ("list" / "tap" / "auto"); blank lets the hook infer it. */
    val context: String = "",
)

data class StatusInfo(
    val state: String = "idle", // idle | loading | active | observing | unconfigured | failed
    val walletVersion: String = "",
    /** All mounted hook sites (replace sites + passive observe sites). */
    val hookSites: Int = 0,
    /** Mounted sites that can actually swap card art (arg/result modes, never observe). */
    val replaceSites: Int = 0,
    val lastUpdate: Long = 0L,
    val message: String = "",
    val resolveCount: Int = 0,
    val hitCount: Int = 0,
    val lastResolve: String = "",
    /** Hook sites suggested from the call stack of auto-detected Glide/Coil loads. */
    val suggestedSites: List<HookSignatureSpec> = emptyList(),
    /** Image-request setters found by the structural probe for this Wallet build. */
    val autoSites: List<HookSignatureSpec> = emptyList(),
)

data class SeenEntry(
    val url: String,
    val sha256: String,
    val context: String = "unknown",
    val seenAt: Long = System.currentTimeMillis(),
) {
    val label: String get() = url.substringAfterLast('/').substringBefore('?').take(36).ifBlank { sha256.take(12) }
}

enum class TimelineKind { APPLY, RESTORE, DETECT, STATUS, BACKUP, HOOK }

data class TimelineEvent(
    val id: Long = System.currentTimeMillis(),
    val kind: TimelineKind,
    val title: String,
    val detail: String = "",
)

data class ApplyResult(
    val ok: Boolean,
    val message: String,
    val revision: Long = 0L,
)
