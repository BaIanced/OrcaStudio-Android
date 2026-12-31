package app.orcaandroid.render

/** GLSL ES 3.0 programs of [PlateRenderer]. Attribute locations are fixed with layout qualifiers. */
internal object Shaders {

    /**
     * Fraction of the key light that reaches [sc] (light-space uv + depth): 0 shadow .. 1 lit. Golden-angle taps in a disc of
     * uSoft (uv), turned per pixel so the few taps blur instead of banding; each tap is a hardware 2x2 compare. The bias
     * (uBiasMm, over the map's depth range uDepthMm) shrinks on faces turned towards the light. Every tap's depth follows the
     * receiver's own slope (planeGrad, from the screen derivatives: call it outside any branch), so a wide disc on a tilted
     * face doesn't shadow itself (grain). highp: fp16 depth compares are all acne.
     */
    private const val PCF = """
        uniform mediump sampler2DShadow uRealShadowMap;
        uniform highp float uSoft;
        uniform highp float uBiasMm;
        uniform highp float uDepthMm;
        highp vec2 planeGrad(highp vec3 sc) {
            highp vec2 dx = dFdx(sc.xy), dy = dFdy(sc.xy);
            highp float det = dx.x * dy.y - dx.y * dy.x;
            if (abs(det) < 1e-12) return vec2(0.0);
            return clamp(vec2(dFdx(sc.z) * dy.y - dFdy(sc.z) * dx.y, dFdy(sc.z) * dx.x - dFdx(sc.z) * dy.x) / det, -4.0, 4.0);
        }
        highp float lightAt(highp vec3 sc, highp vec2 grad, highp float ndl, int taps, highp float soft) {
            highp float z = sc.z - uBiasMm * max(1.0 - ndl, 0.15) / uDepthMm;
            highp float rot = 6.2832 * fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
            highp float s = 0.0;
            for (int i = 0; i < taps; ++i) {
                highp float a = float(i) * 2.39996 + rot;
                highp float r = sqrt((float(i) + 0.5) / float(taps)) * soft;
                highp vec2 o = vec2(cos(a), sin(a)) * r;
                s += texture(uRealShadowMap, vec3(sc.xy + o, z + dot(o, grad)));
            }
            return s / float(taps);
        }"""

    /** Selected copies the mesh shader highlights and drags (more are selected but not drawn so). */
    const val MAX_SELECTED = 64

    /** Filament slots with a colour and material of their own in the shaders: the engine's most paintable ones (EnforcerBlockerType::ExtruderMax). */
    const val MAX_FILAMENTS = 32

    /** [colors] (r, g, b each) as the shaders' uFilamentColors; missing slots light grey. */
    fun filamentColors(colors: List<FloatArray>): FloatArray {
        val out = FloatArray(MAX_FILAMENTS * 3) { 0.8f }
        colors.take(MAX_FILAMENTS).forEachIndexed { i, c -> c.copyInto(out, i * 3, 0, 3) }
        return out
    }

    /**
     * Scene mesh: position, normal, (selection id = object * INSTANCE_ID_STRIDE + instance, volume
     * type; 100 + filament for parts).
     */
    const val MESH_VS = """#version 300 es
        uniform mat4 uMvp;
        uniform mat4 uLightMvp;
        uniform vec2 uSelected[$MAX_SELECTED];
        uniform int uSelectedCount;
        uniform int uSolo;
        uniform vec3 uDrag;
        uniform vec3 uScaleAnchor;
        uniform mat3 uScale;
        uniform int uRotOn;
        uniform mat3 uRot;
        uniform vec3 uRotPivot;
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aInfo;
        out vec3 vNormal;
        out highp vec3 vWorld;
        out highp vec4 vShadowCoord;
        flat out float vType;
        flat out float vSelected;
        // Build workspace: the plate's other objects, 1 drawn solid (uSolo 3), 2 ghosted (uSolo 4, pass 9 only).
        flat out float vOther;
        out vec3 vBary;
        void main() {
            // Non-indexed triangles: the corner within its triangle, for the wireframe selection style.
            int k = gl_VertexID % 3;
            vBary = vec3(k == 0, k == 1, k == 2);
            float selected = 0.0;
            for (int i = 0; i < uSelectedCount; ++i)
                if (aInfo.x > uSelected[i].x - 0.5 && aInfo.x < uSelected[i].y + 0.5) selected = 1.0;
            // Solo (paint shop): only the selection is drawn; everything else goes outside the clip volume.
            if (uSolo == 1 && selected < 0.5) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
            // Build workspace: only the build object, whose volumes have ids -1000 - volume.
            if (uSolo == 2 && aInfo.x > -999.5) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
            vOther = aInfo.x > -999.5 ? (uSolo == 4 ? 2.0 : uSolo == 3 ? 1.0 : 0.0) : 0.0;
            vNormal = aNormal;
            vType = aInfo.y;
            vSelected = selected;
            // A resize (or push / pull) drag shows the new size live: the selection scales about uScaleAnchor.
            vec3 p = uScaleAnchor + mix(aPos - uScaleAnchor, uScale * (aPos - uScaleAnchor), selected);
            // A rotate drag turns it live about its box's centre (uRotOn is 0 unless set).
            if (uRotOn == 1 && selected > 0.5) { p = uRotPivot + uRot * (p - uRotPivot); vNormal = uRot * aNormal; }
            vWorld = p + selected * uDrag;
            // Normal offset (0.4 mm): the receiver is looked up a little outside its own surface, against acne.
            vShadowCoord = uLightMvp * vec4(vWorld + aNormal * 0.4, 1.0);
            gl_Position = uMvp * vec4(vWorld, 1.0);
        }"""

