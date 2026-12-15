package com.meowmatch.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Stores the wardrobe and saved looks on-device as JSON. Photos live in `filesDir/photos`.
 * Nothing leaves the device.
 */
class WardrobeRepository(context: Context, private val scope: CoroutineScope) {

    private val file = File(context.filesDir, "wardrobe.json")
    val photoDir: File = File(context.filesDir, "photos").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true; allowStructuredMapKeys = true }
    private val writeLock = Mutex()

    private val _data = MutableStateFlow<WardrobeData?>(null)
    /** `null` until loaded from disk. */
    val data: StateFlow<WardrobeData?> = _data.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            val loaded = runCatching { json.decodeFromString<WardrobeData>(file.readText()) }.getOrNull()
            _data.value = loaded ?: SeedData.wardrobe().also { persist(it) }
        }
    }

    fun newPhotoFile(): File = File(photoDir, "garment_${UUID.randomUUID()}.jpg")

    fun addGarment(garment: Garment) = mutate { it.copy(garments = listOf(garment) + it.garments) }

    fun updateGarment(garment: Garment) = mutate { d ->
        d.copy(garments = d.garments.map { if (it.id == garment.id) garment else it })
    }

    fun deleteGarment(id: String) = mutate { d ->
        d.garments.firstOrNull { it.id == id }?.photoPath?.let { File(it).delete() }
        d.copy(
            garments = d.garments.filterNot { it.id == id },
            // A saved outfit that loses a piece is no longer a complete look.
            savedLooks = d.savedLooks.filterNot { id in it.garmentIds },
        )
    }

    fun saveLook(look: SavedLook) = mutate { it.copy(savedLooks = listOf(look) + it.savedLooks) }

    fun removeLook(id: String) = mutate { d -> d.copy(savedLooks = d.savedLooks.filterNot { it.id == id }) }

    fun resetToDemo() = mutate {
        photoDir.listFiles()?.forEach(File::delete)
        SeedData.wardrobe()
    }

    fun clearAll() = mutate {
        photoDir.listFiles()?.forEach(File::delete)
        WardrobeData()
    }

    private fun mutate(block: (WardrobeData) -> WardrobeData) {
        scope.launch(Dispatchers.IO) {
            writeLock.withLock {
                var updated: WardrobeData? = null
                _data.update { current -> block(current ?: WardrobeData()).also { updated = it } }
                updated?.let { persist(it) }
            }
        }
    }

    private suspend fun persist(d: WardrobeData) = withContext(Dispatchers.IO) {
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(json.encodeToString(WardrobeData.serializer(), d))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
