package com.tigerplayer.ui.queue

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.service.MediaControllerManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

data class QueueUiState(
	val currentTrack: AudioTrack? = null,
	val upcomingTracks: List<AudioTrack> = emptyList(),
	val fullQueue: List<AudioTrack> = emptyList(),
	val currentIndex: Int = -1,
	val isPlaying: Boolean = false,
	val isShuffleEnabled: Boolean = false,
	val infinitePlayEnabled: Boolean = true,
	val autoplayStartOffset: Int = -1
)

@HiltViewModel
class QueueViewModel @Inject constructor(
	private val mediaControllerManager: MediaControllerManager
) : ViewModel() {

	private val _uiState = MutableStateFlow(QueueUiState())
	val uiState: StateFlow<QueueUiState> = _uiState.asStateFlow()

	init {
		observeQueue()
	}

	private fun observeQueue() {
		viewModelScope.launch {
			combine(
				mediaControllerManager.getQueueSnapshotFlow(),
				mediaControllerManager.isPlaying,
				mediaControllerManager.shuffleModeEnabled,
				mediaControllerManager.infinitePlayEnabled
			) { snapshot, isPlaying, isShuffleEnabled, infinitePlayEnabled ->
				val currentTrack = snapshot.tracks.getOrNull(snapshot.currentIndex)
				val upcoming = if (snapshot.currentIndex in snapshot.tracks.indices) {
					snapshot.tracks.drop(snapshot.currentIndex + 1)
				} else {
					snapshot.tracks
				}
				val partition = com.tigerplayer.engine.playback.PlaybackQueuePolicy
					.partitionUpcomingQueue(upcoming)

				QueueUiState(
					currentTrack = currentTrack,
					upcomingTracks = upcoming,
					fullQueue = snapshot.tracks,
					currentIndex = snapshot.currentIndex,
					isPlaying = isPlaying,
					isShuffleEnabled = isShuffleEnabled,
					infinitePlayEnabled = infinitePlayEnabled,
					autoplayStartOffset = partition.autoplayStartOffset
				)
			}.collect { _uiState.value = it }
		}
	}

	fun playTrackAt(index: Int) {
		mediaControllerManager.playQueueItem(index)
	}

	fun playNext(track: AudioTrack) {
		mediaControllerManager.playNext(track)
	}

	fun playNextBatch(tracks: List<AudioTrack>) {
		mediaControllerManager.playNextBatch(tracks)
	}

	fun addToQueue(track: AudioTrack) {
		mediaControllerManager.addToQueue(track)
	}

	fun addBatchToQueue(tracks: List<AudioTrack>) {
		mediaControllerManager.addBatchToQueue(tracks)
	}

	fun promoteAutoQueuedItem(absoluteIndex: Int) {
		mediaControllerManager.promoteAutoQueuedItem(absoluteIndex)
	}

	fun clearAutoplay() {
		mediaControllerManager.clearAutoplay()
	}

	fun refreshAutoplay() {
		mediaControllerManager.refreshAutoplay()
	}

	fun setInfinitePlayEnabled(enabled: Boolean) {
		mediaControllerManager.setInfinitePlayEnabled(enabled)
	}

	fun moveUpcomingItem(fromIndex: Int, toIndex: Int) {
		val state = _uiState.value
		if (state.isShuffleEnabled) return
		if (fromIndex == toIndex || fromIndex < 0 || toIndex < 0) return

		val anchor = (state.currentIndex + 1).coerceAtLeast(0)
		val absoluteFrom = anchor + fromIndex
		val absoluteTo = anchor + toIndex
		if (absoluteFrom >= state.fullQueue.size || absoluteTo >= state.fullQueue.size) return

		mediaControllerManager.moveQueueItem(absoluteFrom, absoluteTo)
	}
}

