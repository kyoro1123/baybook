package com.example.readio.data.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.readio.domain.model.Language
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
class SystemTts @Inject constructor(
    @param:ApplicationContext private val context: Context
) {

    private val initDeferred = CompletableDeferred<Unit>()

    // TextToSpeech constructor must be called on a thread with a Looper.
    // Hilt creates @Singleton instances from the main thread on first injection.
    private val tts = TextToSpeech(context) { status ->
        if (status == TextToSpeech.SUCCESS) initDeferred.complete(Unit)
        else initDeferred.completeExceptionally(
            IOException("Android TTS init failed (status=$status)")
        )
    }

    // Mutex serializes all synthesis calls: setLanguage() mutates global TTS engine state,
    // so voice configuration and synthesizeToFile() must be atomic across coroutines
    // (e.g. current chapter + prefetch chapter running concurrently on Dispatchers.IO).
    private val synthesizeMutex = Mutex()
    private var configuredVoice = ""

    /** [text] must already be TTS-cleaned; the caller does that to decide it is speakable. */
    suspend fun synthesize(text: String, language: Language): ByteArray =
        withContext(Dispatchers.IO) {
            initDeferred.await()
            synthesizeMutex.withLock {
                val tag = if (language == Language.EN) "en-US" else "zh-CN"
                if (tag != configuredVoice) {
                    val locale = Locale.forLanguageTag(tag)
                    val result = tts.setLanguage(locale)
                    if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                        throw IOException("系统 TTS 不支持 $tag，请在系统设置中安装对应语言包。")
                    }
                    configuredVoice = tag
                }

                val tempFile = File.createTempFile("ttsjob_", ".wav", context.cacheDir)
                val id = tempFile.name
                try {
                    suspendCancellableCoroutine { cont ->
                        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String) {}
                            // Only our own utterance counts. A chapter switch cancels the
                            // request mid-sentence but the engine still finishes it, and its
                            // late "done" used to resume the next request before that file was
                            // written: every sentence after a switch came back as 0 bytes.
                            override fun onDone(utteranceId: String) {
                                if (utteranceId == id && cont.isActive) cont.resume(Unit)
                            }
                            // Override both overloads: the deprecated one may be skipped on
                            // newer Android versions if only onError(String, Int) is dispatched.
                            @Suppress("DEPRECATION")
                            override fun onError(utteranceId: String) = onError(utteranceId, -1)
                            override fun onError(utteranceId: String, errorCode: Int) {
                                if (utteranceId == id && cont.isActive) cont.resumeWithException(
                                    IOException("Android TTS synthesis failed (error=$errorCode)")
                                )
                            }
                        })
                        // Abandoned work should not hold the engine up for the next request.
                        cont.invokeOnCancellation { tts.stop() }
                        // [text] arrives already cleaned: the repository has to clean it
                        // anyway to decide whether anything speakable is left.
                        if (tts.synthesizeToFile(text, Bundle(), tempFile, id) == TextToSpeech.ERROR) {
                            if (cont.isActive) cont.resumeWithException(
                                IOException("Android TTS: failed to queue synthesis")
                            )
                        }
                    }
                    // An empty file is not audio; letting it through makes the player fail
                    // on it and blame the chapter.
                    tempFile.readBytes().also {
                        if (it.isEmpty()) throw IOException("Android TTS produced no audio")
                    }
                } finally {
                    tempFile.delete()
                }
            }
        }
}
