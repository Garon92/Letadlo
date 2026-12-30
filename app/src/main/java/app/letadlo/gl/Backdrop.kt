package app.letadlo.gl

import android.opengl.GLES30
import app.letadlo.game.CitySkyline
import app.letadlo.game.DistantRidges
import app.letadlo.game.MapType
import app.letadlo.game.World

/** Vrstva mezi oblohou a detailním terénem, na stejné hloubce jako obloha. */
internal class Backdrop(map: MapType) {
    private val hills = GpuMesh(DistantRidges.build(map))
    private val city = if (map == MapType.CITY) GpuMesh(CitySkyline.build()) else null
    private val program = GlProgram(
        """#version 300 es
        layout(location=0) in vec3 aPos;
        layout(location=1) in vec3 aNormal;
        layout(location=2) in vec4 aColor;
        uniform mat4 uViewProj;
        uniform float uAltitude;
        uniform float uGroundDip;
        uniform vec3 uSun;
        uniform vec3 uFog;
        uniform vec3 uSky;
        uniform vec3 uAloft;
        uniform vec3 uLight;
        uniform float uClarity;
        uniform vec4 uCityView;
        out vec3 vColor;
        out float vCoverage;
        out float vHeight;
        out float vHaze;

        void main() {
            vec3 p = aPos;
            vCoverage = 1.0;
            vHeight = 1.0;
            vHaze = 0.0;
            if (uCityView.w > 0.0) {
                vec3 rel = p - uCityView.xyz;
                float dist = length(rel.xz);
                // Za dohledem končí terén dřív než město. Spodní hranu fasády
                // promítneme k okraji terénu, aby budovy při vzletu nevisely ve vzduchu.
                bool base = p.y <= ${World.CITY_HEIGHT} + 0.01;
                if (base) rel.y *= max(1.0, dist / max(600.0, uCityView.w - 200.0));
                gl_Position = uViewProj * vec4(rel, 1.0);
                gl_Position.z = gl_Position.w;
                float show = (1.0 - smoothstep(9800.0, 12500.0, dist)) * (1.0 - smoothstep(70.0, 245.0, uAltitude));
                vCoverage = dist < uCityView.w ? 0.0 : show;
                // Patu věží skryje stejný přízemní opar jako v detailním městě. Na konci dohledu
                // mají i stejnou barvu, dál jsou o něco tmavší a mají znát osvětlenou stranu.
                float lit = max(dot(aNormal, uSun), 0.0);
                float beyond = smoothstep(uCityView.w, uCityView.w + 1500.0, dist);
                vColor = mix(uFog, uAloft, ${Shaders.HAZE_BLUE} + beyond * (0.22 - 0.24 * lit + 0.10 * (aColor.g - 0.3)));
                vHeight = (p.y - ${World.CITY_HEIGHT + Shaders.HAZE_FROM}) / ${Shaders.HAZE_TO - Shaders.HAZE_FROM};
                vHaze = uClarity * show;
                return;
            }
            // Při pohledu ze dna kaňonu zvedneme vrcholky, ale úpatí musí zůstat
            // u obzoru. Posun celé sítě odkrýval pod plošinou pruh oblohy.
            float radius = length(p.xz);
            float lift = max(-uAltitude, 0.0) / 15.0;
            // Při pohledu shora končí viditelný terén pod obzorem. Vést k němu
            // úpatí, nechat vzdálené vrcholy výš a protáhnout opar pod horizont.
            float peak = smoothstep(0.0, 0.045, p.y / radius);
            float drop = min(max(uAltitude, 0.0) / 15.0, uGroundDip * radius);
            p.y += mix(-uGroundDip * radius, lift - drop, peak);
            gl_Position = uViewProj * vec4(p, 1.0);
            gl_Position.z = gl_Position.w;
            float day = max(dot(aNormal, uSun), 0.0);
            float slope = dot(aNormal.xz, uSun.xz);
            float light = max(uLight.g, uLight.b);
            float sun = pow(max(dot(normalize(p), uSun), 0.0), 12.0);
            vec3 stone = mix(uFog, uSky, 0.30 + 0.15 * aColor.g - 0.17 * slope);
            vec3 snow = uFog * (0.80 + 0.10 * day) + uLight * light * (0.08 + 0.12 * day);
            vec3 col = mix(stone, snow, aColor.r) + uLight * sun * 0.19;
            float fade = smoothstep(0.0, 0.032 + lift * 0.001 + 0.45 * uGroundDip, p.y / radius + uGroundDip);
            vColor = mix(uFog, col, fade * uClarity * (1.0 - smoothstep(0.10, 0.24, uGroundDip)));
        }
        """,
        """#version 300 es
        precision highp float;
        in vec3 vColor;
        out vec4 fragColor;
        in float vCoverage;
        in float vHeight;
        in float vHaze;
        uniform vec3 uFog;
        void main() {
            if (vCoverage < 0.01) discard;
            vec3 col = vColor;
            if (vHaze > 0.0) col = mix(uFog, col, vHaze * smoothstep(0.0, 1.0, vHeight));
            fragColor = vec4(col, 1.0);
        }
        """,
    )

    fun draw(
        skyVP: FloatArray, camX: Float, camY: Float, camZ: Float, fogEnd: Float, hillRange: Float,
        altitude: Float, sun: FloatArray, fog: FloatArray,
        zenith: FloatArray, skyColor: FloatArray, light: FloatArray, clarity: Float,
    ) {
        if (altitude > 2800f || clarity < 0.01f) return
        val p = program
        p.use()
        p.setMatrix("uViewProj", skyVP)
        p.set("uAltitude", altitude)
        // Úpatí vzdálených hor nesmí poskakovat s dočasnou clonou načítaného terénu.
        p.set("uGroundDip", altitude.coerceAtLeast(0f) / (hillRange * 0.94f).coerceAtLeast(1500f))
        p.set("uSun", sun[0], sun[1], sun[2])
        p.set("uFog", fog[0], fog[1], fog[2])
        p.set("uSky", zenith[0], zenith[1], zenith[2])
        p.set("uAloft", (zenith[0] + skyColor[0]) * 0.5f, (zenith[1] + skyColor[1]) * 0.5f, (zenith[2] + skyColor[2]) * 0.5f)
        p.set("uLight", light[0], light[1], light[2])
        p.set("uClarity", clarity)
        p.set("uCityView", 0f, 0f, 0f, 0f)
        hills.draw()
        if (city != null && altitude < 245f) {
            p.set("uCityView", camX, camY, camZ, fogEnd)
            GLES30.glEnable(GLES30.GL_CULL_FACE)
            city.draw()
            GLES30.glDisable(GLES30.GL_CULL_FACE)
        }
    }
}