    /**
     * uPass 0: opaque parts (type 0, or 100 + 0-based filament); 1: translucent modifiers/negative volumes/blockers/enforcers and the
     * prime tower (type 99);
     * 2: paint overlay (types 5 fuzzy skin, 6/7 support enforce/block, 8/9 seam, 10+ filament);
     * 3: contact shadow map (parts seen from above; how close to the bed, max-blended);
     * 4: depth-only pass of the real shadow map (parts seen from the key light); 5/6: selection masks;
     * 7: realistic mode's clear filaments (transmission > 0), blended premultiplied after the opaque scene;
     * 8: cut x-ray (the cut copy where the scene hides it: a faint ghost and the cut line); 9: Build workspace ghosts of the other objects.
     */
    const val MESH_FS = """#version 300 es
        precision mediump float;
        uniform int uPass;
        uniform float uShadowFade;
        uniform vec3 uPartColor;
        uniform vec3 uSelectedColor;
        uniform vec3 uFilamentColors[$MAX_FILAMENTS];
        // Surface look per filament (FilamentMaterial): a = highlight power, strength, metallic tint, sky reflection;
        // b = grazing sheen, wrap lighting, diffuse factor.
        uniform vec4 uMatA[$MAX_FILAMENTS];
        uniform vec4 uMatB[$MAX_FILAMENTS];
        // Realistic mode (uRealistic 1): perceptual roughness, metallic, clear coat, clear coat roughness per filament.
        uniform vec4 uMatP[$MAX_FILAMENTS];
        uniform int uRealistic;
        uniform int uHidden;
        uniform highp vec4 uSection;
        uniform int uSectionOn;
        uniform highp vec3 uEye;
        """ + PCF + """
        uniform int uUseRealShadow;
        uniform highp float uAoSoft;
        uniform float uShadowStrength;
        uniform vec3 uKeyDir;
        uniform float uKeyStrength;
        uniform int uSelStyle;
        uniform float uOverhangZ;
        uniform int uOverhangAll;
        uniform int uWireAll;
        uniform highp vec4 uCutBand;
        uniform int uCutBandOn;
        // Layer lines: first layer height, layer height (mm; y 0 = off).
        uniform highp vec2 uLayers;
        in vec3 vBary;
        in vec3 vNormal;
        in highp vec3 vWorld;
        in highp vec4 vShadowCoord;
        flat in float vType;
        flat in float vSelected;
        flat in float vOther;
        out vec4 color;

        // Realistic mode, after Google Filament's standard material: GGX distribution, height-correlated Smith visibility,
        // Schlick fresnel, Lambert diffuse and an optional clear coat, lit by the key light (with its shadow) and a
        // procedural studio environment instead of an HDR image. Linear light, PBR Neutral tone mapping, gamma 2.2 out.
        const float PI = 3.14159265;
        const float EXPOSURE = 0.42;
        // A softbox seen towards direction d: centre c, angular radius rad, blurred by roughness r (the blur keeps its energy).
        float softbox(vec3 d, vec3 c, float rad, float r) {
            float a2 = 2.0 * (1.0 - dot(d, c));
            float b2 = rad * rad + 1.4 * r * r;
            return rad * rad / b2 * (1.0 - smoothstep(0.55 * b2, 1.25 * b2, a2));
        }
        // Studio radiance towards d (z up) as seen by a surface of perceptual roughness r (1 = the diffuse average):
        // a dark floor, a bright horizon band, a soft sky, a big softbox where the key light is (kc) and a strip light
        // to the side. box = how much of the key softbox the point sees (the key light's wide shadow: AO).
        vec3 studio(vec3 d, float r, vec3 kc, float box) {
            float w = mix(0.03, 0.9, r);
            vec3 sky = mix(vec3(0.50, 0.52, 0.56), vec3(0.30, 0.34, 0.42), clamp(d.z, 0.0, 1.0));
            vec3 c = mix(vec3(0.07, 0.065, 0.06), sky, smoothstep(-w, w, d.z));
            c += vec3(0.30, 0.29, 0.27) * exp(-abs(d.z) / (0.06 + 0.6 * r)) * (1.0 - 0.6 * r);
            c += vec3(4.0, 3.9, 3.75) * softbox(d, kc, 0.38, r) * box;
            c += vec3(1.9, 2.0, 2.2) * softbox(d, vec3(0.86, 0.26, 0.44), 0.22, r);
            return c;
        }
        highp float dGgx(highp float a, highp float noh, highp vec3 n, highp vec3 h) {
            highp vec3 nxh = cross(n, h);
            highp float x = noh * a;
            highp float k = a / (dot(nxh, nxh) + x * x);
            return min(k * k / PI, 65504.0);
        }
        highp float vSmith(highp float a, highp float nov, highp float nol) {
            highp float a2 = a * a;
            highp float gv = nol * sqrt((nov - a2 * nov) * nov + a2);
            highp float gl = nov * sqrt((nol - a2 * nol) * nol + a2);
            return min(0.5 / (gv + gl), 65504.0);
        }
        vec3 fSchlick(vec3 f0, float u) { float f = pow(1.0 - u, 5.0); return f0 + (vec3(1.0) - f0) * f; }
        // Karis' analytic fit of the split-sum DFG term (mobile IBL): scale and bias for f0.
        vec2 envDfg(float r, float nov) {
            vec4 t = r * vec4(-1.0, -0.0275, -0.572, 0.022) + vec4(1.0, 0.0425, 1.04, -0.04);
            float a004 = min(t.x * t.x, exp2(-9.28 * nov)) * t.x + t.y;
            return vec2(-1.04, 1.04) * a004 + t.zw;
        }
        // Khronos PBR Neutral tone mapping: below ~0.76 the colour passes unchanged (a lit face shows the filament's own
        // hue), only highlights are compressed and pale towards white. ACES (until 2026-10-25) shifted hues per channel
        // (amber #FEC600 turned lemon) and washed the colours out.
        vec3 neutral(vec3 c) {
            float x = min(c.r, min(c.g, c.b));
            c -= x < 0.08 ? x - 6.25 * x * x : 0.04;
            float peak = max(c.r, max(c.g, c.b));
            if (peak < 0.76) return c;
            float np = 1.0 - 0.0576 / (peak - 0.52);
            c *= np / peak;
            return mix(c, vec3(np), 1.0 - 1.0 / (0.15 * (peak - np) + 1.0));
        }
        // mp = uMatP (roughness, metallic, clear coat, coat roughness); mb.x sheen, mb.y wrap (translucent plastics), mb.w
        // transmission. box = the key softbox's visibility, ao = the contact occlusion near the bed (both 1 = open).
        // Returns premultiplied colour and coverage: a = 1 opaque; a clear part lets 1 - a of what lies behind through,
        // less at grazing angles (fresnel), while its reflections stay at full strength.
        vec4 realisticShade(vec3 srgb, vec3 n, vec3 v, vec3 lk, float lit, float box, float ao, vec4 mp, vec4 mb) {
            vec3 base = pow(srgb, vec3(2.2));
            float pr = clamp(mp.x, 0.045, 1.0);
            highp float a = pr * pr;
            vec3 diffColor = base * (1.0 - mp.y);
            vec3 f0 = mix(vec3(0.04), base, mp.y);
            float nov = max(dot(n, v), 1e-4);
            vec3 r = reflect(-v, n);
            vec3 envD = studio(n, 1.0, lk, box) * ao;
            // Specular occlusion from the AO (Lagarde): grazing and rough reflections are hidden less.
            float so = clamp(pow(nov + ao, exp2(-16.0 * float(a) - 1.0)) - 1.0 + ao, 0.0, 1.0);
            // Environment: diffuse from the blurred studio, specular from the studio blurred by the roughness.
            vec2 dfg = envDfg(pr, nov);
            vec3 dif = diffColor * envD;
            vec3 spec = studio(r, pr, lk, box) * (f0 * dfg.x + dfg.y) * so;
            // Key light (E = illuminance / PI so the diffuse needs no 1/PI); wrap reaches round the terminator.
            float e = 2.4 * uKeyStrength * lit;
            highp vec3 h = normalize(lk + v);
            float nol = max(dot(n, lk), 0.0);
            float nolw = max((dot(n, lk) + mb.y) / (1.0 + mb.y), 0.0);
            highp float noh = max(dot(n, h), 0.0);
            float loh = max(dot(lk, h), 0.0);
            vec3 fr = fSchlick(f0, loh) * float(dGgx(a, noh, n, h) * vSmith(a, nov, nol));
            dif += diffColor * nolw * e;
            spec += fr * PI * nol * e;
            // Sheen (matte): a soft lightening at grazing angles.
            dif += mix(vec3(1.0), base, 0.5) * mb.x * pow(1.0 - nov, 3.0) * 1.5 * envD;
            // Clear coat: a thin glossy layer over the base (glossy PETG, translucent); attenuates what lies under it.
            if (mp.z > 0.0) {
                float cr = clamp(mp.w, 0.045, 1.0);
                highp float ca = cr * cr;
                float fcv = fSchlick(vec3(0.04), nov).x * mp.z;
                float fcl = fSchlick(vec3(0.04), loh).x * mp.z;
                float coat = float(dGgx(ca, noh, n, h)) * 0.25 / max(loh * loh, 1e-3) * fcl;
                dif *= 1.0 - fcv;
                spec = spec * (1.0 - fcv) + studio(r, cr, lk, box) * fcv * so + vec3(coat * PI * nol * e);
            }
            // Exposure: a face in the key light lands near the filament colour itself (0.5 overexposed: user 2026-10-25).
            vec3 c = pow(neutral((dif + spec) * EXPOSURE), vec3(1.0 / 2.2));
            if (mb.w <= 0.0) return vec4(c, 1.0);
            // Clear: coverage a of the opaque look, the reflections alone over what shows through (display space, so the
            // gamma curve doesn't brighten the premultiplied colour).
            float al = 1.0 - mb.w * (1.0 - fSchlick(vec3(0.04), nov).x);
            return vec4(c * al + pow(neutral(spec * EXPOSURE), vec3(1.0 / 2.2)) * (1.0 - al), al);
        }

        // Printed layer lines from the height above the bed: each layer is a rounded bead, so the normal n tilts down
        // at its bottom and up at its top (in place), and the joints get a dark groove (returned, 1 = none). gn = the
        // face's own normal: flat faces get no lines. The lines fade out as a layer gets under ~5 px on screen (finer
        // ones would alias into moire); a soft sine profile at a few px sharpens into the bead's round one close up.
        float layerLines(inout vec3 n, vec3 gn) {
            if (uLayers.y <= 0.0) return 1.0;
            highp float z = vWorld.z;
            highp float lz = z < uLayers.x ? z / uLayers.x - 1.0 : (z - uLayers.x) / uLayers.y;
            float px = 1.0 / max(float(fwidth(lz)), 1e-4);
            float vis = smoothstep(2.5, 5.0, px) * (1.0 - smoothstep(0.92, 0.985, abs(gn.z)));
            if (vis <= 0.0) return 1.0;
            float t = float(fract(lz));
            float s = 2.0 * t - 1.0;
            float tilt = mix(-sin(6.2831853 * t) * 0.45, s / sqrt(max(1.0 - s * s, 0.2)) * 0.35, smoothstep(8.0, 16.0, px));
            vec3 up = vec3(0.0, 0.0, 1.0) - n * n.z;
            float ul = length(up);
            if (ul > 1e-3) n = normalize(n + up / ul * tilt * vis);
            // Groove at least ~1 px wide; only once a layer is 6+ px.
            float gw = max(0.08, 1.2 / px);
            float g = 1.0 - smoothstep(0.0, gw, min(t, 1.0 - t));
            return 1.0 - 0.3 * g * vis * smoothstep(5.0, 8.0, px);
        }

        void main() {
            int type = int(vType + 0.5);
            bool part = type == 0 || type >= 100;
            // Build workspace ghosts (uPass 9): the other objects' front faces, faint grey; no shadow, selection or depth.
            if (uPass == 9) {
                if (vOther < 1.5 || !part || !gl_FrontFacing || (uSectionOn == 1 && dot(uSection.xyz, vWorld) > uSection.w)) discard;
                float l = 0.6 + 0.4 * abs(dot(normalize(vNormal), normalize(vec3(0.3, 0.4, 0.85))));
                color = vec4(vec3(0.8) * l, 0.22);
                return;
            }
            if (vOther > 1.5) discard;
            if (uPass == 5 || uPass == 6) {
                // Selection mask: 5 the selected parts as seen (other parts hide them), 6 all of them (x-ray, no depth test).
                if (!(part || type == 99) || (uSectionOn == 1 && dot(uSection.xyz, vWorld) > uSection.w)) discard;
                if ((type == 99 || uPass == 6) && vSelected < 0.5) discard;
                color = vec4(vSelected);
                return;
            }
            if (uPass == 4) {
                // Real shadow map: depth only; parts cast, cut-away geometry doesn't.
                if (!part || (uSectionOn == 1 && dot(uSection.xyz, vWorld) > uSection.w)) discard;
                return;
            }
            if (uPass == 3) {
                // Contact shadow: geometry near the bed casts most, fading out by uShadowFade mm up.
                if (!part || (uSectionOn == 1 && dot(uSection.xyz, vWorld) > uSection.w)) discard;
                float k = 1.0 - clamp(vWorld.z / uShadowFade, 0.0, 1.0);
                color = vec4(k * k);
                return;
            }
            if (uPass == 8) {
                // Cut x-ray, drawn depth GL_GREATER: the hidden faces of the cut copy faintly, the plane's line on them in red.
                if (!part || vSelected < 0.5 || uCutBandOn == 0 || (uSectionOn == 1 && dot(uSection.xyz, vWorld) > uSection.w)) discard;
                highp float s = dot(uCutBand.xyz, vWorld) - uCutBand.w;
                float hw = max(fwidth(s) * 1.5, 0.3);
                float line = 1.0 - smoothstep(hw * 0.6, hw, abs(s));
                color = vec4(mix(vec3(1.0, 0.75, 0.75), vec3(1.0, 0.15, 0.15), line), 0.07 + 0.75 * line);
                return;
            }
            if ((uPass == 0 || uPass == 7) && !part && !(uPass == 7 && type >= 10 && type < 98)) discard;
            // The lit part passes: 0 opaque, 7 clear filaments in realistic mode (blended after everything opaque).
            bool lit0 = uPass == 0 || uPass == 7;
            // 99: the estimated prime tower (scene mesh, translucent pass).
            if (uPass == 1 && (part || (type >= 5 && type != 99 && type != 98))) discard;
            if (uSectionOn == 1) {
                // Section view: the camera side of the plane is cut away. Inside faces seen through
                // the cut stand in for the desktop's cut faces (MeshClipper, dark grey).
                if (dot(uSection.xyz, vWorld) > uSection.w) discard;
                if (!gl_FrontFacing) {
                    if (uPass != 0) discard;
                    color = vec4(0.25, 0.25, 0.25, 1.0);
                    return;
                }
            }
            vec3 n = normalize(vNormal);
            float light = 0.35 + 0.65 * abs(dot(n, normalize(vec3(0.35, -0.55, 0.75))));
            vec3 base;
            float alpha = 1.0;
            if (part) {
                vec3 own = type >= 100 ? uFilamentColors[clamp(type - 100, 0, $MAX_FILAMENTS - 1)] : uPartColor;
                // Very dark filaments keep some shading (black would be a flat silhouette).
                own = max(own, vec3(0.13));
                base = (uSelStyle & 32) != 0 ? mix(own, uSelectedColor, vSelected * 0.75) : own;
            }
            else if (type == 1) { base = vec3(0.6, 0.6, 0.6); alpha = 0.25; }
            else if (type == 2) { base = vec3(0.95, 0.85, 0.3); alpha = 0.35; }
            else if (type == 3) { base = vec3(0.95, 0.25, 0.25); alpha = 0.4; }
            else if (type == 4) { base = vec3(0.25, 0.55, 1.0); alpha = 0.4; }
            else if (type == 5) base = vec3(0.35, 0.3, 0.45);
            else if (type == 6) base = vec3(0.2, 0.85, 0.35);
            else if (type == 7) base = vec3(0.95, 0.25, 0.25);
            else if (type == 8) base = vec3(0.3, 0.55, 1.0);
            else if (type == 9) base = vec3(1.0, 0.6, 0.1);
            else if (type == 99) { base = vec3(0.70, 0.89, 0.67); alpha = 0.5; }
            else if (type == 98) { base = vec3(0.96, 0.58, 0.2); alpha = 0.45; }
            else base = uFilamentColors[clamp(type - 10, 0, $MAX_FILAMENTS - 1)];
            // Paint shop: hidden filament layers (bit = 0-based filament) are a plain grey, parts and paint alike.
            int filament = type >= 100 ? type - 100 : (type >= 10 && type < 98 ? type - 10 : -1);
            bool hidden = filament >= 0 && filament < $MAX_FILAMENTS && ((uHidden >> filament) & 1) != 0;
            if (hidden) base = vec3(0.62);
            // Colour paint (pass 2, over the parts) is lit like a part of its filament: material, shadow, realistic mode.
            bool paint = (uPass == 2 || uPass == 7) && type >= 10 && type < 98;
            if (paint) base = max(base, vec3(0.13));
            if (part || paint) {
                // The filament's material; parts without one and hidden filaments keep the plain plastic look.
                int mi = hidden ? -1 : (paint ? clamp(type - 10, 0, $MAX_FILAMENTS - 1) : (type >= 100 ? clamp(type - 100, 0, $MAX_FILAMENTS - 1) : -1));
                vec4 ma = mi >= 0 ? uMatA[mi] : vec4(36.0, 0.16, 0.0, 0.0);
                vec4 mb = mi >= 0 ? uMatB[mi] : vec4(0.0, 0.0, 1.0, 0.0);
                // Clear filaments (transmission mb.w), parts and paint, leave pass 0/2 for pass 7 in realistic mode; elsewhere opaque.
                bool clear = uRealistic == 1 && mb.w > 0.0;
                if (clear != (uPass == 7)) discard;
                if (!clear) mb.w = 0.0;
                // Soft studio look for the model: sky/ground ambient (z is up), a key and a fill light, a
                // faint plastic highlight and a cool rim on silhouettes. The slice preview keeps its flat colours.
                vec3 v = normalize(uEye - vWorld);
                if (dot(n, v) < 0.0) n = -n;
                float groove = layerLines(n, normalize(vNormal));
                vec3 lk = normalize(uKeyDir);
                vec3 lf = normalize(vec3(-0.6, 0.4, 0.35));
                float sky = 0.5 + 0.5 * n.z;
                // Real shadow (highp: the depth compare needs it; fp16 would be all acne). Darkens a face as much as the
                // bed's shadow at the same darkness (dropping only the key term left it faint at 50 %); faces turned
                // from the key light are left alone (already unlit; darkening them again would double the shade).
                float ndl = max(dot(n, lk), 0.0);
                float lit = 1.0;
                float box = 1.0;
                if (uUseRealShadow == 1 && (lit0 || paint)) {
                    highp vec3 sc = vShadowCoord.xyz / vShadowCoord.w * 0.5 + 0.5;
                    highp vec2 grad = planeGrad(sc);
                    if (sc.z < 1.0 && sc.x > 0.0 && sc.x < 1.0 && sc.y > 0.0 && sc.y < 1.0) {
                        float occ = 1.0 - lightAt(sc, grad, dot(normalize(vNormal), lk), 8, uSoft);
                        lit = 1.0 - uShadowStrength * occ * smoothstep(0.0, 0.2, ndl);
                        // Realistic AO: the same map over a wide disc (uAoSoft) says how much of the key's softbox a
                        // point sees: crevices and faces under overhangs lose it, open faces keep it.
                        if (uRealistic == 1)
                            box = mix(1.0, lightAt(sc, grad, dot(normalize(vNormal), lk), 6, uAoSoft), smoothstep(0.0, 0.2, ndl));
                    }
                }
                // Contact AO: the bed hides part of the studio from faces just above it, side faces most.
                float ao = 1.0 - 0.5 * (1.0 - smoothstep(0.0, 6.0, vWorld.z)) * (0.5 - 0.5 * n.z);
                // Wrap lighting lets the key reach round the terminator (translucent plastics); 0 = plain Lambert.
                float ndlw = max((dot(n, lk) + mb.y) / (1.0 + mb.y), 0.0);
                float diff = (0.22 + 0.16 * sky + 0.50 * uKeyStrength * ndlw + 0.20 * max(dot(n, lf), 0.0)) * mb.z;
                vec3 shaded;
                if (uRealistic == 1) {
                    vec4 rs = realisticShade(base, n, v, lk, lit, box, ao, mi >= 0 ? uMatP[mi] : vec4(0.45, 0.0, 0.0, 0.0), mb);
                    shaded = rs.rgb;
                    alpha = rs.a;
                }
                else {
                    float spec = pow(max(dot(n, normalize(lk + v)), 0.0), ma.x) * ma.y * uKeyStrength;
                    float ndv = max(dot(n, v), 0.0);
                    float rim = pow(1.0 - ndv, 3.0) * 0.14;
                    // Metallic tint: silk's highlight and reflection take the filament's colour instead of white.
                    vec3 tint = mix(vec3(1.0), min(base * 1.6, vec3(1.0)), ma.z);
                    // Sky reflection, stronger at grazing angles (fresnel): ground below the horizon, sky above.
                    vec3 r = reflect(-v, n);
                    vec3 env = mix(vec3(0.32, 0.30, 0.28), vec3(0.75, 0.85, 1.0), smoothstep(-0.2, 0.4, r.z));
                    vec3 refl = env * tint * ma.w * (0.2 + 0.8 * pow(1.0 - ndv, 4.0));
                    // Grazing sheen: matte filaments go soft and light at the silhouette instead of a sharp highlight.
                    vec3 sheen = mix(vec3(1.0), base, 0.5) * mb.x * pow(1.0 - ndv, 2.0) * (0.5 + 0.5 * sky);
                    shaded = (base * diff + tint * spec) * lit + (refl + sheen) * mix(1.0, lit, 0.5)
                        + vec3(0.55, 0.7, 1.0) * rim * (0.4 + 0.6 * sky);
                }
                shaded *= groove;
                // Highlight overhangs (support painting): the selection's faces steeper than the angle, by their own normal.
                // "Show overhangs": every part's, but not the faces standing on the bed (they need no support).
                // Undersides are in shadow: the red leans little on the light, so it stays readable there.
                if ((vSelected > 0.5 || (uOverhangAll == 1 && vWorld.z > 0.05)) && lit0 && normalize(vNormal).z < uOverhangZ)
                    shaded = mix(shaded, vec3(1.0, 0.3, 0.2) * (0.7 + 0.3 * diff), 0.75);
                if (vSelected > 0.5 && lit0) {
                    // Rim glow: the selection colour on faces turning away from the eye.
                    if ((uSelStyle & 4) != 0)
                        shaded = mix(shaded, uSelectedColor * 1.2, smoothstep(0.3, 0.9, 1.0 - max(dot(n, v), 0.0)));
                    // Wireframe: the triangle edges, about 1 px (fwidth) wide; fades out on triangles under ~10 px
                    // (dense meshes would turn solid).
                    if ((uSelStyle & 8) != 0) {
                        vec3 w = fwidth(vBary);
                        vec3 e = smoothstep(vec3(0.0), w, vBary);
                        float dense = 1.0 - smoothstep(0.06, 0.12, max(max(w.x, w.y), w.z));
                        shaded = mix(shaded, uSelectedColor, (1.0 - min(min(e.x, e.y), e.z)) * 0.8 * dense);
                    }
                }
                // View > Wireframe: every part's triangle edges, same fade as the selection's.
                if (uWireAll == 1 && lit0) {
                    vec3 w = fwidth(vBary);
                    vec3 e = smoothstep(vec3(0.0), w, vBary);
                    float dense = 1.0 - smoothstep(0.06, 0.12, max(max(w.x, w.y), w.z));
                    // Dark lines on light parts, light lines on dark ones.
                    vec3 lineCol = dot(shaded, vec3(0.333)) > 0.3 ? vec3(0.08, 0.1, 0.12) : vec3(0.85, 0.9, 0.95);
                    shaded = mix(shaded, lineCol, (1.0 - min(min(e.x, e.y), e.z)) * 0.7 * dense);
                }
                // Cut tool: a red line where the cut plane meets the selected object's surface (about 3 px wide, at least 0.3 mm),
                // and a light red wash on the part that goes above the plane.
                if (uCutBandOn == 1 && vSelected > 0.5 && lit0) {
                    highp float s = dot(uCutBand.xyz, vWorld) - uCutBand.w;
                    float hw = max(fwidth(s) * 1.5, 0.3);
                    shaded = mix(shaded, vec3(1.0, 0.15, 0.15), 0.9 * (1.0 - smoothstep(hw * 0.6, hw, abs(s))));
                    shaded = mix(shaded, vec3(1.0, 0.3, 0.3), s > 0.0 ? 0.12 : 0.0);
                }
                color = vec4(shaded, alpha);
                return;
            }
            color = vec4(base * light, alpha);
        }"""

