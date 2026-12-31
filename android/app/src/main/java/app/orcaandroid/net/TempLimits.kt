package app.orcaandroid.net

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** The hottest nozzle and bed targets (°C) a Bambu model takes. */
data class TempLimits(val nozzle: Int, val bed: Int) {
    companion object {
        /**
         * For a model the app can't name: what most of them take. The two small printers stop at 80 °C on the bed, but a limit
         * that low would keep ABS off the others; the printer's firmware has the last word either way.
         */
        val UNKNOWN = TempLimits(300, 100)

        /** The X1 series' files name no bed limit: 120 at 110 V and 110 at 220 V (DeviceManager.cpp get_bed_temperature_limit). */
        private const val X1_BED = 110

        private val files = mapOf(
            "X1C" to "BL-P001", "X1" to "BL-P002", "X1E" to "C13", "P1P" to "C11", "P1S" to "C12",
            "A1 mini" to "N1", "A1" to "N2S", "H2S" to "O1S", "H2D" to "O1D",
        )

        /** The limits in the desktop's resources/printers ([dir]) for the model that [serial] names. */
        fun read(dir: File, serial: String): TempLimits {
            val model = PrinterModel.ofSerial(serial) ?: return UNKNOWN
            val unnamed = if (model == "X1" || model == "X1C") UNKNOWN.copy(bed = X1_BED) else UNKNOWN
            return try {
                parse(JSONObject(File(dir, "${files.getValue(model)}.json").readText()), unnamed)
            } catch (e: IOException) {
                unnamed
            } catch (e: JSONException) {
                unnamed
            }
        }

        /** The file has one object per firmware version, each with only what it changes; no limit differs between them. */
        private fun parse(versions: JSONObject, unnamed: TempLimits): TempLimits {
            val prints = versions.keys().asSequence().mapNotNull { versions.optJSONObject(it)?.optJSONObject("print") }.toList()
            fun top(key: String) = prints.firstNotNullOfOrNull { print -> print.optJSONArray(key)?.takeIf { it.length() > 1 }?.let { a: JSONArray -> a.getInt(1) } }
            return TempLimits(
                nozzle = top("nozzle_temp_range") ?: unnamed.nozzle,
                bed = top("bed_temp_range") ?: prints.firstNotNullOfOrNull { print -> print.optInt("bed_temperature_limit").takeIf { it > 0 } } ?: unnamed.bed,
            )
        }
    }
}
