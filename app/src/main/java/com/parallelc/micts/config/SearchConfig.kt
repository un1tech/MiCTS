package com.parallelc.micts.config

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import com.parallelc.micts.R

/** Where the plain search action sends the text. */
enum class SearchEngine(val labelRes: Int, val template: String, val home: String) {
    Google(R.string.engine_google, "https://www.google.com/search?q=%s", "https://www.google.com"),
    Bing(R.string.engine_bing, "https://www.bing.com/search?q=%s", "https://www.bing.com"),
    Yandex(R.string.engine_yandex, "https://yandex.com/search/?text=%s", "https://yandex.com"),
    ChatGPT(R.string.engine_chatgpt, "https://chatgpt.com/?q=%s", "https://chatgpt.com"),
}

/** The chosen search engine and the local history of what was searched. */
object SearchConfig {

    const val PREFS = "search_config"
    private const val KEY_ENGINE = "engine"
    private const val KEY_HISTORY = "history"
    private const val SEPARATOR = "\u001F"

    const val MAX_HISTORY = 30

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun engine(context: Context): SearchEngine {
        val name = prefs(context).getString(KEY_ENGINE, null)
        return SearchEngine.entries.firstOrNull { it.name == name } ?: SearchEngine.Google
    }

    fun setEngine(context: Context, engine: SearchEngine) {
        prefs(context).edit().putString(KEY_ENGINE, engine.name).apply()
    }

    fun history(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_HISTORY, "") ?: ""
        if (raw.isEmpty()) return emptyList()
        return raw.split(SEPARATOR).filter { it.isNotBlank() }
    }

    fun add(context: Context, query: String) {
        val text = query.trim()
        if (text.isEmpty()) return
        val list = (listOf(text) + history(context).filter { it != text }).take(MAX_HISTORY)
        prefs(context).edit().putString(KEY_HISTORY, list.joinToString(SEPARATOR)).apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY_HISTORY).apply()
    }

    /** The URL for a query, or the engine's home page when the query is empty. */
    fun url(context: Context, query: String): String {
        val engine = engine(context)
        val text = query.trim()
        if (text.isEmpty()) return engine.home
        return engine.template.replace("%s", Uri.encode(text))
    }
}
