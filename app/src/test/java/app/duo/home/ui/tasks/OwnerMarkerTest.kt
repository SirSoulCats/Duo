package app.duo.home.ui.tasks

import app.duo.home.ui.tasks.OwnerMarker.Owner
import org.junit.Assert.assertEquals
import org.junit.Test

/** П.4: единый маркер цвета пары — принадлежность задачи и hex-цвета (солид/сплит). */
class OwnerMarkerTest {

    // --------------------------------------------------------------- ownerOf

    @Test
    fun `blank assignee is together`() {
        assertEquals(Owner.TOGETHER, OwnerMarker.ownerOf("", "me", "partner"))
    }

    @Test
    fun `assignee uids map to mine and partner`() {
        assertEquals(Owner.MINE, OwnerMarker.ownerOf("me", "me", "partner"))
        assertEquals(Owner.PARTNER, OwnerMarker.ownerOf("partner", "me", "partner"))
    }

    @Test
    fun `partner without partner uid still recognizes mine`() {
        assertEquals(Owner.MINE, OwnerMarker.ownerOf("me", "me", null))
    }

    @Test
    fun `foreign uid falls back to together`() {
        assertEquals(Owner.TOGETHER, OwnerMarker.ownerOf("stranger", "me", "partner"))
    }

    // ------------------------------------------------------------ markerHexes

    @Test
    fun `mine is solid my color twice`() {
        assertEquals(listOf("#111111", "#111111"), OwnerMarker.markerHexes(Owner.MINE, "#111111", "#222222"))
    }

    @Test
    fun `partner is solid partner color twice`() {
        assertEquals(listOf("#222222", "#222222"), OwnerMarker.markerHexes(Owner.PARTNER, "#111111", "#222222"))
    }

    @Test
    fun `partner without partner hex falls back to my color`() {
        assertEquals(listOf("#111111", "#111111"), OwnerMarker.markerHexes(Owner.PARTNER, "#111111", null))
    }

    @Test
    fun `together splits mine on top partner on bottom`() {
        assertEquals(listOf("#111111", "#222222"), OwnerMarker.markerHexes(Owner.TOGETHER, "#111111", "#222222"))
    }

    @Test
    fun `together without partner hex is my color`() {
        assertEquals(listOf("#111111", "#111111"), OwnerMarker.markerHexes(Owner.TOGETHER, "#111111", null))
    }
}