    const val LINE_VS = """#version 300 es
        uniform mat4 uMvp;
        uniform vec3 uOffset;
        layout(location = 0) in vec3 aPos;
        out highp vec3 vWorld;
        void main() { vWorld = aPos + uOffset; gl_Position = uMvp * vec4(vWorld, 1.0); }"""

    /**
     * Lines of any width (GL line width is 1 px on many GPUs, WSA's included): each segment is a quad, its corners pushed
     * sideways on screen by half of uWidth px. aOther = the segment's other end, aSide = +1 / -1 (flipped at that end). Uses LINE_FS.
     */
    const val WIDE_LINE_VS = """#version 300 es
        uniform mat4 uMvp;
        uniform vec3 uOffset;
        uniform vec2 uViewport;
        uniform float uWidth;
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aOther;
        layout(location = 2) in float aSide;
        out highp vec3 vWorld;
        out highp float vAlong;
        void main() {
            vWorld = aPos + uOffset;
            vec4 p = uMvp * vec4(vWorld, 1.0);
            vec4 q = uMvp * vec4(aOther + uOffset, 1.0);
            vec2 d = (q.xy / q.w - p.xy / p.w) * uViewport;
            vec2 n = length(d) > 1e-6 ? normalize(vec2(-d.y, d.x)) : vec2(0.0, 1.0);
            // Screen pixels along the line, the same way from both ends (for dashes).
            vec2 t = n.y > 0.0 || (n.y == 0.0 && n.x < 0.0) ? vec2(n.y, -n.x) : vec2(-n.y, n.x);
            vAlong = dot(p.xy / p.w * uViewport * 0.5, t);
            p.xy += n * aSide * uWidth / uViewport * p.w;
            gl_Position = p;
        }"""

