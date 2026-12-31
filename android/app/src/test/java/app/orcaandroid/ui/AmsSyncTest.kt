package app.orcaandroid.ui

import app.orcaandroid.core.FilamentSlot
import app.orcaandroid.core.TraySource
import app.orcaandroid.net.PrinterTray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** An AMS sync picks a preset for each tray; the user's own pick for a tray holds as long as the same spool is in it. */
class AmsSyncTest {
    private fun tray(slot: Int, id: String, color: String, type: String = "PLA") = PrinterTray("0", "$slot", "A${slot + 1}", id, type, color, emptyList(), "1")
    private val trays = listOf(tray(0, "GFA00", "#FF0000"), tray(1, "GFG00", "#00FF00", "PETG"))
    private val slots = listOf(FilamentSlot("PLA Basic", "#FF0000"), FilamentSlot("PETG Basic", "#00FF00"))
    private val types = mapOf("PLA Basic" to "PLA", "My PLA" to "PLA", "PETG Basic" to "PETG", "My PETG" to "petg", "Plain" to "")
    private val mine = mapOf("S/0/0" to ("GFA00 #FF0000" to "My PLA"))

    private fun sync(picks: Map<String, Pair<String, String>> = mine, trays: List<PrinterTray> = this.trays, serial: String = "S", prefer: Boolean = true) =
        syncedSlots(slots, trays, serial, picks, types, prefer)

    @Test fun aPickHoldsForItsSpool() {
        val s = sync()
        assertEquals(listOf("My PLA", "PETG Basic"), s.slots.map { it.preset })
        assertEquals(listOf("#FF0000", "#00FF00"), s.slots.map { it.color })
        // Where the next pick for the slot is noted, and the sync's own choice, which drops it.
        assertEquals(listOf(TraySource("S/0/0", "GFA00 #FF0000", "PLA Basic"), TraySource("S/0/1", "GFG00 #00FF00", "PETG Basic")), s.slots.map { it.source })
        assertEquals(mine, s.picks)
        assertEquals("case of the material does not matter", "My PETG", sync(mapOf("S/0/1" to ("GFG00 #00FF00" to "My PETG"))).slots[1].preset)
    }

    @Test fun anotherSpoolDropsThePick() {
        for (other in listOf(tray(0, "GFA00", "#0000FF"), tray(0, "GFA01", "#FF0000"))) {
            val s = sync(trays = listOf(other, trays[1]))
            assertEquals("PLA Basic", s.slots[0].preset)
            assertEquals(emptyMap<String, Pair<String, String>>(), s.picks)
        }
    }

    @Test fun aPickIsForOnePrinterAndTray() {
        val s = sync(serial = "T")
        assertEquals("PLA Basic", s.slots[0].preset)
        assertEquals("the other printer's stays noted", mine, s.picks)
        assertEquals("PETG Basic", sync(mapOf("S/1/1" to ("GFG00 #00FF00" to "My PETG"))).slots[1].preset)
    }

    /** It would not slice: PETG set for a tray that holds PLA. */
    @Test fun aPickOfAnotherMaterialGoesAndIsTold() {
        val s = sync(mapOf("S/0/0" to ("GFA00 #FF0000" to "My PETG")))
        assertEquals("PLA Basic", s.slots[0].preset)
        assertEquals(emptyMap<String, Pair<String, String>>(), s.picks)
        assertEquals(listOf("1: My PETG -> PLA Basic"), s.replaced)
    }

    @Test fun aPickThatCannotBeUsedNowStaysNoted() {
        val off = sync(prefer = false)
        assertEquals("PLA Basic", off.slots[0].preset)
        assertEquals("switched off", mine, off.picks)
        val gone = mapOf("S/0/0" to ("GFA00 #FF0000" to "Deleted"))
        assertEquals("PLA Basic", sync(gone).slots[0].preset)
        assertEquals("a preset of another printer", gone, sync(gone).picks)
    }

    @Test fun slotsThatAreNotTheTraysHaveNoTray() {
        val s = sync(trays = trays.take(1))
        assertEquals(slots, s.slots)
        assertNull(s.slots[0].source)
        assertEquals(mine, s.picks)
    }
}
