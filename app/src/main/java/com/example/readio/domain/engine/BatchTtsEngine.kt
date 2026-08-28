package com.example.readio.domain.engine

import com.example.readio.domain.model.ServerConfig
import com.example.readio.domain.model.VoiceSpec
import kotlinx.coroutines.flow.Flow
import java.io.File

/**
 * Server-side synthesis of a whole chapter.
 *
 * Behind an interface so the protocol client can be replaced by a MockWebServer-backed
 * fake in tests — the on-device engine has no interface because there will never be a
 * second one.
 */
interface BatchTtsEngine {

    fun synthesize(
        sentences: List<String>,
        server: ServerConfig,
        voice: VoiceSpec,
        cacheDir: File,
    ): Flow<BatchSynthesisEvent>

    fun loadManifest(cacheDir: File): SynthesisManifest?

    /** Delete this chapter's audio in this voice, and any server-side job for it. */
    fun clearChapter(chapterId: String, server: ServerConfig, voice: VoiceSpec)
}
