package com.parallelc.micts.action

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.parallelc.micts.R
import com.parallelc.micts.config.SearchConfig

/** The things the bubble menu and the OCR result bar do with text. */
object Actions {

    fun openUrl(context: Context, url: String) {
        val opened = runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrDefault(false)
        if (!opened) {
            Toast.makeText(context, context.getString(R.string.action_failed), Toast.LENGTH_SHORT).show()
        }
    }

    fun copy(context: Context, text: String, silent: Boolean = false): Boolean {
        val copied = runCatching {
            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            manager.setPrimaryClip(ClipData.newPlainText("MiCTS", text))
            true
        }.getOrDefault(false)
        if (!silent) {
            Toast.makeText(
                context,
                context.getString(if (copied) R.string.action_copied else R.string.action_failed),
                Toast.LENGTH_SHORT,
            ).show()
        }
        return copied
    }

    fun clipboardText(context: Context): String? {
        return runCatching {
            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = manager.primaryClip ?: return null
            if (clip.itemCount == 0) return null
            clip.getItemAt(0).coerceToText(context)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    /** Search the text on the chosen engine and remember it. Empty text opens the engine itself. */
    fun search(context: Context, query: String) {
        val text = query.trim()
        if (text.isNotEmpty()) SearchConfig.add(context, text)
        openUrl(context, SearchConfig.url(context, text))
    }

    fun searchClipboard(context: Context) {
        search(context, clipboardText(context) ?: "")
    }

    /** Translate with the Google Translate app when it is there, otherwise in the browser. */
    fun translate(context: Context, text: String) {
        val sent = runCatching {
            context.startActivity(
                Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .setPackage("com.google.android.apps.translate")
                    .putExtra(Intent.EXTRA_TEXT, text)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrDefault(false)
        if (sent) return
        val target = if (Regex("[\\u0600-\\u06FF]").containsMatchIn(text)) "en" else "ar"
        openUrl(
            context,
            "https://translate.google.com/?sl=auto&tl=" + target + "&text=" + Uri.encode(text),
        )
    }
}
