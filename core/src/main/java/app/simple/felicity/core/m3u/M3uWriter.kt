package app.simple.felicity.core.m3u

/**
 * Serializes a playlist to extended M3U8 (UTF-8) text:
 *
 * <pre>
 * #EXTM3U
 * #PLAYLIST:My Mix
 * #EXTINF:237,Artist - Title
 * /storage/emulated/0/Music/song.flac
 * </pre>
 *
 * [M3uEntry.title] is written verbatim after the comma, so callers should pass the
 * already-formatted "Artist - Title" string. Line breaks inside titles are flattened
 * so a stray newline can't corrupt the file structure.
 *
 * @author Hamza417
 */
object M3uWriter {

    fun write(playlist: M3uPlaylist): String {
        val builder = StringBuilder()
        builder.append("#EXTM3U\n")

        playlist.name?.takeIf { it.isNotBlank() }?.let {
            builder.append("#PLAYLIST:").append(it.flatten()).append('\n')
        }

        for (entry in playlist.entries) {
            if (entry.path.isBlank()) continue
            builder.append("#EXTINF:")
                .append(if (entry.durationSeconds >= 0) entry.durationSeconds else -1L)
                .append(',')
                .append(entry.title?.flatten() ?: "")
                .append('\n')
            builder.append(entry.path.flatten()).append('\n')
        }

        return builder.toString()
    }

    private fun String.flatten(): String = replace('\r', ' ').replace('\n', ' ').trim()
}
