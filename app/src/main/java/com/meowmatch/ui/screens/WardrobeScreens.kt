package com.meowmatch.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.meowmatch.R
import com.meowmatch.data.Category
import com.meowmatch.data.Garment
import com.meowmatch.data.GarmentColor
import com.meowmatch.data.MeasurementType
import com.meowmatch.data.Occasion
import com.meowmatch.data.Undertone
import com.meowmatch.data.Units
import com.meowmatch.domain.OutfitEngine
import com.meowmatch.ui.components.ColorOptionPill
import com.meowmatch.ui.components.ColorSwatchDot
import com.meowmatch.ui.components.GarmentVisualCard
import com.meowmatch.ui.components.MeasurementStepperRow
import com.meowmatch.ui.components.MeowFilterChip
import com.meowmatch.ui.components.PrimaryPillButton

private enum class WardrobeSort(val labelRes: Int) {
    RECENT(R.string.wardrobe_sort_recent),
    NAME(R.string.wardrobe_sort_name),
    COLOR(R.string.wardrobe_sort_color),
}

/**
 * Categorised Digital Wardrobe screen (Figma Page 5).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WardrobeScreen(
    contentPadding: PaddingValues,
    garments: List<Garment>,
    onOpenGarment: (Garment) -> Unit,
    onAddClick: () -> Unit,
) {
    var selectedCategory by rememberSaveable { mutableStateOf<Category?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var sortBy by rememberSaveable { mutableStateOf(WardrobeSort.RECENT) }
    var sortMenuOpen by remember { mutableStateOf(false) }

    // Pre-resolve localized colour names for search filtering
    val colorNames = GarmentColor.entries.associateWith { stringResource(it.label) }

    val filtered = remember(garments, selectedCategory, searchQuery, sortBy, colorNames) {
        val q = searchQuery.trim().lowercase()
        val base = garments.filter { g ->
            val catOk = selectedCategory == null || g.category == selectedCategory
            val queryOk = q.isEmpty() ||
                g.name.lowercase().contains(q) ||
                colorNames[g.color].orEmpty().lowercase().contains(q)
            catOk && queryOk
        }
        when (sortBy) {
            WardrobeSort.RECENT -> base.sortedByDescending { it.addedAt }
            WardrobeSort.NAME -> base.sortedBy { it.name.lowercase() }
            WardrobeSort.COLOR -> base.sortedBy { it.color.ordinal }
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 4.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
            start = 20.dp,
            end = 20.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .consumeWindowInsets(contentPadding),
    ) {
        item(span = { GridItemSpan(2) }) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.wardrobe_title),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = onAddClick,
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 42.dp),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.home_add_item),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.wardrobe_subtitle, garments.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(14.dp))

                // Category filter grid / pills matching Figma Page 5 ("All · 12", "Tops · 3", ...)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    MeowFilterChip(
                        label = "${stringResource(R.string.category_all)} · ${garments.size}",
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                    )
                    Category.entries.forEach { cat ->
                        val count = garments.count { it.category == cat }
                        MeowFilterChip(
                            label = "${stringResource(cat.label)} · $count",
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.wardrobe_search_placeholder)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(10.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = selectedCategory?.let { stringResource(it.label) }
                            ?: stringResource(R.string.wardrobe_all_pieces),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Box {
                        TextButton(onClick = { sortMenuOpen = true }) {
                            Text(
                                text = stringResource(sortBy.labelRes),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Icon(
                                imageVector = Icons.Outlined.KeyboardArrowDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        DropdownMenu(
                            expanded = sortMenuOpen,
                            onDismissRequest = { sortMenuOpen = false },
                        ) {
                            WardrobeSort.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(option.labelRes)) },
                                    onClick = {
                                        sortBy = option
                                        sortMenuOpen = false
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item(span = { GridItemSpan(2) }) {
                Text(
                    text = stringResource(R.string.wardrobe_no_items),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 32.dp),
                )
            }
        } else {
            items(filtered, key = { it.id }) { garment ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenGarment(garment) },
                ) {
                    GarmentVisualCard(
                        garment = garment,
                        cornerRadius = 18.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.12f),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = garment.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ColorSwatchDot(color = garment.color, size = 12.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "${stringResource(garment.category.label)} · ${stringResource(garment.color.label)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Item Detail screen with Measurements & colour card, dynamic "Goes well with" recommendations,
 * and Stepper-based Edit Item modal sheet (Figma Pages 6–9, 19–21).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ItemDetailScreen(
    contentPadding: PaddingValues,
    garment: Garment,
    allGarments: List<Garment>,
    units: Units,
    undertone: Undertone?,
    onBack: () -> Unit,
    onSelectOtherGarment: (Garment) -> Unit,
    onSaveGarment: (Garment) -> Unit,
    onDeleteGarment: (String) -> Unit,
) {
    var showEditSheet by rememberSaveable { mutableStateOf(false) }

    val pairings = remember(garment, allGarments, undertone) {
        OutfitEngine.goesWellWith(garment, allGarments, undertone)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding(),
            )
            .consumeWindowInsets(contentPadding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        // Breadcrumb & Edit item button (Phase 3 Figure A.3)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            TextButton(
                onClick = onBack,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.detail_back_wardrobe),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            TextButton(onClick = { showEditSheet = true }) {
                Text(
                    text = stringResource(R.string.detail_edit_item),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        GarmentVisualCard(
            garment = garment,
            cornerRadius = 22.dp,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.18f),
        )

        Spacer(Modifier.height(18.dp))

        Text(
            text = garment.name,
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(garment.category.label),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            garment.occasions.forEach { occ ->
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        text = stringResource(occ.label),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // Measurements & colour card (Phase 3 Fix #3: minimum 13sp legible metadata)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.detail_measurements_colour),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    garment.category.measurements.forEach { mType ->
                        val raw = garment.measurements[mType]
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(mType.label),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (raw != null) {
                                    OutfitEngine.formatMeasurement(raw, mType.isLength, units)
                                } else {
                                    stringResource(R.string.detail_not_added)
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ColorSwatchDot(color = garment.color, size = 18.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            R.string.detail_colour_value,
                            stringResource(garment.color.label),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        if (pairings.items.isNotEmpty()) {
            Spacer(Modifier.height(24.dp))
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.detail_goes_well_with),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.detail_in_your_wardrobe),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(pairings.noteRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                pairings.items.forEach { mate ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelectOtherGarment(mate) },
                    ) {
                        GarmentVisualCard(
                            garment = mate,
                            cornerRadius = 14.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1.1f),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = mate.name,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ColorSwatchDot(color = mate.color, size = 10.dp)
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = stringResource(mate.color.label),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }

    if (showEditSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showEditSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            EditGarmentSheetContent(
                garment = garment,
                units = units,
                onDismiss = { showEditSheet = false },
                onSave = { updated ->
                    onSaveGarment(updated)
                    showEditSheet = false
                },
                onDelete = {
                    showEditSheet = false
                    onDeleteGarment(garment.id)
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditGarmentSheetContent(
    garment: Garment,
    units: Units,
    onDismiss: () -> Unit,
    onSave: (Garment) -> Unit,
    onDelete: () -> Unit,
) {
    var name by rememberSaveable(garment.id) { mutableStateOf(garment.name) }
    var color by rememberSaveable(garment.id) { mutableStateOf(garment.color) }
    var occasions by remember(garment.id) { mutableStateOf(garment.occasions) }
    val measurements = remember(garment.id) {
        mutableStateMapOf<MeasurementType, Double>().apply { putAll(garment.measurements) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Text(
            text = stringResource(R.string.edit_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.edit_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(R.string.add_piece_name)) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.add_occasions_label),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            Occasion.entries.forEach { occ ->
                val selected = occ in occasions
                MeowFilterChip(
                    label = stringResource(occ.label),
                    selected = selected,
                    onClick = { occasions = if (selected) occasions - occ else occasions + occ },
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        Text(
            text = stringResource(R.string.edit_measurements_header),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            garment.category.measurements.forEach { mType ->
                MeasurementStepperRow(
                    label = stringResource(mType.label),
                    valueCm = measurements[mType],
                    startCm = mType.start,
                    isLength = mType.isLength,
                    units = units,
                    stepCm = OutfitEngine.stepCm(mType, units),
                    onChange = { next ->
                        if (next == null) measurements.remove(mType) else measurements[mType] = next
                    },
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            ColorSwatchDot(color = color, size = 18.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.detail_colour_value, stringResource(color.label)),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(10.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            GarmentColor.entries.forEach { gc ->
                ColorOptionPill(
                    color = gc,
                    selected = color == gc,
                    onClick = { color = gc },
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        TextButton(
            onClick = onDelete,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.edit_delete_item))
        }

        Spacer(Modifier.height(10.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .weight(0.9f)
                    .height(52.dp),
            ) {
                Text(
                    text = stringResource(R.string.edit_cancel),
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            PrimaryPillButton(
                text = stringResource(R.string.edit_save),
                onClick = {
                    onSave(
                        garment.copy(
                            name = name.trim().ifBlank { garment.name },
                            color = color,
                            occasions = occasions,
                            measurements = measurements.toMap(),
                        )
                    )
                },
                modifier = Modifier.weight(1.3f),
            )
        }

        Spacer(Modifier.height(24.dp))
    }
}
