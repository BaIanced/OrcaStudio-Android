package app.orcaandroid.ui.components

import app.orcaandroid.core.PreviewLayer
import app.orcaandroid.core.SliceResult
import app.orcaandroid.render.FloatData
import app.orcaandroid.render.PreviewData
import app.orcaandroid.render.PreviewRange
import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewRangeTest {
    private fun buffer(count: Int, stride: Int) = FloatData(FloatData.directFloats(count * stride), stride)
    private fun counts(vararg n: Int) = FloatData(FloatData.directFloats(n.size).apply { n.forEachIndexed { i, v -> put(i, Float.fromBits(v)) } }, 1)

    // Layer 1: travel, 2 extrusions, travel. Layer 2: 3 extrusions, each with a travel before it, a seam after the first, a retract after the second.
    private val layers = listOf(PreviewLayer(0.2f, 0, 0, 0, 1f), PreviewLayer(0.4f, 2, 2, 0, 1f), PreviewLayer(0.6f, 5, 5, 2, 1f))
    private val result = SliceResult("", "", 0.0, 0.0, 0.0, 0.0, emptyList(), 0f, 0f, layers, emptyList(), 0f, emptyMap(), emptyList())
    private fun data(at: Boolean) = PreviewData(buffer(6, 15), buffer(6, 6), buffer(2, 4), if (at) counts(0, 2, 2, 3, 4, 5) else null, if (at) counts(3, 4) else null)

    @Test fun theMoveSliderCutsTravelsAndMarkersToo() {
        fun at(move: Int?) = previewRange(result, 0, 1, move, data(true))
        assertEquals(PreviewRange(0 until 3, 0 until 3, 0 until 0), at(1))
        assertEquals(PreviewRange(0 until 4, 0 until 4, 0 until 1), at(2))
        assertEquals(PreviewRange(0 until 5, 0 until 5, 0 until 2), at(null))
    }

    @Test fun filesOfAnOlderVersionShowTheLayerWhole() =
        assertEquals(PreviewRange(0 until 3, 0 until 5, 0 until 2), previewRange(result, 0, 1, 1, data(false)))
}
