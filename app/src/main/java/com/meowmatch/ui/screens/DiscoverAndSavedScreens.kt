package com.meowmatch.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.meowmatch.data.CommunityLook
import com.meowmatch.data.DiscoverTag
import com.meowmatch.data.Garment
import com.meowmatch.data.SavedLook
import com.meowmatch.data.SeedData
import com.meowmatch.data.StylePreference
import com.meowmatch.ui.components.BookmarkCircleButton
import com.meowmatch.ui.components.ColorSwatchDot
import com.meowmatch.ui.components.CommunityLookVisual
import com.meowmatch.ui.components.GarmentVisualCard
import com.meowmatch.ui.components.MeowFilterChip
import com.meowmatch.ui.components.PrimaryPillButton
import com.meowmatch.ui.theme.EspressoPlum
import com.meowmatch.ui.theme.PastelPink

/**
 * Community Discover feed with search, style filters, wardrobe-overlap counter,
 * and bookmark micro-actions (Figma Page 18).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    contentPadding: PaddingValues,
    userStyle: StylePreference?,
    wardrobe: List<Garment>,
    savedLooks: List<SavedLook>,
    onToggleCommunitySave: (CommunityLook) -> Unit,
    onOpenSavedLooks: () -> Unit,
    onOpenWardrobe: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedTag by rememberSaveable { mutableStateOf<DiscoverTag?>(null) }
    var previewLook by remember { mutableStateOf<CommunityLook?>(null) }

    val savedCommunityIds = remember(savedLooks) {
        savedLooks.mapNotNull { it.communityLookId }.toSet()
    }

    val allLooks = SeedData.community
    val lookTitles = allLooks.associateWith { stringResource(it.title) }
    val lookNotes = allLooks.associateWith { stringResource(it.note) }

    val filtered = remember(allLooks, userStyle, query, selectedTag, lookTitles, lookNotes) {
        val q = query.trim().lowercase()
        allLooks.filter { look ->
            val tagOk = if (selectedTag == null) {
                userStyle == null || look.style == null || look.style == userStyle
            } else {
                selectedTag in look.tags
            }
            val queryOk = q.isEmpty() ||
                look.author.lowercase().contains(q) ||
                look.city.lowercase().contains(q) ||
                lookTitles[look].orEmpty().lowercase().contains(q) ||
                lookNotes[look].orEmpty().lowercase().contains(q)
            tagOk && queryOk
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
        verticalArrangement = Arrangement.spacedBy(18.dp),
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
                        text = stringResource(R.string.discover_title),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    TextButton(onClick = onOpenSavedLooks) {
                        Icon(
                            imageVector = Icons.Outlined.BookmarkBorder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.home_saved_looks),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.discover_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(14.dp))

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.discover_search_placeholder)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(12.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    MeowFilterChip(
                        label = stringResource(R.string.discover_for_you),
                        selected = selectedTag == null,
                        onClick = { selectedTag = null },
                    )
                    DiscoverTag.entries.forEach { tag ->
                        MeowFilterChip(
                            label = stringResource(tag.label),
                            selected = selectedTag == tag,
                            onClick = { selectedTag = tag },
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.discover_styled_by),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        items(filtered, key = { it.id }) { look ->
            val ownedMatches = look.pieces.count { (cat, col) ->
                wardrobe.any { it.category == cat && it.color == col }
            }
            val isSaved = look.id in savedCommunityIds

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { previewLook = look },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.82f),
                ) {
                    CommunityLookVisual(
                        pieces = look.pieces,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = PastelPink.copy(alpha = 0.92f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.discover_wardrobe_match,
                                ownedMatches,
                                look.pieces.size,
                            ),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = EspressoPlum,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    BookmarkCircleButton(
                        saved = isSaved,
                        onClick = { onToggleCommunitySave(look) },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp),
                    )
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = look.author,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "${look.city} · ${stringResource(look.title)}",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(look.note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    previewLook?.let { look ->
        ModalBottomSheet(
            onDismissRequest = { previewLook = null },
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            CommunityLookSheetContent(
                look = look,
                isSaved = look.id in savedCommunityIds,
                onToggleSave = { onToggleCommunitySave(look) },
                onViewWardrobe = {
                    previewLook = null
                    onOpenWardrobe()
                },
                onClose = { previewLook = null },
            )
        }
    }
}

/**
 * Saved Looks collection screen & outfit preview sheet (Figma Pages 11–15).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedLooksScreen(
    contentPadding: PaddingValues,
    savedLooks: List<SavedLook>,
    wardrobe: List<Garment>,
    onBack: () -> Unit,
    onRemoveLook: (String) -> Unit,
    onOpenWardrobe: () -> Unit,
    onOpenGarment: (Garment) -> Unit,
) {
    var activeLook by remember { mutableStateOf<SavedLook?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 4.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
            start = 20.dp,
            end = 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .consumeWindowInsets(contentPadding),
    ) {
        item {
            TextButton(
                onClick = onBack,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.manual_back),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }

            Text(
                text = stringResource(R.string.saved_title),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.saved_subtitle, savedLooks.size),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.saved_recently),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
            )
        }

        if (savedLooks.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.saved_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        } else {
            items(savedLooks, key = { it.id }) { saved ->
                val community = SeedData.communityLook(saved.communityLookId)
                val pieces = saved.garmentIds.mapNotNull { id -> wardrobe.firstOrNull { it.id == id } }

                Surface(
                    onClick = { activeLook = saved },
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(14.dp),
                    ) {
                        if (community != null) {
                            CommunityLookVisual(
                                pieces = community.pieces,
                                modifier = Modifier.size(88.dp),
                            )
                        } else if (pieces.isNotEmpty()) {
                            CommunityLookVisual(
                                pieces = pieces.map { it.category to it.color },
                                modifier = Modifier.size(88.dp),
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = community?.let { stringResource(it.title) }
                                    ?: saved.name.ifBlank { stringResource(R.string.mix_title_soft_structure) },
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (community != null) {
                                    "${community.author} · ${community.city}"
                                } else {
                                    stringResource(
                                        R.string.home_pieces_count,
                                        pieces.size,
                                        stringResource(R.string.mix_sub_elevated),
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            if (community != null) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = stringResource(community.note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    activeLook?.let { saved ->
        val community = SeedData.communityLook(saved.communityLookId)
        val pieces = saved.garmentIds.mapNotNull { id -> wardrobe.firstOrNull { it.id == id } }
        ModalBottomSheet(
            onDismissRequest = { activeLook = null },
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            if (community != null) {
                CommunityLookSheetContent(
                    look = community,
                    isSaved = true,
                    onToggleSave = {
                        onRemoveLook(saved.id)
                        activeLook = null
                    },
                    onViewWardrobe = {
                        activeLook = null
                        onOpenWardrobe()
                    },
                    onClose = { activeLook = null },
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = saved.name.ifBlank { stringResource(R.string.mix_title_soft_structure) },
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        TextButton(onClick = { activeLook = null }) {
                            Text(stringResource(R.string.saved_close))
                        }
                    }
                    Text(
                        text = stringResource(
                            R.string.home_pieces_count,
                            pieces.size,
                            stringResource(R.string.mix_sub_elevated),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        pieces.forEach { g ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        activeLook = null
                                        onOpenGarment(g)
                                    },
                            ) {
                                GarmentVisualCard(
                                    garment = g,
                                    cornerRadius = 14.dp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f),
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = g.name,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    ColorSwatchDot(color = g.color, size = 10.dp)
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(g.color.label),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    TextButton(
                        onClick = {
                            onRemoveLook(saved.id)
                            activeLook = null
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.saved_remove))
                    }
                    Spacer(Modifier.height(8.dp))
                    PrimaryPillButton(
                        text = stringResource(R.string.saved_view_wardrobe),
                        onClick = {
                            activeLook = null
                            onOpenWardrobe()
                        },
                    )
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun CommunityLookSheetContent(
    look: CommunityLook,
    isSaved: Boolean,
    onToggleSave: () -> Unit,
    onViewWardrobe: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(look.title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${look.author} · ${look.city}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            BookmarkCircleButton(saved = isSaved, onClick = onToggleSave)
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onClose) {
                Text(stringResource(R.string.saved_close))
            }
        }

        Spacer(Modifier.height(12.dp))
        CommunityLookVisual(
            pieces = look.pieces,
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp),
        )

        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(look.note),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.saved_pieces_in_look),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            look.pieces.forEach { (cat, col) ->
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        ColorSwatchDot(color = col, size = 14.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "${stringResource(cat.label)} · ${stringResource(col.label)}",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        PrimaryPillButton(
            text = stringResource(R.string.saved_view_wardrobe),
            onClick = onViewWardrobe,
        )
        Spacer(Modifier.height(24.dp))
    }
}
