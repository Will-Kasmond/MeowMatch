package com.meowmatch.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.meowmatch.R
import com.meowmatch.data.Garment
import com.meowmatch.domain.BotAttachment
import com.meowmatch.domain.GeminiChatMessage
import com.meowmatch.domain.PhotoAnalyzer
import com.meowmatch.ui.GeminiBotUiState
import com.meowmatch.ui.components.ColorSwatchDot
import com.meowmatch.ui.components.GarmentVisualCard
import com.meowmatch.ui.components.MeowFilterChip

/**
 * Conversational Gemini Camera & Wardrobe Stylist Bottom Sheet powered by built-in Function Calling
 * (`identifyAndSaveScannedGarment`, `mixAndMatchOutfit`, `saveCurrentOutfitLook`,
 * `generateNanoBananaVisual`) and Nano Banana lookbook generation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeminiBotModalSheet(
    botState: GeminiBotUiState,
    wardrobe: List<Garment>,
    currentApiKey: String,
    isLookSaved: (List<String>) -> Boolean,
    onDismiss: () -> Unit,
    onSendMessage: (String) -> Unit,
    onAttachPhoto: (android.net.Uri) -> Unit,
    onClearAttachedPhoto: () -> Unit,
    onSaveApiKey: (String) -> Unit,
    onApplyMixToHome: (List<String>) -> Unit,
    onSaveLook: (String, List<String>) -> Unit,
    onOpenGarment: (Garment) -> Unit,
) {
    if (!botState.isOpen) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val listState = rememberLazyListState()
    var inputText by rememberSaveable { mutableStateOf("") }
    var showConfigDialog by rememberSaveable { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAttachPhoto(uri)
        }
    }

    LaunchedEffect(botState.messages.size, botState.isBusy) {
        if (botState.messages.isNotEmpty()) {
            listState.animateScrollToItem(botState.messages.lastIndex)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.90f)
                .imePadding()
                .padding(bottom = 12.dp),
        ) {
            // Header with active Gemini / Nano Banana backend badge + API Key config button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.gemini_bot_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(botState.backendStatus.labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                Surface(
                    onClick = { showConfigDialog = true },
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "API",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

            // Conversation stream
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                items(botState.messages, key = { it.id }) { msg ->
                    ChatMessageBubble(
                        message = msg,
                        wardrobe = wardrobe,
                        isLookSaved = isLookSaved,
                        onApplyMixToHome = { ids ->
                            onApplyMixToHome(ids)
                            onDismiss()
                        },
                        onSaveLook = onSaveLook,
                        onOpenGarment = { g ->
                            onDismiss()
                            onOpenGarment(g)
                        },
                    )
                }

                if (botState.isBusy) {
                    item(key = "gemini_busy") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.gemini_nano_banana_working),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // Active camera scan thumbnail chip (if attached from camera)
            if (botState.activeScanPhotoPath != null) {
                ActiveScanAttachmentBanner(
                    photoPath = botState.activeScanPhotoPath,
                    onClear = onClearAttachedPhoto,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }

            // Quick tool-calling action chips
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 6.dp),
            ) {
                if (botState.activeScanPhotoPath != null) {
                    val promptIdentify = stringResource(R.string.gemini_chip_identify)
                    MeowFilterChip(
                        label = "✨ $promptIdentify",
                        selected = false,
                        onClick = {
                            onSendMessage("Identify this scanned garment, save it to my wardrobe, and mix an outfit around it.")
                        },
                    )
                }
                val chipWork = stringResource(R.string.gemini_chip_mix_work)
                MeowFilterChip(
                    label = chipWork,
                    selected = false,
                    onClick = { onSendMessage("Mix and match a Work outfit from my wardrobe.") },
                )
                val chipCasual = stringResource(R.string.gemini_chip_mix_casual)
                MeowFilterChip(
                    label = chipCasual,
                    selected = false,
                    onClick = { onSendMessage("Mix and match an effortless Casual outfit from my wardrobe.") },
                )
                val chipNano = stringResource(R.string.gemini_chip_nano_flatlay)
                MeowFilterChip(
                    label = "🍌 $chipNano",
                    selected = false,
                    onClick = {
                        onSendMessage("Use Nano Banana to generate a flat-lay lookbook image for my current outfit mix.")
                    },
                )
                val chipSave = stringResource(R.string.gemini_chip_save_look)
                MeowFilterChip(
                    label = chipSave,
                    selected = false,
                    onClick = { onSendMessage("Save this current outfit look to my Saved Looks.") },
                )
            }

            // Composer row with attach-photo + prompt field + send button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                IconButton(
                    onClick = {
                        picker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddPhotoAlternate,
                        contentDescription = stringResource(R.string.add_import_photo),
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.gemini_prompt_placeholder),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f),
                )

                Spacer(Modifier.width(8.dp))

                Surface(
                    onClick = {
                        if (inputText.isNotBlank() && !botState.isBusy) {
                            val toSend = inputText
                            inputText = ""
                            onSendMessage(toSend)
                        }
                    },
                    shape = CircleShape,
                    color = if (inputText.isNotBlank() && !botState.isBusy) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    modifier = Modifier.size(46.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Send,
                            contentDescription = null,
                            tint = if (inputText.isNotBlank() && !botState.isBusy) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }

    if (showConfigDialog) {
        var draftKey by remember(currentApiKey) { mutableStateOf(currentApiKey) }
        AlertDialog(
            onDismissRequest = { showConfigDialog = false },
            title = { Text(stringResource(R.string.gemini_config_title)) },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.gemini_config_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.gemini_api_key_label),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = draftKey,
                        onValueChange = { draftKey = it },
                        placeholder = { Text(stringResource(R.string.gemini_api_key_placeholder)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            dismissButton = {
                if (currentApiKey.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            onSaveApiKey("")
                            showConfigDialog = false
                        },
                    ) {
                        Text(stringResource(R.string.gemini_api_key_clear))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSaveApiKey(draftKey)
                        showConfigDialog = false
                    },
                ) {
                    Text(stringResource(R.string.gemini_api_key_save))
                }
            },
        )
    }
}

@Composable
private fun ActiveScanAttachmentBanner(
    photoPath: String,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bmp by produceState<Bitmap?>(initialValue = null, photoPath) {
        value = PhotoAnalyzer.loadDownsampledBitmap(photoPath, maxDimension = 160)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            val preview = bmp
            if (preview != null) {
                Image(
                    bitmap = preview.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
                Spacer(Modifier.width(10.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.add_photo_preview),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text = stringResource(R.string.gemini_chip_identify),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onClear, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: GeminiChatMessage,
    wardrobe: List<Garment>,
    isLookSaved: (List<String>) -> Boolean,
    onApplyMixToHome: (List<String>) -> Unit,
    onSaveLook: (String, List<String>) -> Unit,
    onOpenGarment: (Garment) -> Unit,
) {
    Column(
        horizontalAlignment = if (message.isUser) Alignment.End else Alignment.Start,
        modifier = Modifier.fillMaxWidth(),
    ) {
        // Executed tool badges (shows Gemini's built-in function calling transparently)
        if (message.executedTools.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 6.dp),
            ) {
                message.executedTools.forEach { toolName ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Build,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(12.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.gemini_tool_called, toolName),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (message.isUser) 18.dp else 6.dp,
                bottomEnd = if (message.isUser) 6.dp else 18.dp,
            ),
            color = if (message.isUser) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            border = if (message.isUser) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth(if (message.isUser) 0.84f else 0.96f),
        ) {
            Text(
                text = message.text.replace("**", ""),
                style = MaterialTheme.typography.bodyMedium,
                color = if (message.isUser) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            )
        }

        // Structured attachment cards produced by function calls & Nano Banana
        message.attachments.forEach { att ->
            Spacer(Modifier.height(8.dp))
            when (att) {
                is BotAttachment.IdentifiedItem -> {
                    IdentifiedItemCard(
                        item = att,
                        savedGarment = att.savedGarmentId?.let { id -> wardrobe.firstOrNull { it.id == id } },
                        onOpenGarment = onOpenGarment,
                    )
                }

                is BotAttachment.OutfitProposal -> {
                    val pieces = att.garmentIds.mapNotNull { id -> wardrobe.firstOrNull { it.id == id } }
                    if (pieces.isNotEmpty()) {
                        OutfitProposalCard(
                            title = att.lookTitle,
                            pieces = pieces,
                            saved = isLookSaved(att.garmentIds),
                            onApplyHome = { onApplyMixToHome(att.garmentIds) },
                            onSaveLook = { onSaveLook(att.lookTitle, att.garmentIds) },
                            onOpenGarment = onOpenGarment,
                        )
                    }
                }

                is BotAttachment.NanoBananaRender -> {
                    NanoBananaRenderCard(render = att)
                }
            }
        }
    }
}

@Composable
private fun IdentifiedItemCard(
    item: BotAttachment.IdentifiedItem,
    savedGarment: Garment?,
    onOpenGarment: (Garment) -> Unit,
) {
    val displayGarment = savedGarment ?: Garment(
        id = "temp",
        name = item.name,
        category = item.category,
        color = item.color,
        occasions = item.occasions,
        photoPath = item.photoPath,
        addedAt = 0L,
    )

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth(0.96f)
            .let { mod ->
                if (savedGarment != null) mod.clickable { onOpenGarment(savedGarment) } else mod
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp),
        ) {
            GarmentVisualCard(
                garment = displayGarment,
                cornerRadius = 14.dp,
                modifier = Modifier.size(68.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ColorSwatchDot(color = item.color, size = 12.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${stringResource(item.category.label)} · ${stringResource(item.color.label)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.gemini_card_saved_item),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun OutfitProposalCard(
    title: String,
    pieces: List<Garment>,
    saved: Boolean,
    onApplyHome: () -> Unit,
    onSaveLook: () -> Unit,
    onOpenGarment: (Garment) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(0.96f),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.gemini_card_outfit_ready).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                pieces.forEach { piece ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onOpenGarment(piece) },
                    ) {
                        GarmentVisualCard(
                            garment = piece,
                            cornerRadius = 14.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = piece.name,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(
                    onClick = onSaveLook,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (saved) R.string.gemini_card_look_saved else R.string.gemini_card_save_look
                        ),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }

                Button(
                    onClick = onApplyHome,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.gemini_card_apply_home),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun NanoBananaRenderCard(render: BotAttachment.NanoBananaRender) {
    val bmp by produceState<Bitmap?>(initialValue = null, render.imagePath) {
        value = PhotoAnalyzer.loadDownsampledBitmap(render.imagePath, maxDimension = 960)
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(0.96f),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (render.isGenerativeCloud) {
                        "${stringResource(R.string.gemini_card_nano_preview)} · Nano Banana 3"
                    } else {
                        stringResource(R.string.gemini_card_nano_preview)
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.secondary,
                )
            }

            Spacer(Modifier.height(8.dp))

            val loaded = bmp
            if (loaded != null) {
                Image(
                    bitmap = loaded.asImageBitmap(),
                    contentDescription = render.caption,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.22f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = render.caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
