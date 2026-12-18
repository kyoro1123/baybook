package com.example.readio.domain.model

/**
 * Display-only. Never affects audio.
 *
 * There is no theme here any more: the app has one look, dark glass, chosen so that the
 * page is equally comfortable at noon and in a dark bedroom — which is when an
 * audiobook is most often opened.
 */
data class ReadingPreferences(
    /**
     * About how many characters each block of the wheel holds. Fixed rather than a
     * setting: it is a layout detail nobody could name, and about a hundred characters
     * is a comfortable paragraph in Chinese and English alike.
     */
    val chunkSize: Int = 100,
    val fontSize: Int = 17,
)
