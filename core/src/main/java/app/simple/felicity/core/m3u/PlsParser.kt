package app.simple.felicity.core.m3u

/**
 * Parser for PLS playlist files (the INI-style format used by Winamp, SHOUTcast
 * and most internet radio directories).
 *
 * <p>A typical file looks like this:</p>
 * <pre>
 * [playlist]
 * File1=Music/song.mp3
 * Title1=Artist - Song
 * Length1=237
 * NumberOfEntries=1
 * Version=2
 * </pre>
 *
 * <p>Entries are keyed by their index, so they can appear in any order in the
 * file; the result is sorted by that index. The output uses the same
 * [M3uPlaylist] / [M3uEntry] model as [M3uParser] so the rest of the import
 * pipeline does not need to care which format the playlist came from.</p>
 *
 * @author Hamza417
 */
object PlsParser {

    private const val KEY_FILE = "file"
    private const val KEY_TITLE = "title"
    private const val KEY_LENGTH = "length"

    private class PendingEntry {
        var path: String? = null
        var title: String? = null
        var duration: Long = -1L
    }

    /**
     * Parses a PLS playlist from its full text content.
     *
     * @param content The raw text content of the PLS file.
     * @return A populated [M3uPlaylist]. The PLS format has no playlist-name field,
     *         so [M3uPlaylist.name] is always null.
     */
    fun parse(content: String): M3uPlaylist {
        val entries = sortedMapOf<Int, PendingEntry>()

        for (rawLine in content.trimStart('﻿').lineSequence()) {
            val line = rawLine.trim()

            // Blank lines, section headers and comments carry nothing for us.
            if (line.isEmpty() || line.startsWith('[') || line.startsWith(';') || line.startsWith('#')) continue

            val eq = line.indexOf('=')
            if (eq <= 0) continue

            val key = line.substring(0, eq).trim().lowercase()
            val value = line.substring(eq + 1).trim()

            val (prefix, index) = when {
                key.startsWith(KEY_FILE) -> KEY_FILE to key.substring(KEY_FILE.length).toIntOrNull()
                key.startsWith(KEY_TITLE) -> KEY_TITLE to key.substring(KEY_TITLE.length).toIntOrNull()
                key.startsWith(KEY_LENGTH) -> KEY_LENGTH to key.substring(KEY_LENGTH.length).toIntOrNull()
                else -> continue // NumberOfEntries, Version, etc.
            }

            if (index == null) continue
            val entry = entries.getOrPut(index) { PendingEntry() }

            when (prefix) {
                KEY_FILE -> entry.path = value.takeIf { it.isNotEmpty() }
                KEY_TITLE -> entry.title = value.takeIf { it.isNotEmpty() }
                KEY_LENGTH -> entry.duration = value.toDoubleOrNull()?.toLong() ?: -1L
            }
        }

        val result = entries.values.mapNotNull { pending ->
            pending.path?.let {
                M3uEntry(path = it, title = pending.title, durationSeconds = pending.duration)
            }
        }

        return M3uPlaylist(name = null, entries = result)
    }
}
