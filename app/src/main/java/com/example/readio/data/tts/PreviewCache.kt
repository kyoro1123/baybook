package com.example.readio.data.tts

import javax.inject.Qualifier

/** Where downloaded voice reference recordings sit. Disposable: they are re-fetchable. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class PreviewCache