    /** LINE_FS for WIDE_LINE_VS: [uDash] > 0 draws dashes that long (screen pixels) with gaps as long. */
    const val WIDE_LINE_FS = """#version 300 es
        precision mediump float;
        uniform vec3 uColor;
        uniform highp vec4 uSection;
        uniform int uSectionOn;
        uniform float uDash;
        in highp vec3 vWorld;
        in highp float vAlong;
        out vec4 color;
        void main() {
            if (uSectionOn == 1 && dot(uSection.xyz, vWorld) > uSection.w) discard;
            if (uDash > 0.0 && mod(vAlong, 2.0 * uDash) > uDash) discard;
            color = vec4(uColor, 1.0);
        }"""

    /** Beds, travels and overlays; travels are cut by the section view like the toolpaths. */
    const val LINE_FS = """#version 300 es
        precision mediump float;
        uniform vec3 uColor;
        uniform highp vec4 uSection;
        uniform int uSectionOn;
        in highp vec3 vWorld;
        out vec4 color;
        void main() {
            if (uSectionOn == 1 && dot(uSection.xyz, vWorld) > uSection.w) discard;
            color = vec4(uColor, 1.0);
        }"""

    /**
     * The bed's 10 mm grid as one quad per bed (uRect, plate-local x0, y0, x1, y1, moved by uOffset): each line is
     * drawn from its distance in pixels, so it stays 1 px wide and smooth instead of the stepped, broken GL_LINES of
     * near-top views, and a direction whose lines crowd from ~8 to ~3 px apart fades out instead of shimmering into dashes.
     */
    const val GRID_VS = """#version 300 es
        uniform mat4 uMvp;
        uniform highp vec4 uRect;
        uniform vec3 uOffset;
        out highp vec2 vLocal;
        void main() {
            vec2 c = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
            vLocal = mix(uRect.xy, uRect.zw, c);
            gl_Position = uMvp * vec4(vLocal + uOffset.xy, 0.0, 1.0);
        }"""

