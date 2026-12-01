package com.bxb.core.vault

import android.content.Context
import kotlinx.serialization.json.Json

class TemplateLoader(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    fun loadBuiltInTemplates(): List<ItemTemplate> {
        return runCatching {
            context.assets.open("templates/built_in_templates.json").bufferedReader().use { reader ->
                json.decodeFromString<List<ItemTemplate>>(reader.readText())
            }
        }.getOrDefault(emptyList())
    }
}
