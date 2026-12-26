package com.uuapi.walletcanvas.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.scale
import com.uuapi.apkuikit.ApkUiKitText
import com.uuapi.apkuikit.ApkUiTextRole
import com.uuapi.apkuikit.StyleIcon
import com.uuapi.apkuikit.StatusTag
import com.uuapi.apkuikit.TopBarTitle
import com.uuapi.apkuikit.theme.LocalApkUiStyle
import com.uuapi.apkuikit.theme.StatusLevel
import com.uuapi.apkuikit.theme.statusColor
import com.uuapi.apkuikit.theme.styleShapeTile
import com.uuapi.apkuikit.theme.styleSurface
import com.uuapi.walletcanvas.R
import com.uuapi.walletcanvas.core.artwork.ArtworkComposer
import com.uuapi.walletcanvas.core.artwork.DesignCatalog
import com.uuapi.walletcanvas.core.model.DesignSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** WalletCanvas brand gradient: violet → blue → cyan. Shared by every hero and accent. */
val WcBrandViolet = Color(0xFF8B5CF6)
val WcBrandBlue = Color(0xFF4F8BFF)
val WcBrandCyan = Color(0xFF22D3EE)

val WcBrandBrush: Brush = Brush.linearGradient(listOf(WcBrandViolet, WcBrandBlue, WcBrandCyan))

/** Page title with the horizontal breathing room TopBarTitle itself does not add. */
@Composable
fun WcPageTitle(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp, top = 20.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            TopBarTitle(title, subtitle)
        }
        trailing?.invoke()
    }
}

/** Small translucent capsule used on top of the brand hero to carry a status dot + label. */
@Composable
fun WcHeroTag(text: String, dot: Color = Color.White) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.22f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1)
    }
}

/** Dot colour that reads on the brand gradient for each status level. */
fun wcLevelDot(level: StatusLevel): Color = when (level) {
    StatusLevel.OK -> Color(0xFF86EFAC)
    StatusLevel.WARN -> Color(0xFFFDE68A)
    StatusLevel.FAIL -> Color(0xFFFCA5A5)
    StatusLevel.INFO -> Color(0xFFBAE6FD)
    StatusLevel.UNKNOWN -> Color.White
}

/**
 * Brand-gradient hero card: eyebrow tag, headline, supporting message and optional footer
 * content, decorated with soft concentric rings on the right-hand side.
 */
@Composable
fun WcHero(
    eyebrow: String,
    headline: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    level: StatusLevel? = null,
    footer: (@Composable () -> Unit)? = null,
) {
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(WcBrandBrush)) {
        Canvas(Modifier.matchParentSize()) {
            val h = size.height
            val w = size.width
            drawCircle(
                color = Color.White.copy(alpha = 0.16f),
                radius = h * 0.78f,
                center = Offset(w * 0.95f, -h * 0.10f),
                style = Stroke(width = h * 0.085f),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.10f),
                radius = h * 0.50f,
                center = Offset(w * 0.90f, h * 0.98f),
                style = Stroke(width = h * 0.065f),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.08f),
                radius = h * 0.30f,
                center = Offset(w * 0.06f, h * 1.16f),
            )
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 20.dp)) {
            WcHeroTag(eyebrow, dot = level?.let { wcLevelDot(it) } ?: Color.White)
            Spacer(Modifier.height(12.dp))
            Text(
                headline,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, lineHeight = 31.sp),
                color = Color.White,
            )
            if (!message.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.88f),
                )
            }
            if (footer != null) {
                Spacer(Modifier.height(16.dp))
                footer()
            }
        }
    }
}

/** Rounded tinted icon chip used in tiles, rows and headers. */
@Composable
fun WcIconBadge(
    icon: Int,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    container: Color = tint.copy(alpha = 0.13f),
    size: Dp = 40.dp,
    iconSize: Dp = 21.dp,
) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * 0.34f)).background(container),
        contentAlignment = Alignment.Center,
    ) {
        StyleIcon(icon = icon, contentDescription = null, modifier = Modifier.size(iconSize), tint = tint)
    }
}

