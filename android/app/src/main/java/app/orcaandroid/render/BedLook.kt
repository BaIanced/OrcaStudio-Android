package app.orcaandroid.render

/**
 * One build plate's surface: sRGB [color], [grain] = amplitude, cell in mm, glint, sheen (the light across the plate).
 * [ink] = what the grey tones of the vendor's art and the bed-type lettering are printed in, at opacity [art].
 * [line] = grid colour (null = the theme's), [mark] = the hatched areas' colour.
 */
class BedSurface(val color: FloatArray, val grain: FloatArray, val ink: FloatArray, val art: Float, val line: FloatArray?, val mark: FloatArray)

/**
 * How the printer's bed model and the HD plate are coloured. [body] = r g b contrast rim alpha of the model;
 * [style] null = the flat dark plate, else a candidate that imitates the real plates (debug knob, see [parse]).
 */
class BedLook(val body: FloatArray, val style: Style?) {
    enum class Style(val id: String) { REAL("real"), DIM("dim"), BLACK("black") }

    private enum class Sheet { TEXTURED_PEI, SMOOTH_PEI, COOL, ENGINEERING, STEEL, BLACK_PEI }

    /** The surface of a plate with [bedType] on a printer of [vendor]; null = the flat dark plate. */
    fun surface(vendor: String, bedType: String?): BedSurface? = when (style) {
        null -> null
        Style.REAL -> REAL
        Style.DIM -> DIM
        Style.BLACK -> BLACK
    }?.getValue(sheet(vendor, bedType))