    const val GRID_FS = """#version 300 es
        precision highp float;
        uniform vec3 uColor;
        uniform vec4 uRect;
        // Samples per view pixel (supersampling): the lines stay a view pixel wide.
        uniform float uPxScale;
        // > 0: the Build workspace's floor, fading out towards this radius (mm) from the quad's middle.
        uniform float uFade;
        in vec2 vLocal;
        out vec4 color;
        // Round / odd beds: only inside this outline (uClipN points, 0 = rectangle).
        uniform int uClipN;
        uniform vec2 uClip[64];
        bool outsideBed() {
            if (uClipN == 0) return false;
            bool inside = false;
            int j = uClipN - 1;
            for (int i = 0; i < uClipN; i++) {
                vec2 a = uClip[i]; vec2 b = uClip[j];
                if ((a.y > vLocal.y) != (b.y > vLocal.y) && vLocal.x < (b.x - a.x) * (vLocal.y - a.y) / (b.y - a.y) + a.x) inside = !inside;
                j = i;
            }
            return !inside;
        }
        float axis(float g, float w, float lo, float hi) {
            // Lines on the bed's edge belong to the outline.
            float at = floor(g + 0.5) * 10.0;
            if (at < lo + 0.01 || at > hi - 0.01) return 0.0;
            float d = abs(g - floor(g + 0.5)) / max(w, 1e-6);
            return clamp(1.0 - d, 0.0, 1.0) * (1.0 - smoothstep(0.12, 0.3, w));
        }
        void main() {
            if (outsideBed()) discard;
            vec2 g = vLocal / 10.0;
            vec2 w = fwidth(g) * uPxScale;
            float a = max(axis(g.x, w.x, uRect.x, uRect.z), axis(g.y, w.y, uRect.y, uRect.w));
            if (uFade > 0.0) a *= 1.0 - smoothstep(uFade * 0.4, uFade, length(vLocal - (uRect.xy + uRect.zw) * 0.5));
            if (a < 0.004) discard;
            color = vec4(uColor, a);
        }"""

    /** Plate surface: a flat dark plate (the grid and bed-type decals go on top). uAlpha 1 = the solid top side, less = the see-through underside. */
    const val PLATE_FS = """#version 300 es
        precision highp float;
        uniform float uAlpha;
        in highp vec2 vLocal;
        out vec4 color;
        uniform int uClipN;
        uniform vec2 uClip[64];
        void main() {
            if (uClipN > 0) {
                bool inside = false;
                int j = uClipN - 1;
                for (int i = 0; i < uClipN; i++) {
                    vec2 a = uClip[i]; vec2 b = uClip[j];
                    if ((a.y > vLocal.y) != (b.y > vLocal.y) && vLocal.x < (b.x - a.x) * (vLocal.y - a.y) / (b.y - a.y) + a.x) inside = !inside;
                    j = i;
                }
                if (!inside) discard;
            }
            color = vec4(0.17, 0.18, 0.19, uAlpha);
        }"""

    /** The vendor's bed texture on the plate: premultiplied bitmap stretched over the printable area's box (v down = +y up), clipped to the bed, scaled by uAlpha. */
    const val BEDTEX_FS = """#version 300 es
        precision highp float;
        uniform sampler2D uTex;
        uniform vec4 uRect;
        uniform float uAlpha;
        in highp vec2 vLocal;
        out vec4 color;
        uniform int uClipN;
        uniform vec2 uClip[64];
        void main() {
            if (uClipN > 0) {
                bool inside = false;
                int j = uClipN - 1;
                for (int i = 0; i < uClipN; i++) {
                    vec2 a = uClip[i]; vec2 b = uClip[j];
                    if ((a.y > vLocal.y) != (b.y > vLocal.y) && vLocal.x < (b.x - a.x) * (vLocal.y - a.y) / (b.y - a.y) + a.x) inside = !inside;
                    j = i;
                }
                if (!inside) discard;
            }
            vec2 uv = (vLocal - uRect.xy) / (uRect.zw - uRect.xy);
            color = texture(uTex, vec2(uv.x, 1.0 - uv.y)) * uAlpha;
        }"""

    /** The printer's own bed model (STL): position + normal, moved by uOffset, in the plate's dark colour with a soft fixed light. */
    const val BEDMODEL_VS = """#version 300 es
        uniform mat4 uMvp;
        uniform vec3 uOffset;
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        out vec3 vNormal;
        void main() {
            vNormal = aNormal;
            gl_Position = uMvp * vec4(aPos + uOffset, 1.0);
        }"""

    const val BEDMODEL_FS = """#version 300 es
        precision mediump float;
        in vec3 vNormal;
        uniform vec3 uColor;
        uniform float uContrast;
        uniform float uRim;
        uniform float uAlpha;
        out vec4 color;
        void main() {
            vec3 n = normalize(vNormal);
            float l = (1.0 - uContrast) + uContrast * abs(dot(n, normalize(vec3(0.35, -0.5, 0.8))));
            float rim = uRim * pow(1.0 - abs(n.z), 2.0);
            color = vec4(uColor * l * 1.15 + vec3(rim), uAlpha);
        }"""

    /** Bed-type decals: a textured quad on the bed plane at uQuad = x, y, w, h (mm); the image's top edge is the high-y side. */
    const val DECAL_VS = """#version 300 es
        uniform mat4 uMvp;
        uniform highp vec4 uQuad;
        out vec2 vUv;
        void main() {
            vec2 c = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
            vUv = vec2(c.x, 1.0 - c.y);
            gl_Position = uMvp * vec4(uQuad.xy + c * uQuad.zw, 0.0, 1.0);
        }"""

    const val DECAL_FS = """#version 300 es
        precision mediump float;
        uniform sampler2D uTex;
        uniform float uAlpha;
        in vec2 vUv;
        out vec4 color;
        void main() { color = texture(uTex, vUv) * uAlpha; }"""

    /** Plate badges (numbers, icons): textured quads on the bed plane from a premultiplied atlas. */
    const val BADGE_VS = """#version 300 es
        uniform mat4 uMvp;
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec2 aUv;
        out vec2 vUv;
        void main() { vUv = aUv; gl_Position = uMvp * vec4(aPos, 1.0); }"""

    const val BADGE_FS = """#version 300 es
        precision mediump float;
        uniform sampler2D uAtlas;
        in vec2 vUv;
        out vec4 color;
        void main() { color = texture(uAtlas, vUv); }"""

    const val POINT_FS = """#version 300 es
        precision mediump float;
        in vec3 vColor;
        out vec4 color;
        void main() {
            vec2 c = gl_PointCoord - vec2(0.5);
            if (dot(c, c) > 0.25) discard;
            color = vec4(vColor, 1.0);
        }"""

    /** Markers: position + kind (0 retract, 1 unretract, 2 seam, 3 wipe, 4 measurement, 5 thin wall, 6 open edge, 7 self-intersection, 8 sharp edge). */
    const val POINT_VS = """#version 300 es
        uniform mat4 uMvp;
        uniform vec3 uOffset;
        uniform int uKinds;
        uniform vec3 uEye;
        uniform float uPxScale;
        uniform highp vec4 uSection;
        uniform int uSectionOn;
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in float aKind;
        out vec3 vColor;
        void main() {
            int kind = int(aKind + 0.5);
            vec3 world = aPos + uOffset;
            // Toolpath markers sit on the bead's centre line at its top, inside the wall's lifted box (PATH_VS), so the
            // point's one depth value lost from every angle (seams never showed, user r297). Pull them toward the camera:
            // sideways past the bead's half width, up only past the lift, so a seam one layer down stays hidden from above.
            vec3 toEye = normalize(uEye - world);
            vec3 pull = kind == 4 ? vec3(0.0) : vec3(toEye.xy * 0.35, toEye.z * 0.07);
            // Hidden kinds and markers on the section view's cut-away side go off screen.
            if (((uKinds >> kind) & 1) == 0 || (uSectionOn == 1 && dot(uSection.xyz, world) > uSection.w)) {
                gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return;
            }
            vColor = kind == 0 ? vec3(0.9, 0.1, 0.9) : kind == 1 ? vec3(0.1, 0.8, 0.9) : kind == 2 ? vec3(0.95, 0.95, 0.95)
                   : kind == 3 ? vec3(1.0, 0.9, 0.0) : kind == 5 ? vec3(1.0, 0.55, 0.0) : kind == 6 ? vec3(0.9, 0.1, 0.1)
                   : kind == 7 ? vec3(0.9, 0.2, 1.0) : kind == 8 ? vec3(0.2, 0.9, 0.3) : vec3(1.0, 0.3, 0.3);
            gl_Position = uMvp * vec4(world + pull, 1.0);
            gl_PointSize = (kind == 4 ? 16.0 : kind >= 5 ? 13.0 : 7.0) * uPxScale;
        }"""

