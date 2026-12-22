package com.example.domain.usecase

import com.example.data.model.DirectoryUser
import com.example.data.model.UsernameLookupState
import com.example.data.repository.ChatRepository

/**
 * Domain use cases encapsulating cross-feature orchestration outside Jetpack Compose UI layers.
 */
sealed interface DeepLinkUsernameResolution {
    data class OpenSavedMessages(val selfUid: String) : DeepLinkUsernameResolution
    data class OpenPeerProfile(val peer: DirectoryUser) : DeepLinkUsernameResolution
    data class NotFound(val username: String) : DeepLinkUsernameResolution
    data class Error(val message: String) : DeepLinkUsernameResolution
}

class DeepLinkUsernameUseCase(
    private val findUserByUsername: suspend (String) -> UsernameLookupState,
) {
    constructor(chatRepository: ChatRepository) : this(chatRepository::findUserByUsername)

    suspend fun resolve(
        rawUsername: String,
        currentUserId: String,
    ): DeepLinkUsernameResolution {
        val cleaned = rawUsername.trim()
        if (cleaned.isBlank()) {
            return DeepLinkUsernameResolution.NotFound(rawUsername)
        }
        return when (val lookup = findUserByUsername(cleaned)) {
            is UsernameLookupState.Found -> {
                val peer = lookup.user
                when {
                    peer.uid == currentUserId -> DeepLinkUsernameResolution.OpenSavedMessages(currentUserId)
                    peer.uid.isNotBlank() -> DeepLinkUsernameResolution.OpenPeerProfile(peer)
                    else -> DeepLinkUsernameResolution.NotFound(cleaned)
                }
            }
            is UsernameLookupState.NotFound -> DeepLinkUsernameResolution.NotFound(cleaned)
            is UsernameLookupState.Error -> DeepLinkUsernameResolution.Error(lookup.message)
            else -> DeepLinkUsernameResolution.NotFound(cleaned)
        }
    }
}
