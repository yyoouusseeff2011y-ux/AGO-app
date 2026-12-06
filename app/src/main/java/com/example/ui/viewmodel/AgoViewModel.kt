package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firestore.AgoRepository
import com.example.data.firestore.AgoSocialRepository
import com.example.data.firestore.UiState
import com.example.data.model.*
import com.example.util.SoundEffects
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class AgoViewModel(
    val repo: AgoRepository,
    val socialRepo: AgoSocialRepository,
    val currentUserId: String
) : ViewModel() {

    val myProfile: StateFlow<UiState<UserProfile?>> = repo.observeMyProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error -> emitError("myProfile", error) { UiState.Error(it) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val privateAccount: StateFlow<PrivateUserAccount?> = repo.observePrivateAccount(currentUserId)
        .onEach { acct ->
            if (acct != null) {
                SoundEffects.enabled = acct.soundEnabled
            }
        }
        .catch { error ->
            unwrapOrThrowCancellation(error)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val allUsers: StateFlow<List<UserProfile>> = repo.observeAllUsers()
        .catch { error -> unwrapOrThrowCancellation(error) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val followingIds: StateFlow<Set<String>> = repo.observeFollowingIds(currentUserId)
        .catch { error -> unwrapOrThrowCancellation(error) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptySet())

    val postsState: StateFlow<UiState<List<Post>>> = repo.observePosts()
        .map<List<Post>, UiState<List<Post>>> { UiState.Success(it) }
        .catch { error -> emitError("posts", error) { UiState.Error(it) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val likedPostIds: StateFlow<Set<String>> = repo.observeLikedPostIds(currentUserId)
        .catch { error -> unwrapOrThrowCancellation(error) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptySet())

    val stories: StateFlow<List<Story>> = repo.observeStories()
        .catch { error -> unwrapOrThrowCancellation(error) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val chats: StateFlow<List<ChatThread>> = socialRepo.observeChats(currentUserId)
        .catch { error -> unwrapOrThrowCancellation(error) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val calls: StateFlow<List<CallSession>> = socialRepo.observeUserCalls(currentUserId)
        .catch { error -> unwrapOrThrowCancellation(error) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeLives: StateFlow<List<LiveStream>> = socialRepo.observeActiveLives()
        .catch { error -> unwrapOrThrowCancellation(error) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _viewedStoryIds = MutableStateFlow<Set<String>>(emptySet())
    val viewedStoryIds: StateFlow<Set<String>> = _viewedStoryIds.asStateFlow()

    init {
        viewModelScope.launch {
            repo.setOnlineStatus(true)
        }
    }

    fun markStoryLocallyViewed(storyId: String) {
        _viewedStoryIds.value = _viewedStoryIds.value + storyId
    }

    fun setOnline(online: Boolean) {
        viewModelScope.launch { repo.setOnlineStatus(online) }
    }

    override fun onCleared() {
        super.onCleared()
    }

    private fun unwrapOrThrowCancellation(error: Throwable) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        Log.w(TAG, "Stream error", firestoreError ?: error)
    }

    private suspend fun <T> FlowCollector<T>.emitError(
        label: String,
        error: Throwable,
        builder: (String) -> T
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w(TAG, "Error observing $label", root)
        emit(builder(root.message ?: "Failed to load $label"))
    }

    private companion object {
        const val TAG = "AgoViewModel"
    }
}
