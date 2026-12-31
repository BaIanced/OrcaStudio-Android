package app.orcaandroid.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class UploadCancelTest {
    /** What the cancel closed (an upload's connection) is of no use, also when the last byte was out already. */
    @Test
    fun aCancelInTheLastMomentEndsAnUpload() {
        val cancel = UploadCancel()
        assertThrows(UploadCancelledException::class.java) { cancel.run({}) { cancel.cancel() } }
    }

    /** The signed Bambu print: 0 comes when the printer has the job, however late the cancel was. It prints, so it is no cancelled send. */
    @Test
    fun aCancelThatCameTooLateLeavesAPrintItsResult() {
        val cancel = UploadCancel()
        var asked = 0
        assertEquals(0, cancel.run({ asked++ }, resultTells = true) { cancel.cancel(); 0 })
        assertEquals(1, asked)
    }
}
