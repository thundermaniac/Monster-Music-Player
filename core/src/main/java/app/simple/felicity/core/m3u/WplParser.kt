package app.simple.felicity.core.m3u

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

/**
 * Parser for Windows Media Player playlists (.wpl). WPL is a small SMIL-based
 * XML dialect:
 *
 * <pre>
 * &lt;?wpl version="1.0"?&gt;
 * &lt;smil&gt;
 *   &lt;head&gt;&lt;title&gt;My Mix&lt;/title&gt;&lt;/head&gt;
 *   &lt;body&gt;&lt;seq&gt;
 *     &lt;media src="..\Music\song.mp3"/&gt;
 *   &lt;/seq&gt;&lt;/body&gt;
 * &lt;/smil&gt;
 * </pre>
 *
 * <p>Only {@code <media>} elements inside a {@code <seq>} are treated as tracks.
 * The head {@code <title>} becomes the playlist name. Output uses the shared
 * [M3uPlaylist] / [M3uEntry] model so the import pipeline is format-agnostic.</p>
 *
 * @author Hamza417
 */
object WplParser {

    private const val TAG_SEQ = "seq"
    private const val TAG_MEDIA = "media"
    private const val TAG_TITLE = "title"
    private const val TAG_HEAD = "head"
    private const val ATTR_SRC = "src"

    /**
     * Parses a WPL playlist from its full text content. Malformed XML does not
     * throw; whatever was parsed before the error is returned.
     *
     * @param content The raw XML content of the WPL file.
     * @return A populated [M3uPlaylist].
     */
    fun parse(content: String): M3uPlaylist {
        val entries = mutableListOf<M3uEntry>()
        var playlistName: String? = null

        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(content.trimStart('﻿')))

            var seqDepth = 0
            var inHead = false

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        when (parser.name.lowercase()) {
                            TAG_HEAD -> inHead = true
                            TAG_SEQ -> seqDepth++
                            TAG_TITLE -> if (inHead && playlistName == null) {
                                playlistName = parser.nextText()?.trim()?.takeIf { it.isNotEmpty() }
                            }
                            TAG_MEDIA -> if (seqDepth > 0) {
                                val src = parser.getAttributeValue(null, ATTR_SRC)?.trim()
                                if (!src.isNullOrEmpty()) {
                                    entries.add(M3uEntry(path = src))
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        when (parser.name.lowercase()) {
                            TAG_HEAD -> inHead = false
                            TAG_SEQ -> if (seqDepth > 0) seqDepth--
                        }
                    }
                }
                event = parser.next()
            }
        } catch (e: Exception) {
            // Keep whatever we managed to read; a half-broken playlist is better than none.
        }

        return M3uPlaylist(name = playlistName, entries = entries)
    }
}
