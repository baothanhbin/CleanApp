package com.example.basekotlin.data.files

import java.io.File

data class StorageFile(val path: String, val sizeBytes: Long, val modified: Long) {
    val file: File get() = File(path)
    val name: String get() = file.name
}
