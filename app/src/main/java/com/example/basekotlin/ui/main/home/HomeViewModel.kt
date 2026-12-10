package com.example.basekotlin.ui.main.home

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
class HomeViewModel @Inject constructor(
    private val sampleRepository: SampleRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        HomeUiState(isRepositoryReady = sampleRepository.isInitialized()),
    )
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    data class HomeUiState(
        @StringRes val previewMessageRes: Int = R.string.home_preview_message,
        val isRepositoryReady: Boolean = false,
    )
}