    companion object {
        val DEFAULT = BedLook(floatArrayOf(0.17f, 0.18f, 0.19f, 0.45f, 0f, 1f), null)

        /** "r g b contrast rim alpha", or a candidate's name or number (1 = the first); anything else = [DEFAULT]. */
        fun parse(text: String?): BedLook {
            val words = text?.trim()?.split(Regex("\\s+")).orEmpty()
            if (words.size >= 6) {
                val n = words.map { it.toFloatOrNull() ?: return DEFAULT }
                return BedLook(n.toFloatArray(), null)
            }
            val word = words.singleOrNull() ?: return DEFAULT
            val style = Style.entries.firstOrNull { it.id.equals(word, ignoreCase = true) }
                ?: word.toIntOrNull()?.let { Style.entries.getOrNull(it - 1) } ?: return DEFAULT
            return BedLook(if (style == Style.BLACK) floatArrayOf(0.2f, 0.205f, 0.215f, 0.5f, 0.05f, 1f) else floatArrayOf(0.12f, 0.123f, 0.13f, 0.5f, 0.04f, 1f), style)
        }

        /** Bambu Lab plates by type (only their printers have a [bedType]); other makers by the sheet their printers come with. */
        private fun sheet(vendor: String, bedType: String?): Sheet = when (bedType) {
            null -> when (vendor) {
                "Prusa" -> Sheet.STEEL
                "Voron", "Qidi", "Flashforge" -> Sheet.TEXTURED_PEI
                else -> Sheet.BLACK_PEI
            }
            "Cool Plate", "Textured Cool Plate", "Supertack Plate" -> Sheet.COOL
            "Engineering Plate" -> Sheet.ENGINEERING
            "High Temp Plate" -> Sheet.SMOOTH_PEI
            else -> Sheet.TEXTURED_PEI
        }

        private fun rgb(r: Float, g: Float, b: Float) = floatArrayOf(r, g, b)
        private fun grain(amount: Float, cellMm: Float, glint: Float, sheen: Float) = floatArrayOf(amount, cellMm, glint, sheen)
        private val PALE = rgb(0.86f, 0.87f, 0.88f)

        private val REAL = mapOf(
            Sheet.TEXTURED_PEI to BedSurface(rgb(0.66f, 0.565f, 0.425f), grain(0.2f, 0.8f, 0.1f, 0.1f), rgb(0.17f, 0.145f, 0.115f), 0.9f, rgb(0.45f, 0.375f, 0.27f), rgb(0.33f, 0.265f, 0.185f)),
            Sheet.SMOOTH_PEI to BedSurface(rgb(0.29f, 0.29f, 0.29f), grain(0.05f, 0.5f, 0f, 0.14f), PALE, 0.9f, null, rgb(0.6f, 0.6f, 0.6f)),
            Sheet.COOL to BedSurface(rgb(0.365f, 0.37f, 0.375f), grain(0.08f, 0.5f, 0f, 0.12f), PALE, 0.9f, rgb(0.54f, 0.55f, 0.56f), rgb(0.68f, 0.69f, 0.7f)),
            Sheet.ENGINEERING to BedSurface(rgb(0.48f, 0.485f, 0.49f), grain(0.08f, 0.5f, 0f, 0.12f), rgb(0.95f, 0.96f, 0.97f), 0.9f, rgb(0.33f, 0.335f, 0.34f), rgb(0.22f, 0.225f, 0.23f)),
            Sheet.STEEL to BedSurface(rgb(0.53f, 0.52f, 0.5f), grain(0.1f, 0.5f, 0.04f, 0.14f), rgb(0.13f, 0.13f, 0.13f), 0.9f, rgb(0.37f, 0.365f, 0.35f), rgb(0.25f, 0.245f, 0.235f)),
            Sheet.BLACK_PEI to BedSurface(rgb(0.2f, 0.2f, 0.205f), grain(0.28f, 0.8f, 0.16f, 0.14f), PALE, 0.85f, null, rgb(0.52f, 0.53f, 0.54f)),
        )
        private val DIM = mapOf(
            Sheet.TEXTURED_PEI to BedSurface(rgb(0.33f, 0.275f, 0.2f), grain(0.26f, 0.8f, 0.14f, 0.12f), rgb(0.88f, 0.8f, 0.66f), 0.85f, null, rgb(0.62f, 0.55f, 0.44f)),
            Sheet.SMOOTH_PEI to BedSurface(rgb(0.19f, 0.185f, 0.18f), grain(0.06f, 0.5f, 0f, 0.14f), PALE, 0.8f, null, rgb(0.5f, 0.5f, 0.5f)),
            Sheet.COOL to BedSurface(rgb(0.215f, 0.235f, 0.245f), grain(0.1f, 0.5f, 0f, 0.12f), rgb(0.78f, 0.86f, 0.88f), 0.8f, null, rgb(0.53f, 0.56f, 0.57f)),
            Sheet.ENGINEERING to BedSurface(rgb(0.27f, 0.275f, 0.28f), grain(0.1f, 0.5f, 0f, 0.12f), PALE, 0.8f, null, rgb(0.57f, 0.575f, 0.58f)),
            Sheet.STEEL to BedSurface(rgb(0.29f, 0.285f, 0.275f), grain(0.12f, 0.5f, 0.04f, 0.14f), PALE, 0.8f, null, rgb(0.58f, 0.575f, 0.56f)),
            Sheet.BLACK_PEI to BedSurface(rgb(0.16f, 0.16f, 0.165f), grain(0.3f, 0.8f, 0.16f, 0.14f), PALE, 0.8f, null, rgb(0.48f, 0.485f, 0.49f)),
        )
        private val BLACK: Map<Sheet, BedSurface> = Sheet.entries.associateWith {
            val coarse = it == Sheet.TEXTURED_PEI || it == Sheet.BLACK_PEI
            BedSurface(rgb(0.13f, 0.133f, 0.14f), if (coarse) grain(0.5f, 0.8f, 0.3f, 0.25f) else grain(0.2f, 0.5f, 0.05f, 0.3f), PALE, 0.95f, null, rgb(0.46f, 0.465f, 0.48f))
        }
    }
}

/** Shaders of the [BedLook] candidates, compiled on first use. The grain is computed, and gone before a cell gets as small as a pixel. */
object BedLookShaders {
    private const val SURFACE = """
        uniform vec3 uBase;
        // Amplitude, cell in mm, glint, sheen.
        uniform vec4 uGrain;
        uniform highp vec4 uRect;
        uniform float uPxScale;
        float hash(vec2 p) {
            vec3 q = fract(vec3(p.xyx) * 0.1031);
            q += dot(q, q.yzx + 33.33);
            return fract((q.x + q.y) * q.z);
        }
        float noise(vec2 p) {
            vec2 i = floor(p); vec2 f = p - i;
            f = f * f * (3.0 - 2.0 * f);
            return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
        }
        vec3 surface(vec2 p) {
            float px = max(length(dFdx(p)), length(dFdy(p))) * uPxScale;
            vec2 q = (p - uRect.xy) / (uRect.zw - uRect.xy) - 0.5;
            float l = 1.0 + uGrain.w * (q.x - q.y);
            float fade = 1.0 - smoothstep(0.25, 0.6, px / uGrain.y);
            if (fade > 0.0) {
                // Two turned layers: one alone shows its square cells.
                vec2 g = p / uGrain.y;
                float n = 0.6 * noise(mat2(0.8, 0.6, -0.6, 0.8) * g) + 0.4 * noise(mat2(1.0, 1.7, -1.7, 1.0) * g);
                l += fade * (uGrain.x * (n - 0.5) + uGrain.z * smoothstep(0.65, 0.85, n));
            }
            return uBase * l + (hash(gl_FragCoord.xy) - 0.5) / 255.0;
        }"""

