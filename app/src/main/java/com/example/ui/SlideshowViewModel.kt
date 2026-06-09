package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppSettings
import com.example.data.PlaylistItem
import com.example.data.SlideshowRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

data class MediaAlbum(
    val bucketId: String,
    val albumName: String,
    val photoCount: Int,
    val coverUriString: String
)

data class SlideshowUiState(
    val playlist: List<PlaylistItem> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val isPlaying: Boolean = false,
    val currentImageIndex: Int = -1,
    val countdownRemainingSeconds: Int = 0,
    val isSettingsOpen: Boolean = false,
    val availableAlbums: List<MediaAlbum> = emptyList(),
    val isAlbumSelectorOpen: Boolean = false
)

class SlideshowViewModel(private val repository: SlideshowRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(SlideshowUiState())
    val uiState: StateFlow<SlideshowUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null
    private val history = mutableListOf<Int>()
    private var shuffledIndices = mutableListOf<Int>()

    init {
        // Collect playlist flow
        viewModelScope.launch {
            repository.playlistItems.collect { list ->
                _uiState.update { it.copy(playlist = list) }
                
                // If current index is invalid and we have loaded list, pick the first one
                if (list.isNotEmpty() && _uiState.value.currentImageIndex !in list.indices) {
                    _uiState.update { it.copy(currentImageIndex = 0) }
                }
                
                // Refresh random queue size
                refreshRandomQueue(list.size)
            }
        }

        // Collect settings flow
        viewModelScope.launch {
            repository.settings.collect { settingsObj ->
                val newSettings = settingsObj ?: repository.getSettingsDirect()
                
                _uiState.update { oldState ->
                    oldState.copy(settings = newSettings)
                }

                // Apply initial autoplay setting on startup
                if (newSettings.autoPlayOnStart && !_uiState.value.isPlaying && _uiState.value.playlist.isNotEmpty()) {
                    setPlaying(true)
                } else {
                    resetCountdown()
                }
            }
        }

        // Start timer countdown loop
        startTimerLoop()
    }

    private fun startTimerLoop() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                val state = _uiState.value
                if (state.isPlaying && state.playlist.isNotEmpty()) {
                    if (state.countdownRemainingSeconds > 1) {
                        _uiState.update { it.copy(countdownRemainingSeconds = it.countdownRemainingSeconds - 1) }
                    } else {
                        // Countdown expired, transition to next image
                        switchToNextImage()
                    }
                }
            }
        }
    }

    fun togglePlaying() {
        val nextPlayState = !_uiState.value.isPlaying
        if (nextPlayState && _uiState.value.playlist.isEmpty()) return
        
        setPlaying(nextPlayState)
    }

    private fun setPlaying(playing: Boolean) {
        _uiState.update { it.copy(isPlaying = playing) }
        if (playing) {
            resetCountdown()
        }
    }

    fun nextImage() {
        switchToNextImage()
    }

    fun prevImage() {
        val playlist = _uiState.value.playlist
        if (playlist.isEmpty()) return

        val currentIndex = _uiState.value.currentImageIndex
        val prevIndex = if (history.isNotEmpty()) {
            history.removeAt(history.size - 1)
        } else {
            // Fallback backward traverse
            if (currentIndex <= 0) playlist.size - 1 else currentIndex - 1
        }

        _uiState.update { it.copy(currentImageIndex = prevIndex) }
        resetCountdown()
    }

    fun manualRandomJump() {
        val playlist = _uiState.value.playlist
        if (playlist.isEmpty()) return

        val currentIndex = _uiState.value.currentImageIndex
        if (currentIndex in playlist.indices) {
            history.add(currentIndex)
        }

        // True random jump from whole list
        val randomIndex = if (playlist.size <= 1) 0 else {
            var rand = Random.nextInt(playlist.size)
            while (rand == currentIndex && playlist.size > 1) {
                rand = Random.nextInt(playlist.size)
            }
            rand
        }

        _uiState.update { it.copy(currentImageIndex = randomIndex) }
        resetCountdown()
    }

    private fun switchToNextImage() {
        val playlist = _uiState.value.playlist
        if (playlist.isEmpty()) return

        val settings = _uiState.value.settings
        val currentIndex = _uiState.value.currentImageIndex

        // Record history
        if (currentIndex in playlist.indices) {
            if (history.isEmpty() || history.last() != currentIndex) {
                history.add(currentIndex)
                if (history.size > 50) history.removeAt(0)
            }
        }

        val isLastSequential = !settings.isSequenceRandom && currentIndex == playlist.size - 1

        if (isLastSequential && !settings.isLooping) {
            // Reached last image in sequential no-loop mode -> Pause automatically
            setPlaying(false)
            return
        }

        val nextIndex = when {
            settings.isSequenceRandom -> {
                if (settings.isAllowRepeat) {
                    // True Random (allow repeats)
                    if (playlist.size <= 1) 0 else Random.nextInt(playlist.size)
                } else {
                    // Non-repeating random
                    if (playlist.size <= 1) 0 else {
                        if (shuffledIndices.isEmpty()) {
                            refreshRandomQueue(playlist.size)
                        }
                        if (shuffledIndices.isNotEmpty()) {
                            shuffledIndices.removeAt(0)
                        } else {
                            0
                        }
                    }
                }
            }
            else -> {
                // Sequential
                val next = currentIndex + 1
                if (next >= playlist.size) 0 else next
            }
        }

        _uiState.update { it.copy(currentImageIndex = nextIndex) }
        resetCountdown()
    }

    private fun resetCountdown() {
        val settings = _uiState.value.settings
        val nextSeconds = if (settings.isTimeRandom) {
            val min = settings.randomIntervalMinSeconds.coerceAtLeast(1)
            val max = settings.randomIntervalMaxSeconds.coerceAtLeast(min)
            if (max > min) Random.nextInt(min, max + 1) else min
        } else {
            settings.fixedIntervalSeconds.coerceAtLeast(1)
        }
        _uiState.update { it.copy(countdownRemainingSeconds = nextSeconds) }
    }

    private fun refreshRandomQueue(size: Int) {
        if (size <= 0) {
            shuffledIndices.clear()
            return
        }
        val lastSelected = history.lastOrNull() ?: _uiState.value.currentImageIndex
        shuffledIndices = (0 until size).toMutableList()
        shuffledIndices.shuffle()
        // Shift first entry of new shuffled queue if it matches the last displayed image
        if (size > 1 && lastSelected in 0 until size && shuffledIndices.first() == lastSelected) {
            val element = shuffledIndices.removeAt(0)
            shuffledIndices.add(element)
        }
    }

    fun selectPhoto(index: Int) {
        val playlist = _uiState.value.playlist
        if (index in playlist.indices) {
            val current = _uiState.value.currentImageIndex
            if (current in playlist.indices) {
                history.add(current)
            }
            _uiState.update { it.copy(currentImageIndex = index) }
            resetCountdown()
        }
    }

    fun removePhoto(id: Long) {
        viewModelScope.launch {
            val currentPlaylist = _uiState.value.playlist
            val indexToRemove = currentPlaylist.indexOfFirst { it.id == id }
            val currentIndex = _uiState.value.currentImageIndex
            
            repository.deleteItemById(id)
            
            // Adjust current selection index if needed
            if (indexToRemove != -1 && currentPlaylist.size > 1) {
                val newIndex = when {
                    currentIndex == indexToRemove -> {
                        if (currentIndex >= currentPlaylist.size - 1) 0 else currentIndex
                    }
                    currentIndex > indexToRemove -> currentIndex - 1
                    else -> currentIndex
                }
                _uiState.update { it.copy(currentImageIndex = newIndex) }
            } else if (currentPlaylist.size <= 1) {
                _uiState.update { it.copy(currentImageIndex = -1, isPlaying = false, countdownRemainingSeconds = 0) }
            }
        }
    }

    fun clearPlaylist() {
        viewModelScope.launch {
            repository.clearPlaylist()
            _uiState.update {
                it.copy(
                    currentImageIndex = -1,
                    isPlaying = false,
                    countdownRemainingSeconds = 0
                )
            }
            history.clear()
            shuffledIndices.clear()
        }
    }

    fun addSelectedImages(context: Context, uris: List<Uri>) {
        viewModelScope.launch {
            val newItems = uris.map { uri ->
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (e: Exception) {
                    Log.e("Slideshow", "Could not persist URI permission for $uri", e)
                }
                
                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "IMG_${System.currentTimeMillis()}"
                PlaylistItem(uriString = uri.toString(), name = name)
            }
            repository.insertItems(newItems)
        }
    }

    fun fetchAvailableAlbums(context: Context): List<MediaAlbum> {
        val albums = mutableMapOf<String, Triple<String, Int, String>>() // bucketId -> (albumName, count, firstPhotoUri)
        val projection = arrayOf(
            android.provider.MediaStore.Images.Media.BUCKET_ID,
            android.provider.MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            android.provider.MediaStore.Images.Media._ID
        )
        
        try {
            context.contentResolver.query(
                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${android.provider.MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val bucketIdCol = cursor.getColumnIndex(android.provider.MediaStore.Images.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndex(android.provider.MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val idCol = cursor.getColumnIndex(android.provider.MediaStore.Images.Media._ID)
                
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val rawBucketId = if (bucketIdCol != -1) cursor.getString(bucketIdCol) else null
                    val rawBucketName = if (bucketNameCol != -1) cursor.getString(bucketNameCol) else null
                    
                    val bucketId = rawBucketId ?: "unknown"
                    val albumName = rawBucketName ?: "其它"
                    val itemUri = android.content.ContentUris.withAppendedId(
                        android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        id
                    ).toString()
                    
                    val existing = albums[bucketId]
                    if (existing != null) {
                        albums[bucketId] = Triple(existing.first, existing.second + 1, existing.third)
                    } else {
                        albums[bucketId] = Triple(albumName, 1, itemUri)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("Slideshow", "Error fetching albums", e)
        }
        
        return albums.map { (bucketId, triple) ->
            MediaAlbum(bucketId, triple.first, triple.second, triple.third)
        }.sortedByDescending { it.photoCount }
    }

    fun loadAlbums(context: Context) {
        viewModelScope.launch {
            val albums = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                fetchAvailableAlbums(context)
            }
            _uiState.update { it.copy(availableAlbums = albums, isAlbumSelectorOpen = true) }
        }
    }

    fun closeAlbumSelector() {
        _uiState.update { it.copy(isAlbumSelectorOpen = false) }
    }

    fun importAlbum(context: Context, bucketId: String) {
        viewModelScope.launch {
            val photos = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val list = mutableListOf<PlaylistItem>()
                val projection = arrayOf(
                    android.provider.MediaStore.Images.Media._ID,
                    android.provider.MediaStore.Images.Media.DISPLAY_NAME
                )
                val selection = "${android.provider.MediaStore.Images.Media.BUCKET_ID} = ?"
                val selectionArgs = arrayOf(bucketId)
                val sortOrder = "${android.provider.MediaStore.Images.Media.DATE_ADDED} DESC"
                
                try {
                    context.contentResolver.query(
                        android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        projection,
                        selection,
                        selectionArgs,
                        sortOrder
                    )?.use { cursor ->
                        val idColumn = cursor.getColumnIndexOrThrow(android.provider.MediaStore.Images.Media._ID)
                        val nameColumn = cursor.getColumnIndexOrThrow(android.provider.MediaStore.Images.Media.DISPLAY_NAME)
                        
                        while (cursor.moveToNext()) {
                            val id = cursor.getLong(idColumn)
                            val contentUri = android.content.ContentUris.withAppendedId(
                                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                id
                            )
                            val name = cursor.getString(nameColumn) ?: "IMAGE_$id"
                            list.add(PlaylistItem(uriString = contentUri.toString(), name = name))
                        }
                    }
                } catch (e: Exception) {
                    Log.e("Slideshow", "Error querying album photos", e)
                }
                list
            }
            
            if (photos.isNotEmpty()) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    repository.insertItems(photos)
                }
            }
            _uiState.update { it.copy(isAlbumSelectorOpen = false) }
        }
    }

    fun importAllPhotosFromDevice(context: Context) {
        viewModelScope.launch {
            val photos = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val list = mutableListOf<PlaylistItem>()
                val projection = arrayOf(
                    android.provider.MediaStore.Images.Media._ID,
                    android.provider.MediaStore.Images.Media.DISPLAY_NAME
                )
                val sortOrder = "${android.provider.MediaStore.Images.Media.DATE_ADDED} DESC"
                
                try {
                    context.contentResolver.query(
                        android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        projection,
                        null,
                        null,
                        sortOrder
                    )?.use { cursor ->
                        val idColumn = cursor.getColumnIndexOrThrow(android.provider.MediaStore.Images.Media._ID)
                        val nameColumn = cursor.getColumnIndexOrThrow(android.provider.MediaStore.Images.Media.DISPLAY_NAME)
                        
                        while (cursor.moveToNext()) {
                            val id = cursor.getLong(idColumn)
                            val contentUri = android.content.ContentUris.withAppendedId(
                                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                id
                            )
                            val name = cursor.getString(nameColumn) ?: "IMAGE_$id"
                            list.add(PlaylistItem(uriString = contentUri.toString(), name = name))
                        }
                    }
                } catch (e: Exception) {
                    Log.e("Slideshow", "Error querying MediaStore", e)
                }
                list
            }
            
            if (photos.isNotEmpty()) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    repository.insertItems(photos)
                }
            }
        }
    }

    fun addCountdownTime(seconds: Int) {
        _uiState.update { oldState ->
            oldState.copy(countdownRemainingSeconds = oldState.countdownRemainingSeconds + seconds)
        }
    }

    fun openSettings(open: Boolean) {
        _uiState.update { it.copy(isSettingsOpen = open) }
    }

    fun updateSettings(settings: AppSettings) {
        viewModelScope.launch {
            repository.updateSettings(settings)
            _uiState.update { it.copy(settings = settings) }
            resetCountdown()
        }
    }
}

class SlideshowViewModelFactory(private val repository: SlideshowRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(SlideshowViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return SlideshowViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
