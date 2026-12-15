package app.simple.felicity.core.m3u

/**
 * Picks the right parser for a playlist file based on its extension and returns
 * the shared [M3uPlaylist] model. Unknown extensions fall back to [M3uParser],
 * which is the most forgiving of the three.
 *
 * @author Hamza417
 */
object PlaylistFileParser {

    /** Every playlist extension the import pipeline understands. */
    val EXTENSIONS: Set<String> = hashSetOf("m3u", "m3u8", "pls", "wpl")

    /**
     * @param fileName The playlist's display name (only the extension is used).
     * @param content  The full text content of the playlist file.
     */
    fun parse(fileName: String, content: String): M3uPlaylist {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "pls" -> PlsParser.parse(content)
            "wpl" -> WplParser.parse(content)
            else -> M3uParser.parse(content)
        }
    }

    /** True if [path] is a network stream (http/https/icy etc.) rather than a local file. */
    fun isStreamUrl(path: String): Boolean {
        val lower = path.trim().lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://")
    }
}