    private const val CLIP = """
        uniform int uClipN;
        uniform vec2 uClip[64];
        bool outsideBed(vec2 p) {
            if (uClipN == 0) return false;
            bool inside = false;
            int j = uClipN - 1;
            for (int i = 0; i < uClipN; i++) {
                vec2 a = uClip[i]; vec2 b = uClip[j];
                if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) inside = !inside;
                j = i;
            }
            return !inside;
        }"""

    /** The printable area, in place of [Shaders.PLATE_FS] (with [Shaders.GRID_VS]). */
    const val PLATE_FS = """#version 300 es
        precision highp float;
        uniform float uAlpha;
        in highp vec2 vLocal;
        out vec4 color;$SURFACE$CLIP
        void main() {
            vec3 c = surface(vLocal);
            if (outsideBed(vLocal)) discard;
            color = vec4(c, uAlpha);
        }"""

    const val MODEL_VS = """#version 300 es
        uniform mat4 uMvp;
        uniform vec3 uOffset;
        // Where the model lies on its plate; uOffset is that plus the plate's origin.
        uniform highp vec2 uPlace;
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        out vec3 vNormal;
        out highp vec2 vLocal;
        out float vZ;
        void main() {
            vNormal = aNormal;
            vLocal = aPos.xy + uPlace;
            vZ = aPos.z;
            gl_Position = uMvp * vec4(aPos + uOffset, 1.0);
        }"""

    /** The bed model: vendors model the sheet's top at z 0 and the heatbed below it, so the sheet looks like the printable area, out to its edge and tabs. */
    const val MODEL_FS = """#version 300 es
        precision highp float;
        in vec3 vNormal;
        in highp vec2 vLocal;
        in float vZ;
        uniform vec3 uColor;
        uniform float uContrast;
        uniform float uRim;
        out vec4 color;$SURFACE
        void main() {
            vec3 n = normalize(vNormal);
            vec3 sheet = surface(vLocal);
            float l = (1.0 - uContrast) + uContrast * abs(dot(n, normalize(vec3(0.35, -0.5, 0.8))));
            vec3 body = uColor * l * 1.15 + vec3(uRim * pow(1.0 - abs(n.z), 2.0));
            if (vZ > -0.3) body = n.z > 0.9 ? sheet : mix(uBase, vec3(0.75), 0.4) * l;
            color = vec4(body, 1.0);
        }"""

    /** Art on the plate: grey tones in the plate's ink, colours as they are. With [Shaders.GRID_VS] or [Shaders.DECAL_VS] ([DECAL_FS]). */
    private const val INK = """
        uniform sampler2D uTex;
        uniform float uAlpha;
        uniform vec3 uBase;
        uniform vec3 uInk;
        vec4 inked(vec4 t) {
            if (t.a < 0.004) return vec4(0.0);
            vec3 c = t.rgb / t.a;
            float hi = max(c.r, max(c.g, c.b));
            float grey = 1.0 - smoothstep(0.12, 0.3, hi - min(c.r, min(c.g, c.b)));
            // Dark tones stay near the plate, so lettering on a grey shield keeps its edge.
            c = mix(c, mix(uBase, uInk, mix(0.15, 1.0, smoothstep(0.15, 0.55, hi))), grey);
            return vec4(c * t.a, t.a) * uAlpha;
        }"""

    const val ART_FS = """#version 300 es
        precision highp float;
        in highp vec2 vLocal;
        out vec4 color;
        uniform vec4 uRect;$INK$CLIP
        void main() {
            vec2 uv = (vLocal - uRect.xy) / (uRect.zw - uRect.xy);
            vec4 t = texture(uTex, vec2(uv.x, 1.0 - uv.y));
            if (outsideBed(vLocal)) discard;
            color = inked(t);
        }"""

    const val DECAL_FS = """#version 300 es
        precision mediump float;
        in vec2 vUv;
        out vec4 color;$INK
        void main() { color = inked(texture(uTex, vUv)); }"""
}
