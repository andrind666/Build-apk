package com.fast.music

import android.app.Application
import com.fast.music.data.local.MusicDatabase
import com.fast.music.data.repository.LibraryRepository
import com.fast.music.data.repository.LocalLibraryRepository
import com.fast.music.data.repository.MusicExtractorRepository

/**
 * Application container providing shared repository singletons for MusicFast.
 */
class MusicFastApp : Application() {

    val extractorRepository: MusicExtractorRepository by lazy {
        MusicExtractorRepository()
    }

    val libraryRepository: LibraryRepository by lazy {
        LocalLibraryRepository(MusicDatabase.getInstance(this).musicDao())
    }

    override fun onCreate() {
        super.onCreate()
        // Pre-warm NewPipeExtractor with the device's current Locale.getDefault()
        runCatching { extractorRepository.ensureInitialized() }
    }
}
