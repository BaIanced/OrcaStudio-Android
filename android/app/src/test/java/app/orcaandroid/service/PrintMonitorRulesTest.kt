package app.orcaandroid.service

import app.orcaandroid.net.PrinterConnection
import app.orcaandroid.net.PrinterStatus
import app.orcaandroid.net.PrinterStatus.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrintMonitorRulesTest {
    private val rules = PrintMonitorRules()

    private fun poll(state: State?) = rules.next(state?.let { PrinterStatus(it) })

    @Test fun endsWithTheResultOfItsOwnPrinter() {
        assertTrue(poll(State.PRINTING))
        assertTrue(poll(State.FINISHED))
        assertTrue(poll(State.FINISHED))
        assertFalse(poll(State.FINISHED))
        assertEquals(State.FINISHED, rules.result?.state)
    }

    @Test fun aShortDropDoesNotEndTheMonitor() {
        assertTrue(poll(State.PRINTING))
        repeat(5) { assertTrue(poll(null)) }
        assertFalse(rules.lost)
        assertEquals(5_000L, rules.delayMs)
        repeat(20) { assertTrue(poll(null)) }
        assertTrue(rules.lost)
        assertEquals(30_000L, rules.delayMs)
        assertTrue(poll(State.PRINTING))
        assertFalse(rules.lost)
    }

    @Test fun aPrinterThatStopsAnsweringLeavesNoResult() {
        assertTrue(poll(State.PRINTING))
        repeat(65) { assertTrue(poll(if (it % 2 == 0) null else State.OFFLINE)) }
        assertFalse(poll(null))
        assertNull(rules.result)
    }

    @Test fun anAnswerInBetweenStartsTheCountAgain() {
        repeat(5) { assertTrue(poll(null)) }
        assertTrue(poll(State.PRINTING))
        repeat(5) { assertTrue(poll(null)) }
        repeat(2) { assertTrue(poll(State.IDLE)) }
        assertTrue(poll(State.PRINTING))
        repeat(2) { assertTrue(poll(State.IDLE)) }
        assertFalse(poll(State.IDLE))
        assertNull(rules.result)
    }

    @Test fun aSlowStartIsNotReportedAsFinished() {
        repeat(10) { assertTrue(poll(State.FINISHED)) }
        assertTrue(poll(State.PRINTING))
        repeat(2) { assertTrue(poll(State.FINISHED)) }
        assertFalse(poll(State.FINISHED))
        assertEquals(State.FINISHED, rules.result?.state)
    }

    @Test fun aPrintNeverSeenRunningEndsWithoutAResult() {
        repeat(59) { assertTrue(poll(State.FINISHED)) }
        assertFalse(poll(State.FINISHED))
        assertNull(rules.result)
    }

    @Test fun anIdlePrinterEndsSoonWhenNoPrintWasSent() {
        val asked = PrintMonitorRules(awaitStart = false)
        repeat(2) { assertTrue(asked.next(PrinterStatus(State.IDLE))) }
        assertFalse(asked.next(PrinterStatus(State.IDLE)))
        assertNull(asked.result)
    }

    @Test fun aRestartedMonitorReportsThePrintThatEndedMeanwhile() {
        val restarted = PrintMonitorRules(seenBefore = true)
        repeat(2) { assertTrue(restarted.next(PrinterStatus(State.FINISHED))) }
        assertFalse(restarted.next(PrinterStatus(State.FINISHED)))
        assertEquals(State.FINISHED, restarted.result?.state)
    }

    @Test fun theDeviceTabShowsOnlyItsOwnPrinter() {
        val a = PrinterConnection(url = "http://a.local")
        assertTrue(PrintMonitorRules.showsInDeviceTab(a, a.copy()))
        assertFalse(PrintMonitorRules.showsInDeviceTab(a, PrinterConnection(url = "http://b.local")))
        assertFalse(PrintMonitorRules.showsInDeviceTab(a, null))
    }
}
