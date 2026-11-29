package app.einkradio

import app.einkradio.pandora.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TrackTest {
    private fun track(id: String, artist: String, title: String) =
        Track(id = id, title = title, artist = artist, album = "", artUrl = null, artUrls = emptyList(), audioUrl = "")

    @Test fun ratingKeyIgnoresCaseAndSpaces() =
        assertEquals(track("a", "Frank Sinatra", "Winter Wonderland").ratingKey, track("b", " frank sinatra ", "WINTER WONDERLAND ").ratingKey)

    @Test fun ratingKeyDiffersBySong() =
        assertNotEquals(track("a", "Bing Crosby", "White Christmas").ratingKey, track("a", "Bing Crosby", "Silent Night").ratingKey)

    @Test fun pandoraTokenStripsReplayPrefix() =
        assertEquals("abc123", track("replay:2:abc123", "A", "B").pandoraToken)

    @Test fun pandoraTokenOfNormalTrackIsItsId() =
        assertEquals("abc123", track("abc123", "A", "B").pandoraToken)

    @Test fun ratingKeyIgnoresBracketedNotes() =
        assertEquals(
            track("a", "Vince Guaraldi Trio", "Christmas Time Is Here").ratingKey,
            track("b", "Vince Guaraldi Trio (Holiday)", "Christmas Time Is Here (Remastered)").ratingKey,
        )

    @Test fun ratingKeyIgnoresFeaturedArtist() =
        assertEquals(track("a", "Artist", "Song").ratingKey, track("b", "Artist", "Song feat. Someone").ratingKey)

    @Test fun shareTextHasSongAlbumStationAndLink() {
        val t = Track("a", "Winter Wonderland", "Frank Sinatra", "Christmas Songs", null, emptyList(), "", shareUrl = "https://www.pandora.com/x")
        val text = t.shareText("Christmas Classics")
        assertEquals(true, "Winter Wonderland" in text && "Frank Sinatra" in text && "Christmas Songs" in text)
        assertEquals(true, "Christmas Classics" in text && text.endsWith("https://www.pandora.com/x"))
    }
}
