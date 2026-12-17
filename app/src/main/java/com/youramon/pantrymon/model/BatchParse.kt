package com.youramon.pantrymon.model

import java.util.Locale

/** One item per line: trims, drops empty lines and leading bullets (`-`, `•`, `*`), removes case-insensitive duplicates. */
fun parseBatchLines(raw: String): List<String> {
    val seen = HashSet<String>()
    return raw.lineSequence()
        .map { it.trim().trimStart('-', '•', '*').trim() }
        .filter { it.isNotEmpty() }
        .filter { seen.add(it.lowercase(Locale.ROOT)) }
        .toList()
}
