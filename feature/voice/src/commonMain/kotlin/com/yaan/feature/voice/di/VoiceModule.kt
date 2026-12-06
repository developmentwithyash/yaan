package com.yaan.feature.voice.di

import com.yaan.feature.voice.VoiceViewModel
import com.yaan.feature.voice.audio.AudioSilenceDetector
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val voiceModule = module {
    single { AudioSilenceDetector() }
    viewModel { VoiceViewModel(dispatchers = get()) }
}
