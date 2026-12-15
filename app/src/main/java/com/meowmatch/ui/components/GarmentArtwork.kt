package com.meowmatch.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.meowmatch.R
import com.meowmatch.data.Category
import com.meowmatch.data.Garment
import com.meowmatch.data.GarmentColor
import com.meowmatch.domain.DailyMix
import com.meowmatch.domain.DailyMixSlot
import com.meowmatch.domain.PhotoAnalyzer
import com.meowmatch.ui.theme.EspressoPlum
import com.meowmatch.ui.theme.PastelPink

/**
 * Displays a garment's real captured/imported photo when present, or a clean editorial
 * studio flat-lay illustration tinted in its [GarmentColor].
 */
@Composable
fun GarmentVisualCard(
    garment: Garment,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = garment.photoPath) {
        value = garment.photoPath?.let { PhotoAnalyzer.loadDownsampledBitmap(it, maxDimension = 720) }
    }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.3f
    val studioBackdrop = if (isDark) Color(0xFF342831) else Color(0xFFE9E2D8)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(studioBackdrop),
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = garment.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            val isSkirt = garment.id.contains("skirt", ignoreCase = true) ||
                garment.name.contains("skirt", ignoreCase = true)
            GarmentSilhouetteCanvas(
                category = garment.category,
                garmentColor = garment.color,
                isSkirt = isSkirt,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
            )
        }
    }
}

@Composable
fun GarmentSilhouetteCanvas(
    category: Category,
    garmentColor: GarmentColor,
    modifier: Modifier = Modifier,
    isSkirt: Boolean = false,
) {
    val fill = Color(garmentColor.argb)
    val outline = if (fill.luminance() > 0.7f) {
        Color(0xFF8C7E75)
    } else if (fill.luminance() < 0.12f) {
        Color(0xFF56535A)
    } else {
        Color(0x441B1419)
    }

    Canvas(modifier = modifier) {
        when (category) {
            Category.TOPS -> drawTopSilhouette(fill, outline)
            Category.BOTTOMS -> if (isSkirt) drawSkirtSilhouette(fill, outline) else drawTrousersSilhouette(fill, outline)
            Category.DRESSES -> drawDressSilhouette(fill, outline)
            Category.LAYERS -> drawBlazerSilhouette(fill, outline)
            Category.SHOES -> drawLoafersSilhouette(fill, outline)
        }
    }
}

/**
 * Interactive flat-lay studio collage on Home ("THE DAILY MIX", Figma Page 4), organized into the
 * 3 dedicated category boxes — in order:
 *
 * 1. **Shirts** — the base shirt/top, optionally comboed side-by-side with a second topwear layer
 *    (e.g. a white Cotton shirt under an Everyday blazer). Each shirt piece swaps independently.
 * 2. **Footwear**
 * 3. **Pants**
 *
 * Every piece carries its own 44dp circular swap button that only re-rolls its own box.
 */
