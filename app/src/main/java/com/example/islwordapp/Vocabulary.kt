package com.example.islwordapp

import android.content.Context

/** The model's words (assets/labels.txt), loaded once without loading the model. */
object Vocabulary {

    @Volatile
    private var cached: List<String>? = null

    fun labels(context: Context): List<String> = cached ?: synchronized(this) {
        cached ?: context.applicationContext.assets.open("labels.txt")
            .bufferedReader()
            .useLines { lines -> lines.map { it.trim() }.filter { it.isNotEmpty() }.toList() }
            .also { cached = it }
    }
}
