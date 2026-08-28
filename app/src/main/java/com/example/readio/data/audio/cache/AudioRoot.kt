package com.example.readio.data.audio.cache

import javax.inject.Qualifier

/**
 * The directory the cache lives in.
 *
 * Injected rather than derived from a Context so the cache can be pointed at a
 * temporary directory in a JVM test — which is what makes the queue testable without
 * a device, and is a better answer than putting an interface in front of it.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AudioRoot