/** Dashboard metric tile with icon badge, big number and status tag. */
@Composable
fun WcMetricTile(
    icon: Int,
    label: String,
    value: String,
    statusText: String,
    level: StatusLevel,
    modifier: Modifier = Modifier,
    caption: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val style = LocalApkUiStyle.current
    val tileShape = styleShapeTile(style)
    val tone = when (level) {
        StatusLevel.OK -> statusColor(StatusLevel.OK)
        StatusLevel.WARN, StatusLevel.FAIL -> statusColor(StatusLevel.WARN)
        else -> scheme.primary
    }
    Column(
        modifier.clip(tileShape).styleSurface(shape = tileShape, containerColor = scheme.surfaceContainerLow)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WcIconBadge(icon = icon, tint = tone, size = 30.dp, iconSize = 16.dp)
            Spacer(Modifier.width(8.dp))
            ApkUiKitText(label, role = ApkUiTextRole.Note, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            value,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
            color = scheme.onSurface,
            maxLines = 1,
        )
        if (!caption.isNullOrBlank()) {
            ApkUiKitText(caption, role = ApkUiTextRole.Note, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(6.dp))
        StatusTag(text = statusText, level = level)
    }
}

/** Checklist row: tinted pass / attention badge, title, detail and status tag. */
@Composable
fun WcCheckRow(title: String, ok: Boolean, detail: String, modifier: Modifier = Modifier) {
    val tone = if (ok) statusColor(StatusLevel.OK) else statusColor(StatusLevel.WARN)
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WcIconBadge(
            icon = if (ok) R.drawable.ic_ui_check else R.drawable.ic_ui_close,
            tint = tone,
            container = tone.copy(alpha = 0.14f),
            size = 34.dp,
            iconSize = 18.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            ApkUiKitText(title, role = ApkUiTextRole.ActionLabel)
            Spacer(Modifier.height(2.dp))
            ApkUiKitText(detail, role = ApkUiTextRole.Note)
        }
        Spacer(Modifier.width(8.dp))
        StatusTag(if (ok) "通过" else "待处理", if (ok) StatusLevel.OK else StatusLevel.WARN)
    }
}

/** Numbered step badge + copy, used by the onboarding sheet. */
@Composable
fun WcGuideStep(index: Int, title: String, body: String) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Box(
            Modifier.size(26.dp).clip(CircleShape).background(WcBrandBrush),
            contentAlignment = Alignment.Center,
        ) {
            Text("$index", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            ApkUiKitText(title, role = ApkUiTextRole.ActionLabel, color = scheme.onSurface)
            Spacer(Modifier.height(2.dp))
            ApkUiKitText(body, role = ApkUiTextRole.Note)
        }
    }
}

/** In-memory LRU of rendered card thumbnails so scrolling and tab switches stay instant. */
private object WcCardArtCache {
    private const val MAX = 40
    private val map = object : LinkedHashMap<String, ImageBitmap>(MAX, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > MAX
    }

    @Synchronized
    fun get(key: String): ImageBitmap? = map[key]

    @Synchronized
    fun put(key: String, bitmap: ImageBitmap) {
        map[key] = bitmap
    }
}

private fun renderCardThumb(spec: DesignSpec, cardKey: String): ImageBitmap? {
    val w = 420
    val h = 265
    val plainTemplate = spec.sourcePath == null && spec.layers.isEmpty() && spec.mosaicRects.isEmpty() &&
        !spec.preserveOriginalBadge && !spec.showCardName && !spec.shine && spec.borderColor == 0 &&
        spec.tintColor == 0 && !spec.accentFromCard && spec.brightness == 1f && spec.shade == 0f &&
        spec.templateId in DesignCatalog.ids
    val bitmap = if (plainTemplate) {
        if (spec.templateId == "gradient" && (spec.gradientStart != 0 || spec.gradientEnd != 0)) {
            DesignCatalog.renderGradient(w, h, spec.gradientStart, spec.gradientEnd, spec.gradientAngle)
        } else {
            DesignCatalog.render(spec.templateId, w, h)
        }
    } else {
        val full = ArtworkComposer.composeCard(spec, cardKey)
        if (full.width > w) {
            full.scale(w, (full.height * w / full.width).coerceAtLeast(1))
        } else {
            full
        }
    }
    return bitmap.asImageBitmap()
}

private fun cardArtKey(spec: DesignSpec, cardKey: String): String =
    listOf(
        spec.id, spec.updatedAt, spec.templateId, cardKey,
        spec.gradientStart, spec.gradientEnd, spec.gradientAngle,
        spec.brightness, spec.shade, spec.sourcePath, spec.showCardName, spec.cardName,
        spec.layers.size, spec.mosaicRects.size, spec.shine, spec.borderColor,
    ).joinToString("|")