@Composable
fun DailyMixCollage(
    mix: DailyMix,
    canComboShirt: Boolean,
    onSwapSlot: (DailyMixSlot) -> Unit,
    onToggleShirtCombo: () -> Unit,
    onOpenGarment: (Garment) -> Unit,
    onAddGarment: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // ---- BOX 1 — SHIRTS (+ optional topwear combo layer) ----
        MixCategoryBox(
            label = stringResource(
                if (mix.shirtCombo != null) R.string.mix_box_shirts_combo else R.string.mix_box_shirts,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(196.dp),
            trailing = {
                if (canComboShirt) {
                    ComboToggleChip(
                        isComboActive = mix.shirtCombo != null,
                        onClick = onToggleShirtCombo,
                    )
                }
            },
        ) {
            val base = mix.shirtBase
            if (base == null) {
                EmptyBoxTile(
                    label = stringResource(R.string.mix_empty_shirts),
                    onClick = onAddGarment,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SwappablePieceTile(
                        garment = base,
                        onSwap = { onSwapSlot(DailyMixSlot.SHIRT_PRIMARY) },
                        onClick = { onOpenGarment(base) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    val combo = mix.shirtCombo
                    if (combo != null) {
                        SwappablePieceTile(
                            garment = combo,
                            onSwap = { onSwapSlot(DailyMixSlot.SHIRT_COMBO) },
                            onClick = { onOpenGarment(combo) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                }
            }
        }

        // ---- BOX 2 — FOOTWEAR · BOX 3 — PANTS ----
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MixCategoryBox(
                label = stringResource(R.string.mix_box_footwear),
                modifier = Modifier
                    .weight(1f)
                    .height(162.dp),
            ) {
                val footwear = mix.footwear
                if (footwear == null) {
                    EmptyBoxTile(
                        label = stringResource(R.string.mix_empty_footwear),
                        onClick = onAddGarment,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    SwappablePieceTile(
                        garment = footwear,
                        onSwap = { onSwapSlot(DailyMixSlot.FOOTWEAR) },
                        onClick = { onOpenGarment(footwear) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            MixCategoryBox(
                label = stringResource(R.string.mix_box_pants),
                modifier = Modifier
                    .weight(1f)
                    .height(162.dp),
            ) {
                val pants = mix.pants
                if (pants == null) {
                    EmptyBoxTile(
                        label = stringResource(R.string.mix_empty_pants),
                        onClick = onAddGarment,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    SwappablePieceTile(
                        garment = pants,
                        onSwap = { onSwapSlot(DailyMixSlot.PANTS) },
                        onClick = { onOpenGarment(pants) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        // Instructional tooltip pill ("Tap ↻ to swap a piece", Phase 2 DRM)
        Surface(
            shape = RoundedCornerShape(50),
            color = PastelPink.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, Color(0xFFE6C8D2)),
        ) {
            Text(
                text = stringResource(R.string.home_tap_to_swap),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = EspressoPlum,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

/**
 * One dedicated Daily Mix category box (Shirts / Footwear / Pants): a studio board backdrop with a
 * category [label] header and an optional [trailing] action.
 */
@Composable
private fun MixCategoryBox(
    label: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.3f
    val boardColor = if (isDark) Color(0xFF332630) else Color(0xFFE6DFD5)

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(boardColor)
            .padding(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            trailing()
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) { content() }
    }
}

/** "+ Layer" / "Solo" toggle that combos the Shirt box with a second topwear piece. */
@Composable
private fun ComboToggleChip(
    isComboActive: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (isComboActive) PastelPink else MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        border = BorderStroke(1.dp, Color(0xFFE6C8D2)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Icon(
                imageVector = if (isComboActive) Icons.Outlined.Layers else Icons.Outlined.AddCircleOutline,
                contentDescription = stringResource(
                    if (isComboActive) R.string.cd_remove_shirt_combo else R.string.cd_add_shirt_combo,
                ),
                tint = if (isComboActive) EspressoPlum else MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(
                    if (isComboActive) R.string.mix_remove_combo else R.string.mix_add_combo,
                ),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = if (isComboActive) EspressoPlum else MaterialTheme.colorScheme.secondary,
                maxLines = 1,
            )
        }
    }
}

/** Placeholder shown when a category box has nothing in the wardrobe to fill it yet. */
@Composable
private fun EmptyBoxTile(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        modifier = modifier,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize(),
        ) {
            Icon(
                imageVector = Icons.Outlined.AddCircleOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
    }
}

@Composable
private fun SwappablePieceTile(
    garment: Garment,
    onSwap: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = Color.White.copy(alpha = 0.25f),
        modifier = modifier,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            GarmentVisualCard(
                garment = garment,
                cornerRadius = 16.dp,
                modifier = Modifier.fillMaxSize(),
            )
            Surface(
                onClick = onSwap,
                shape = CircleShape,
                color = PastelPink,
                border = BorderStroke(1.dp, Color(0xFFE6C8D2)),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Autorenew,
                        contentDescription = stringResource(R.string.cd_swap_piece, garment.name),
                        tint = EspressoPlum,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/**
 * Editorial collage card for a Discover [CommunityLook].
 */
@Composable
fun CommunityLookVisual(
    pieces: List<Pair<Category, GarmentColor>>,
    modifier: Modifier = Modifier,
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.3f
    val backdrop = if (isDark) Color(0xFF352831) else Color(0xFFE7DFD6)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(backdrop)
            .padding(12.dp),
    ) {
        if (pieces.size >= 3) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GarmentSilhouetteCanvas(
                        category = pieces[0].first,
                        garmentColor = pieces[0].second,
                        modifier = Modifier
                            .weight(1.2f)
                            .fillMaxWidth(),
                    )
                    GarmentSilhouetteCanvas(
                        category = pieces[2].first,
                        garmentColor = pieces[2].second,
                        modifier = Modifier
                            .weight(0.8f)
                            .fillMaxWidth(),
                    )
                }
                GarmentSilhouetteCanvas(
                    category = pieces[1].first,
                    garmentColor = pieces[1].second,
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight(),
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                pieces.forEach { (cat, col) ->
                    GarmentSilhouetteCanvas(
                        category = cat,
                        garmentColor = col,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }
            }
        }
    }
}

// --- Vector Flat-Lay Drawing Helpers ---

private fun DrawScope.drawTopSilhouette(fill: Color, outline: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val s = minOf(w, h)
    val left = cx - s * 0.44f
    val top = h * 0.5f - s * 0.42f

    // Drop shadow
    val path = Path().apply {
        moveTo(cx - s * 0.14f, top + s * 0.06f)
        quadraticTo(cx, top + s * 0.14f, cx + s * 0.14f, top + s * 0.06f)
        lineTo(cx + s * 0.28f, top + s * 0.12f)
        lineTo(left + s * 0.88f, top + s * 0.56f)
        lineTo(left + s * 0.74f, top + s * 0.62f)
        lineTo(cx + s * 0.24f, top + s * 0.30f)
        lineTo(cx + s * 0.24f, top + s * 0.80f)
        lineTo(cx - s * 0.24f, top + s * 0.80f)
        lineTo(cx - s * 0.24f, top + s * 0.30f)
        lineTo(left + s * 0.14f, top + s * 0.62f)
        lineTo(left, top + s * 0.56f)
        lineTo(cx - s * 0.28f, top + s * 0.12f)
        close()
    }
    drawPath(path, fill)
    drawPath(path, outline, style = Stroke(width = s * 0.018f, join = StrokeJoin.Round))

    // Collar rib & subtle vertical knit texture lines
    drawArc(
        color = outline,
        startAngle = 15f,
        sweepAngle = 150f,
        useCenter = false,
        topLeft = Offset(cx - s * 0.14f, top + s * 0.02f),
        size = Size(s * 0.28f, s * 0.13f),
        style = Stroke(width = s * 0.015f, cap = StrokeCap.Round),
    )
    drawLine(
        color = outline.copy(alpha = 0.35f),
        start = Offset(cx, top + s * 0.18f),
        end = Offset(cx, top + s * 0.76f),
        strokeWidth = s * 0.012f,
    )
}

private fun DrawScope.drawTrousersSilhouette(fill: Color, outline: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val s = minOf(w * 1.15f, h)
    val top = h * 0.5f - s * 0.44f

    val path = Path().apply {
        moveTo(cx - s * 0.20f, top + s * 0.04f)
        lineTo(cx + s * 0.20f, top + s * 0.04f)
        lineTo(cx + s * 0.26f, top + s * 0.86f)
        lineTo(cx + s * 0.05f, top + s * 0.86f)
        lineTo(cx, top + s * 0.34f)
        lineTo(cx - s * 0.05f, top + s * 0.86f)
        lineTo(cx - s * 0.26f, top + s * 0.86f)
        close()
    }
    drawPath(path, fill)
    drawPath(path, outline, style = Stroke(width = s * 0.018f, join = StrokeJoin.Round))

    // Waistband & tailored crease lines
    drawLine(
        color = outline,
        start = Offset(cx - s * 0.20f, top + s * 0.11f),
        end = Offset(cx + s * 0.20f, top + s * 0.11f),
        strokeWidth = s * 0.014f,
    )
    drawLine(
        color = outline.copy(alpha = 0.4f),
        start = Offset(cx - s * 0.12f, top + s * 0.15f),
        end = Offset(cx - s * 0.15f, top + s * 0.83f),
        strokeWidth = s * 0.01f,
    )
    drawLine(
        color = outline.copy(alpha = 0.4f),
        start = Offset(cx + s * 0.12f, top + s * 0.15f),
        end = Offset(cx + s * 0.15f, top + s * 0.83f),
        strokeWidth = s * 0.01f,
    )
}

private fun DrawScope.drawSkirtSilhouette(fill: Color, outline: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val s = minOf(w, h)
    val top = h * 0.5f - s * 0.38f

    val path = Path().apply {
        moveTo(cx - s * 0.18f, top + s * 0.06f)
        lineTo(cx + s * 0.18f, top + s * 0.06f)
        lineTo(cx + s * 0.34f, top + s * 0.74f)
        lineTo(cx - s * 0.34f, top + s * 0.74f)
        close()
    }
    drawPath(path, fill)
    drawPath(path, outline, style = Stroke(width = s * 0.018f, join = StrokeJoin.Round))
    for (offset in listOf(-0.12f, 0f, 0.12f)) {
        drawLine(
            color = outline.copy(alpha = 0.4f),
            start = Offset(cx + s * offset * 0.6f, top + s * 0.12f),
            end = Offset(cx + s * offset * 1.4f, top + s * 0.72f),
            strokeWidth = s * 0.011f,
        )
    }
}

private fun DrawScope.drawDressSilhouette(fill: Color, outline: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val s = minOf(w, h)
    val top = h * 0.5f - s * 0.45f

    val path = Path().apply {
        moveTo(cx - s * 0.14f, top + s * 0.05f)
        lineTo(cx, top + s * 0.20f)
        lineTo(cx + s * 0.14f, top + s * 0.05f)
        lineTo(cx + s * 0.26f, top + s * 0.14f)
        lineTo(cx + s * 0.20f, top + s * 0.32f)
        lineTo(cx + s * 0.16f, top + s * 0.38f)
        lineTo(cx + s * 0.32f, top + s * 0.88f)
        lineTo(cx - s * 0.32f, top + s * 0.88f)
        lineTo(cx - s * 0.16f, top + s * 0.38f)
        lineTo(cx - s * 0.20f, top + s * 0.32f)
        lineTo(cx - s * 0.26f, top + s * 0.14f)
        close()
    }
    drawPath(path, fill)
    drawPath(path, outline, style = Stroke(width = s * 0.018f, join = StrokeJoin.Round))
    drawLine(
        color = outline,
        start = Offset(cx - s * 0.16f, top + s * 0.38f),
        end = Offset(cx + s * 0.16f, top + s * 0.38f),
        strokeWidth = s * 0.015f,
    )
}

private fun DrawScope.drawBlazerSilhouette(fill: Color, outline: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val s = minOf(w, h)
    val top = h * 0.5f - s * 0.42f

    val path = Path().apply {
        moveTo(cx - s * 0.12f, top + s * 0.05f)
        lineTo(cx, top + s * 0.34f)
        lineTo(cx + s * 0.12f, top + s * 0.05f)
        lineTo(cx + s * 0.28f, top + s * 0.12f)
        lineTo(cx + s * 0.42f, top + s * 0.68f)
        lineTo(cx + s * 0.30f, top + s * 0.72f)
        lineTo(cx + s * 0.23f, top + s * 0.32f)
        lineTo(cx + s * 0.25f, top + s * 0.82f)
        lineTo(cx - s * 0.25f, top + s * 0.82f)
        lineTo(cx - s * 0.23f, top + s * 0.32f)
        lineTo(cx - s * 0.30f, top + s * 0.72f)
        lineTo(cx - s * 0.42f, top + s * 0.68f)
        lineTo(cx - s * 0.28f, top + s * 0.12f)
        close()
    }
    drawPath(path, fill)
    drawPath(path, outline, style = Stroke(width = s * 0.018f, join = StrokeJoin.Round))

    // Lapels & center seam
    drawLine(
        color = outline,
        start = Offset(cx, top + s * 0.34f),
        end = Offset(cx, top + s * 0.82f),
        strokeWidth = s * 0.015f,
    )
    drawRoundRect(
        color = outline.copy(alpha = 0.5f),
        topLeft = Offset(cx - s * 0.20f, top + s * 0.60f),
        size = Size(s * 0.12f, s * 0.05f),
        cornerRadius = CornerRadius(4f, 4f),
        style = Stroke(width = s * 0.012f),
    )
    drawRoundRect(
        color = outline.copy(alpha = 0.5f),
        topLeft = Offset(cx + s * 0.08f, top + s * 0.60f),
        size = Size(s * 0.12f, s * 0.05f),
        cornerRadius = CornerRadius(4f, 4f),
        style = Stroke(width = s * 0.012f),
    )
}

private fun DrawScope.drawLoafersSilhouette(fill: Color, outline: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val cy = h * 0.52f
    val s = minOf(w, h)

    // Pair of angled top-down loafers (like Figma Page 4 / Page 5)
    for (pairIdx in listOf(-1, 1)) {
        val ox = cx + pairIdx * s * 0.14f
        val oy = cy + pairIdx * s * 0.05f
        val shoe = Path().apply {
            moveTo(ox - s * 0.11f, oy - s * 0.24f)
            quadraticTo(ox, oy - s * 0.31f, ox + s * 0.11f, oy - s * 0.24f)
            quadraticTo(ox + s * 0.14f, oy, ox + s * 0.10f, oy + s * 0.24f)
            quadraticTo(ox, oy + s * 0.30f, ox - s * 0.10f, oy + s * 0.24f)
            quadraticTo(ox - s * 0.14f, oy, ox - s * 0.11f, oy - s * 0.24f)
            close()
        }
        drawPath(shoe, fill)
        drawPath(shoe, outline, style = Stroke(width = s * 0.018f))
        // Penny strap detail
        drawLine(
            color = outline,
            start = Offset(ox - s * 0.09f, oy - s * 0.05f),
            end = Offset(ox + s * 0.09f, oy - s * 0.05f),
            strokeWidth = s * 0.02f,
            cap = StrokeCap.Round,
        )
    }
}