    /**
     * Instanced toolpath boxes. Per vertex: corner (u along the segment, side, vertical) and face
     * normal in the segment frame; per instance: segment ends, role, width, height, scheme value.
     */
    const val PATH_VS = """#version 300 es
        uniform mat4 uMvp;
        uniform vec3 uOrigin;
        uniform int uScheme;
        uniform int uHidden;
        uniform vec2 uRange;
        uniform vec3 uRoleColors[20];
        uniform vec3 uFilamentColors[$MAX_FILAMENTS];
        // Index of the first drawn segment, so a segment's depth order (below) doesn't change with the layer slider.
        uniform int uFirst;
        layout(location = 0) in vec3 aCorner;
        layout(location = 1) in vec3 aFace;
        layout(location = 2) in vec3 aP0;
        layout(location = 3) in vec3 aP1;
        layout(location = 4) in float aRole;
        layout(location = 5) in float aWidth;
        layout(location = 6) in float aHeight;
        layout(location = 7) in float aValue;
        // Ends of the previous and next segments in the buffer (far away at its ends): they mitre the joints.
        layout(location = 8) in vec3 aPrevP0;
        layout(location = 9) in vec3 aPrevP1;
        layout(location = 10) in vec3 aNextP0;
        layout(location = 11) in vec3 aNextP1;
        out vec3 vColor;
        out highp vec3 vWorld;
        out float vBead;
        out float vAcross;
        out vec3 vRight;
        // The face (right, up, dir weights) comes from each triangle's last vertex: the box shares its corners (PlateRenderer.uploadBox).
        flat out vec3 vFace;
        flat out vec3 vUp;
        flat out vec3 vDir;
        flat out float vSideFace;
        flat out float vTopFace;
        flat out float vWidth;
        flat out float vHeight;

        vec3 rightOf(vec3 a, vec3 b) {
            vec3 s = cross(b - a, vec3(0.0, 0.0, 1.0));
            return length(s) > 1e-6 ? normalize(s) : vec3(0.0);
        }

        vec3 gradient(float t) {
            t = clamp(t, 0.0, 1.0);
            vec3 c0 = vec3(0.04, 0.17, 0.48), c1 = vec3(0.07, 0.55, 0.83), c2 = vec3(0.13, 0.79, 0.38),
                 c3 = vec3(0.96, 0.84, 0.13), c4 = vec3(0.89, 0.24, 0.13);
            if (t < 0.25) return mix(c0, c1, t * 4.0);
            if (t < 0.5) return mix(c1, c2, (t - 0.25) * 4.0);
            if (t < 0.75) return mix(c2, c3, (t - 0.5) * 4.0);
            return mix(c3, c4, (t - 0.75) * 4.0);
        }

        void main() {
            // aRole = role + 32 * (depth label + 1) (Preview.cpp label_layer); older files carry the role alone.
            int roleTag = int(aRole + 0.5);
            int role = clamp(roleTag & 31, 0, 19);
            int label = (roleTag >> 5) - 1;
            if (((uHidden >> role) & 1) == 1) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
            vec3 d = aP1 - aP0;
            float len = length(d);
            vec3 dir = len > 1e-5 ? d / len : vec3(1.0, 0.0, 0.0);
            // Same function as for the neighbours' sides below, so a joint's two segments agree bit for bit.
            vec3 right = rightOf(aP0, aP1);
            if (dot(right, right) < 0.5) right = vec3(1.0, 0.0, 0.0);
            vec3 up = cross(right, dir);
            float w = max(aWidth, 0.05) * 0.5;
            float h = max(aHeight, 0.05);
            // A joint with the segment before / after (same point) is mitred: the end face bisects the turn, so
            // the boxes neither overlap nor leave a notch (their end caps poked out as dark dashes and moire).
            // Gentle bends also share the side normal, so curved walls shade smoothly instead of in facets.
            bool atEnd = aCorner.x > 0.5;
            vec3 rn = atEnd ? (distance(aNextP0, aP1) < 1e-3 ? rightOf(aNextP0, aNextP1) : vec3(0.0))
                            : (distance(aPrevP1, aP0) < 1e-3 ? rightOf(aPrevP0, aPrevP1) : vec3(0.0));
            float c = dot(rn, right);
            vec3 across;
            vec3 sideNormal = right;
            if (dot(rn, rn) > 0.5 && c > -0.5) {
                // (right + rn) / (1 + c) is symmetric in the two segments, so both compute the same corner
                // bit for bit (a watertight joint; any difference left hairline cracks along the layers).
                across = (right + rn) * (aCorner.y * w / (1.0 + c));
                if (c > 0.77) sideNormal = normalize(right + rn);
            } else {
                // Open end or sharp turn (over 120 degrees): extend by a quarter width so the corner has no gap.
                across = right * aCorner.y * w + dir * (atEnd ? 0.5 : -0.5) * w;
            }
            // The layer's height goes straight down (exact z), so neighbouring boxes share their edges exactly.
            // aCorner.z: 1 the top, -1 the layer's bottom, -2 the bottom of the overlap below.
            float t = max(aCorner.z, -1.0);
            vec3 pos = (atEnd ? aP1 : aP0) + across + vec3(0.0, 0.0, (t * 0.5 - 0.5) * h) + uOrigin;
            // The bottom reaches a little into the layer below: the layers' edges never share vertices (T-junctions),
            // so single-pixel cracks showed the darker inside through them and danced as the camera moved (user,
            // 2026-10-17). The overlap is pushed back in depth below, so the layer below keeps its own top edge. Only
            // the overlap: the walls have their own vertex ring at the layer's bottom, since a push fading up the whole
            // wall let the lower layer's top face show through above the joint (dotted rows crawling with the camera,
            // prime tower walls, user r325).
            bool overlap = aCorner.z < -1.5;
            float drop = overlap ? clamp(pos.z, 0.0, 0.15 * h) : 0.0;
            pos.z -= drop;
            vFace = aFace;
            vUp = up;
            vDir = dir;
            vBead = t - 2.0 * drop / h;
            vSideFace = abs(aFace.x);
            // Top / bottom faces are rounded across the bead's width in the fragment shader: u spans -1..1 over it.
            vTopFace = abs(aFace.y);
            vAcross = aCorner.y;
            vRight = sideNormal;
            vWidth = 2.0 * w;
            vHeight = h;
            if (uScheme == 0) vColor = uRoleColors[role];
            else if (uScheme == 7) vColor = uFilamentColors[clamp(int(aValue + 0.5), 0, $MAX_FILAMENTS - 1)];
            else vColor = gradient((aValue - uRange.x) / max(uRange.y - uRange.x, 1e-6));
            vWorld = pos;
            // Beads of different roles overlap on the same plane (skin ends run into the walls): which one won the
            // depth test flipped with every camera move (the sawtooth that strobed). A fixed lift per role makes the
            // winner the same from every angle: walls over gap fill over top skin over solid infill over sparse infill.
            float lift = role == 2 ? 4.0 : (role == 1 || role == 3) ? 3.0 : (role == 6 || role == 8 || role == 11) ? 2.0
                : (role == 5 || role == 7 || role == 9 || role == 10) ? 1.0 : 0.0;
            gl_Position = uMvp * vec4(pos + vec3(0.0, 0.0, lift * 0.01), 1.0);
            // Fixed depth order for faces on the same plane (about 4 depth-buffer steps a rank, any zoom; at 1 step the
            // overlap of neighbouring top lines still z-fought in combs, user r325 "jiggle"; Camera.clip): the role as
            // above, then the top's depth label, which differs between touching beads of one class (Preview.cpp; the
            // direction bins it replaced tied where support lines met at under 60 degrees, user r329 notch). The walls
            // rank above every top of their class, odd segments over even ones: a wall's foot under the layer below's
            // top face let that face show through as dotted rows. Crossing lines' walls are never coplanar.
            // Older preview files: the line's direction in three 60 degree bins (edges at 7.5 + 60k degrees), then parity.
            float parity = float((gl_InstanceID + uFirst) & 1);
            float a = atan(dir.y, dir.x) - 0.1309;
            float rank = aCorner.z < 0.0 ? 5.0 + parity
                : label >= 0 ? float(label) : mod(floor(a * 0.9549297), 3.0) * 2.0 + parity;
            float order = lift * 7.0 + rank;
            gl_Position.z -= order * 2e-6 * gl_Position.w;
            // The bottom overlap goes behind all of it (36 ranks; the orders above reach 34).
            if (overlap) gl_Position.z += 7.2e-5 * gl_Position.w;
        }"""

