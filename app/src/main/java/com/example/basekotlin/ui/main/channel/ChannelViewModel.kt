package com.example.basekotlin.ui.main.channel

import androidx.lifecycle.ViewModel
import androidx.annotation.StringRes
import com.example.basekotlin.R
import com.example.basekotlin.data.repository.SampleRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class ChannelViewModel @Inject constructor(
    private val sampleRepository: SampleRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ChannelUiState(isRepositoryReady = sampleRepository.isInitialized()),
    )
    val uiState: StateFlow<ChannelUiState> = _uiState.asStateFlow()

    data class ChannelUiState(
        @StringRes val previewMessageRes: Int = R.string.channel_preview_message,
        val isRepositoryReady: Boolean = false,
    )
}
