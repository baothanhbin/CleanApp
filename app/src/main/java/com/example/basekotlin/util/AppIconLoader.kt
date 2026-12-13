package com.example.basekotlin.util

import android.graphics.drawable.Drawable
import android.util.LruCache
import android.widget.ImageView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object AppIconLoader {
    private val cache = LruCache<String, Drawable>(120)

    fun load(scope: CoroutineScope, imageView: ImageView, packageName: String) {
        imageView.tag = packageName
        val cached = cache.get(packageName)
        if (cached != null) {
            imageView.setImageDrawable(cached)
            return
        }
        imageView.setImageDrawable(null)
        val pm = imageView.context.applicationContext.packageManager
        scope.launch {
            val icon = withContext(Dispatchers.IO) {
                runCatching { pm.getApplicationIcon(packageName) }.getOrNull()
            }
            if (icon != null) {
                cache.put(packageName, icon)
            }
            if (imageView.tag == packageName) {
                imageView.setImageDrawable(icon)
            }
        }
    }
}