    /** PATH_FS's section cut, left out of the variant drawn while the cut is off (PlateRenderer.pathProgramNoCut). */
    const val PATH_SECTION_DISCARD = "if (uSectionOn == 1 && dot(uSection.xyz, vWorld) > uSection.w) discard;"

    const val PATH_FS = """#version 300 es
        precision mediump float;
        uniform highp vec4 uSection;
        uniform int uSectionOn;
        in vec3 vColor;
        in highp vec3 vWorld;
        in float vBead;
        in float vAcross;
        in vec3 vRight;
        flat in vec3 vFace;
        flat in vec3 vUp;
        flat in vec3 vDir;
        flat in float vSideFace;
        flat in float vTopFace;
        flat in float vWidth;
        flat in float vHeight;
        uniform highp vec3 uEye;
        // Samples per view pixel each way (supersampling): the regimes below go by view pixels, since a pattern finer
        // than the view's pixels beats against them however finely it is drawn; the filters use the samples.
        uniform float uPxScale;
        out vec4 color;
        // Same soft key/fill/sky light as the model (no highlight: it would shimmer on layer lines),
        // so faces turned from the key light keep their shape instead of dropping to one dark tone.
        // uCamLight (0-1, the lab slider) swaps that light for one at the eye (camL, set per fragment in main): the ambient
        // stays, the key and fill (0.66 together) become one light along the view, two-sided like the undersides above.
        uniform float uCamLight;
        vec3 camL = vec3(0.0, 0.0, 1.0);
        float shade(vec3 n) {
            float sky = 0.5 + 0.5 * n.z;
            float studio = 0.42 * max(dot(n, normalize(vec3(0.35, -0.55, 0.75))), 0.0)
                + 0.24 * max(dot(n, normalize(vec3(-0.6, 0.4, 0.35))), 0.0);
            return 0.30 + 0.12 * sky + mix(studio, 0.66 * abs(dot(n, camL)), uCamLight);
        }
        // A bead's shade at u (-1..1 across a skin line or up a wall's layer; past the ends it wraps onto the next bead):
        // the normal rolls off along axis towards the bead's edges, which darken by edge.
        float beadShade(vec3 n, vec3 axis, float u, float tilt, float edge) {
            u -= 2.0 * floor((u + 1.0) * 0.5);
            return shade(normalize(n + axis * (u * tilt))) * (1.0 - edge * pow(abs(u), 6.0));
        }
        // The mean of beadShade over a bead (4 points, midpoint rule; the edge's |u|^6 averages 1/7). The wave and the far
        // mean below take it as their level, so no regime shifts the brightness where it fades in or out (a flat shade()
        // level made a light band where the layers were 2-3 px apart, user r335).
        float beadMean(vec3 n, vec3 axis, float tilt, float edge) {
            float s = 0.0;
            for (int i = 0; i < 4; ++i) s += shade(normalize(n + axis * ((float(i) * 0.5 - 0.75) * tilt)));
            return s * 0.25 * (1.0 - edge / 7.0);
        }
        void main() {
            if (uSectionOn == 1 && dot(uSection.xyz, vWorld) > uSection.w) discard;
            camL = normalize(uEye - vWorld);
            // A top or bottom face seen from inside the bead is never the one to show (user r339): culled, not discarded
            // here, so the early depth test stays on (PlateRenderer.uploadBox / drawExtrusions, NOTES-gl-audit item 5).
            // Undersides are lit like tops (user 2026-10-20, as desktop Orca's camera light and Blender's viewport do):
            // the lights here sit above, which left a bottom skin flat dark with no lines.
            vec3 n = normalize(vRight * vFace.x + vUp * abs(vFace.y) + vDir * vFace.z);
            float light = shade(n);
            // Beads are rounded like real extrusions: skin lines across their width (edges a little darker), walls up
            // each layer with a groove where two layers meet. Close up (8+ px a bead) that profile is drawn, averaged
            // over the pixel's footprint (4 samples). Smaller, its sharp edges beat against the pixel grid into contour
            // rings, so it turns into a smooth wave (dark at the joints): a wave can't alias down to 2 px a bead, and it
            // fades out from 3 to 2 px. (r317-r329 faded the lines out below 8 px: none at the framing zoom, user r329
            // "keep the layer line detail" over a perfect moire fix.) u spans 2 a bead.
            bool top = vTopFace > 0.5;
            float u = top ? vAcross : vBead;
            float fu = max(fwidth(u), 1e-4);
            float fv = fu * uPxScale;
            if (vTopFace + vSideFace > 0.5) {
                float detail = 1.0 - smoothstep(0.25, 0.5, fv);
                vec3 axis = top ? vRight : vec3(0.0, 0.0, 1.0);
                float tilt = top ? 0.9 : 0.8;
                float edge = top ? 0.3 : 0.0;
                // The profile's mean: the bead's, less the groove's (its tent averages fu / 2), held where the profile is gone.
                float level = beadMean(n, axis, tilt, edge) * (top ? 1.0 : 1.0 - 0.11 * min(fu, 0.5 / uPxScale));
                float wave = level * (1.0 + (top ? 0.1 : 0.15) * cos(3.14159265 * u) * (1.0 - smoothstep(0.67, 1.0, fv)));
                float profile = wave;
                if (detail > 0.0) {
                    float sum = 0.0;
                    for (int i = 0; i < 4; ++i)
                        sum += beadShade(n, axis, u + fu * (float(i) * 0.25 - 0.375), tilt, edge);
                    // The groove: a tent 1 px each side of the joint, so a line darkens the same whatever its sub-pixel
                    // position (a thinner, sharper one broke into dashes crossing pixel rows).
                    float groove = top ? 0.0 : clamp(1.0 - (1.0 - abs(u)) / fu, 0.0, 1.0);
                    profile = sum * 0.25 * (1.0 - 0.22 * groove);
                }
                light = mix(wave, profile, detail);
            }
            // A layer's lit top strip and darker side beat against the pixel grid into dashed bands (user r316) when
            // the layers are only a pixel or two apart or a face is under a pixel (dotted arcs, r319). There both faces
            // take the mean of the two shades, weighted by how much of each the eye sees, as a pixel covering both
            // shows; each face keeps its own shading in that mean, so a big face (a top skin seen from above) looks the
            // same. Only that close: r320 blended up to 9 px apart and washed out the layer lines (user r329).
            if (vTopFace + vSideFace > 0.5) {
                highp vec3 v = normalize(uEye - vWorld);
                vec3 side = vRight * (dot(vRight, v) < 0.0 ? -1.0 : 1.0);
                // "Top" is whichever flat face the eye sees: the bottom skin from below (max(v.z, 0) took it as unseen
                // and flattened bottom skins to the side's mean wherever the bead sides didn't show, user r338).
                float facing = dot(vUp, v);
                float wTop = vWidth * abs(facing);
                float wSide = vHeight * abs(dot(side, v));
                // World size of a pixel here: the less stretched screen direction (the other one runs along the face).
                highp float pix = max(min(length(dFdx(vWorld)), length(dFdy(vWorld))), 1e-6) * uPxScale;
                float far = max(1.0 - smoothstep(3.0, 9.0, (wTop + wSide) / pix), 1.0 - smoothstep(1.0, 3.0, min(wTop, wSide) / pix));
                // A wall's side takes the mean only as a sliver beside the tops (seen from high above): a straight wall
                // hides each layer's top under the next layer, so mixing that lit top in made a light band across the
                // wall where its layers got small (user r335). A top that is drawn at all is seen.
                if (!top) far *= 1.0 - smoothstep(0.15, 0.3, wSide / max(wTop + wSide, 1e-4));
                // The other face at its own level (its wave's mean), as its pixels show it.
                float lTop = top ? light : beadMean(vUp, vRight, 0.9, 0.3);
                float lSide = top ? beadMean(side, vec3(0.0, 0.0, 1.0), 0.8, 0.0) * 0.945 : light;
                float mean = (wTop * lTop + wSide * lSide) / max(wTop + wSide, 1e-4);
                light = mix(light, mean, far);
            }
            color = vec4(vColor * light, 1.0);
        }"""

