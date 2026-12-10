package com.example.basekotlin.data.repository

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SampleRepository @Inject constructor() {

    fun isInitialized(): Boolean = true
}