/**
 * Card-art thumbnail for [spec] rendered off the main thread and cached. When [spec] is null
 * (the card is not skinned) and [originalUrl] is given, the card's original Wallet artwork is
 * loaded from that URL instead; until it arrives (or when it cannot be fetched) a neutral
 * placeholder is shown.
 */
@Composable
fun WcCardArt(
    spec: DesignSpec?,
    cardKey: String,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    originalUrl: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val originalKey = originalUrl?.takeIf { spec == null && it.isNotBlank() }?.let { "orig|" + OriginalArt.keyFor(it) }
    val key = spec?.let { cardArtKey(it, cardKey) } ?: originalKey
    val image by produceState<ImageBitmap?>(initialValue = key?.let { WcCardArtCache.get(it) }, key1 = key) {
        // produceState keeps its state across key changes, so drop the previous key's image first:
        // otherwise a freshly skinned card would keep showing its original artwork (and vice versa).
        value = key?.let { WcCardArtCache.get(it) }
        if (key != null && value == null) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    if (spec != null) renderCardThumb(spec, cardKey)
                    else OriginalArt.load(context.applicationContext, originalUrl.orEmpty())
                }.getOrNull()
            }
            if (loaded != null) {
                WcCardArtCache.put(key, loaded)
                value = loaded
            }
        }
    }
    Box(
        modifier.aspectRatio(1.586f).clip(shape)
            .background(Brush.linearGradient(listOf(scheme.surfaceVariant, scheme.surfaceContainerHighest)))
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = image
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "卡面预览",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            StyleIcon(
                icon = R.drawable.ic_ui_card,
                contentDescription = null,
                modifier = Modifier.size(26.dp),
                tint = scheme.onSurfaceVariant.copy(alpha = 0.55f),
            )
        }
    }
}

/** Small rendered swatch of a built-in design template, used by template pickers. */
@Composable
fun WcTemplateSwatch(
    templateId: String,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
) {
    val key = "tpl|$templateId"
    val image by produceState<ImageBitmap?>(initialValue = WcCardArtCache.get(key), key1 = key) {
        if (value == null) {
            val loaded = withContext(Dispatchers.Default) {
                runCatching { DesignCatalog.render(templateId, 200, 126).asImageBitmap() }.getOrNull()
            }
            if (loaded != null) {
                WcCardArtCache.put(key, loaded)
                value = loaded
            }
        }
    }
    Box(modifier.clip(shape).background(WcBrandBrush)) {
        image?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

/**
 * Selectable design-template tile: rendered swatch, label and optional corner badge. Used by the
 * card picker, batch apply sheet and the design editor so every template list looks the same.
 */
@Composable
fun WcTemplateTile(
    templateId: String,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    badge: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.clip(shape)
            .background(if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) scheme.primary else scheme.outlineVariant.copy(alpha = 0.55f),
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth()) {
            WcTemplateSwatch(
                templateId = templateId,
                modifier = Modifier.fillMaxWidth().aspectRatio(1.586f),
                shape = RoundedCornerShape(11.dp),
            )
            if (badge != null) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(4.dp).clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(badge, style = MaterialTheme.typography.labelSmall, color = Color.White)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (selected) scheme.primary else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Row of template tiles (up to three per row), so callers do not repeat the chunking. */
@Composable
fun WcTemplateGrid(
    templateIds: List<String>,
    modifier: Modifier = Modifier,
    columns: Int = 3,
    labelOf: (String) -> String = { DesignCatalog.label(it) },
    selected: (String) -> Boolean = { false },
    badgeOf: (String) -> String? = { null },
    onPick: (String) -> Unit,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        templateIds.chunked(columns).forEach { rowIds ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowIds.forEach { id ->
                    WcTemplateTile(
                        templateId = id,
                        label = labelOf(id),
                        selected = selected(id),
                        badge = badgeOf(id),
                        onClick = { onPick(id) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(columns - rowIds.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * Style-aware panel for content inside bottom sheets: same surface treatment as [GroupCard]
 * but without GroupCard's built-in 16dp horizontal page margin, so cards align with sheet padding.
 */
@Composable
fun WcPanel(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = styleShapeTile(LocalApkUiStyle.current)
    Column(
        modifier.fillMaxWidth().styleSurface(shape = shape, containerColor = scheme.surfaceContainerLow).padding(contentPadding),
        content = content,
    )
}