    /** Full-screen triangle (no vertex buffer): vUv covers the target 0..1. */
    const val FULLSCREEN_VS = """#version 300 es
        out vec2 vUv;
        void main() {
            vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
            vUv = p;
            gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
        }"""

    /** One texel per pixel of a target the view's size (Accumulator). */
    const val COPY_FS = """#version 300 es
        precision highp float;
        uniform sampler2D uFrame;
        out vec4 color;
        void main() {
            color = vec4(texelFetch(uFrame, ivec2(gl_FragCoord.xy), 0).rgb, 1.0);
        }"""

    /**
     * Supersampling: each view pixel is a tent-weighted mean of the big frame's samples within a view pixel of its centre
     * (Supersampler). A plain mean of its own block let layer lines about 1.5 px apart through as moire arcs.
     */
    const val DOWNSAMPLE_FS = """#version 300 es
        precision highp float;
        uniform sampler2D uFrame;
        uniform int uFactor;
        out vec4 color;
        void main() {
            float f = float(uFactor);
            vec2 c = gl_FragCoord.xy * f;
            ivec2 lo = ivec2(floor(c - f + 0.5)), last = textureSize(uFrame, 0) - 1;
            vec3 sum = vec3(0.0);
            float total = 0.0;
            for (int y = 0; y < 2 * uFactor; ++y) {
                float wy = max(1.0 - abs(float(lo.y + y) + 0.5 - c.y) / f, 0.0);
                for (int x = 0; x < 2 * uFactor; ++x) {
                    float w = wy * max(1.0 - abs(float(lo.x + x) + 0.5 - c.x) / f, 0.0);
                    sum += w * texelFetch(uFrame, clamp(lo + ivec2(x, y), ivec2(0), last), 0).rgb;
                    total += w;
                }
            }
            color = vec4(sum / total, 1.0);
        }"""

    /**
     * Selection outline over the frame from the mask (r: selected parts as seen, g: all of them): a ring uWidth px around
     * the seen parts (uOutline), and with uXray a fainter ring and fill where they are hidden behind other parts.
     */
    const val OUTLINE_FS = """#version 300 es
        precision mediump float;
        uniform sampler2D uMask;
        // highp: where mediump is 16 bits it steps by 1/2048 above 0.5, more than a pixel of a tall view: a rough edge.
        uniform highp vec2 uTexel;
        uniform float uWidth;
        uniform vec3 uColor;
        uniform int uOutline;
        uniform int uXray;
        in highp vec2 vUv;
        out vec4 color;
        void main() {
            vec2 c = texture(uMask, vUv).rg;
            vec2 near = vec2(0.0);
            for (int i = 0; i < 12; ++i) {
                float a = float(i) * 0.5235988;
                highp vec2 d = vec2(cos(a), sin(a)) * uTexel * uWidth;
                near = max(near, max(texture(uMask, vUv + d).rg, texture(uMask, vUv + d * 0.5).rg));
            }
            float alpha = 0.0;
            if (uOutline == 1) alpha = near.r * (1.0 - c.r);
            if (uXray == 1) alpha = max(alpha, max(near.g * (1.0 - c.g) * 0.6, max(c.g - c.r, 0.0) * 0.22));
            if (alpha < 0.01) discard;
            color = vec4(uColor, alpha);
        }"""

    /** Separable Gaussian (9 taps folded into 5 linear samples) along uStep (uv per tap unit). */
    const val BLUR_FS = """#version 300 es
        precision mediump float;
        uniform sampler2D uTex;
        uniform vec2 uStep;
        in vec2 vUv;
        out vec4 color;
        void main() {
            vec4 c = texture(uTex, vUv) * 0.2270270270;
            c += (texture(uTex, vUv + uStep * 1.3846153846) + texture(uTex, vUv - uStep * 1.3846153846)) * 0.3162162162;
            c += (texture(uTex, vUv + uStep * 3.2307692308) + texture(uTex, vUv - uStep * 3.2307692308)) * 0.0702702703;
            color = c;
        }"""

    /**
     * The blurred contact shadow map laid on the bed just under z = 0: the map covers uRect (x0, y0, x1, y1), the quad
     * is uClip (that rect cut to one bed, so a long shadow doesn't hang in the air past the bed's edge). On a round / odd
     * bed (at uOrigin) the fragment shader also cuts it to the outline uBedClip.
     */
    const val SHADOW_VS = """#version 300 es
        uniform mat4 uMvp;
        uniform mat4 uLightMvp;
        uniform highp vec4 uRect;
        uniform highp vec4 uClip;
        uniform highp vec2 uOrigin;
        out vec2 vUv;
        out highp vec2 vLocal;
        out highp vec4 vShadowCoord;
        void main() {
            vec2 c = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
            highp vec2 xy = mix(uClip.xy, uClip.zw, c);
            vUv = (xy - uRect.xy) / (uRect.zw - uRect.xy);
            vLocal = xy - uOrigin;
            vShadowCoord = uLightMvp * vec4(xy, 0.0, 1.0);
            gl_Position = uMvp * vec4(xy, -0.02, 1.0);
        }"""

    const val SHADOW_FS = """#version 300 es
        precision mediump float;
        uniform sampler2D uTex;
        """ + PCF + """
        uniform int uReal;
        uniform float uStrength;
        uniform float uBedNdl;
        in vec2 vUv;
        in highp vec2 vLocal;
        in highp vec4 vShadowCoord;
        out vec4 color;
        // Round / odd beds: only inside this outline (uBedClipN points, 0 = rectangle), as in GRID_FS.
        uniform int uBedClipN;
        uniform highp vec2 uBedClip[64];
        bool outsideBed() {
            if (uBedClipN == 0) return false;
            bool inside = false;
            int j = uBedClipN - 1;
            for (int i = 0; i < uBedClipN; i++) {
                highp vec2 a = uBedClip[i]; highp vec2 b = uBedClip[j];
                if ((a.y > vLocal.y) != (b.y > vLocal.y) && vLocal.x < (b.x - a.x) * (vLocal.y - a.y) / (b.y - a.y) + a.x) inside = !inside;
                j = i;
            }
            return !inside;
        }
        void main() {
            // The discards come after the texture read / planeGrad: derivatives are undefined after a discard.
            if (uReal == 0) {
                color = vec4(0.0, 0.0, 0.0, uStrength * texture(uTex, vUv).r);
                if (outsideBed()) discard;
                return;
            }
            // Real shadow on the bed (flat, facing up: uBedNdl = the key light's height, z of its direction).
            highp vec3 sc = vShadowCoord.xyz / vShadowCoord.w * 0.5 + 0.5;
            float lit = 1.0;
            highp vec2 grad = planeGrad(sc);
            if (outsideBed()) discard;
            if (sc.z < 1.0 && sc.x > 0.0 && sc.x < 1.0 && sc.y > 0.0 && sc.y < 1.0) lit = lightAt(sc, grad, uBedNdl, 16, uSoft);
            color = vec4(0.0, 0.0, 0.0, uStrength * (1.0 - lit));
        }"""

    /** Colours per libslic3r ExtrusionRole (erNone ... erMixed), close to OrcaSlicer's defaults. */
    val ROLE_COLORS = floatArrayOf(
        0.5f, 0.5f, 0.5f,    // None
        1.0f, 0.90f, 0.30f,  // Perimeter (inner wall)
        1.0f, 0.49f, 0.22f,  // External perimeter
        0.12f, 0.12f, 1.0f,  // Overhang perimeter
        0.69f, 0.19f, 0.16f, // Internal (sparse) infill
        0.59f, 0.33f, 0.80f, // Solid infill
        0.94f, 0.25f, 0.25f, // Top surface
        0.40f, 0.36f, 0.78f, // Bottom surface
        1.0f, 0.55f, 0.41f,  // Ironing
        0.30f, 0.50f, 0.73f, // Bridge
        0.30f, 0.50f, 0.73f, // Internal bridge
        1.0f, 1.0f, 1.0f,    // Gap fill
        0.0f, 0.53f, 0.43f,  // Skirt
        0.0f, 0.53f, 0.43f,  // Brim
        0.0f, 1.0f, 0.0f,    // Support
        0.0f, 0.5f, 0.0f,    // Support interface
        0.0f, 0.8f, 0.4f,    // Support transition
        0.70f, 0.89f, 0.67f, // Prime tower
        0.37f, 0.82f, 0.58f, // Custom
        0.5f, 0.5f, 0.5f,    // Mixed
    )
}
