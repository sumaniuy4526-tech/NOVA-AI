package com.example.domain.model

enum class VoiceLanguage(
    val tag: String,
    val displayName: String,
    val shortLabel: String
) {
    ENGLISH("en-US", "English", "EN"),
    BENGALI("bn-BD", "বাংলা (Bengali)", "BN"),
    HINDI("hi-IN", "हिन्दी (Hindi)", "HI");

    companion object {
        fun fromTag(tag: String): VoiceLanguage =
            entries.firstOrNull { it.tag == tag } ?: ENGLISH
    }
}

sealed interface AiStreamEvent {
    data object Thinking : AiStreamEvent
    data class Streaming(val accumulatedText: String) : AiStreamEvent
    data class Completed(val fullText: String) : AiStreamEvent
}

data class AuthUser(
    val uid: String,
    val displayName: String?,
    val email: String?,
    val photoUrl: String?
)
