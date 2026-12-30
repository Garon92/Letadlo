package app.letadlo.gl

import android.opengl.GLES30.*
import android.util.Log
import app.letadlo.game.World

/** Malý zrcadlený obraz břehu na hladině. Stačí hrubá geometrie a barvy vrcholů. */
internal class CoastReflection {
    companion object {
        const val UNIT = 4
        const val RANGE = 1460f
        private const val WIDTH = 320
        private const val HEIGHT = 160
    }

    private val buffer = SceneBuffer(UNIT)
    private val shader = try {
        GlProgram(
            """#version 300 es
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in vec3 aNormal;
            layout(location = 2) in vec4 aColor;
            uniform mat4 uViewProj;
            uniform vec3 uSun, uLight, uAmbient, uRange;
            out vec4 paint;
            out float height;
            void main() {
                gl_Position = uViewProj * vec4(aPos, 1.0);
                float sun = max(0.0, dot(aNormal, uSun));
                float fade = 1.0 - smoothstep(0.43, 1.0, distance(aPos.xz, uRange.xy) * uRange.z);
                paint = vec4(aColor.rgb * (uAmbient + sun * uLight), fade);
                height = aPos.y;
            }
            """,
            """#version 300 es
            precision highp float;
            in vec4 paint;
            in float height;
            out vec4 color;
            void main() {
                if (height < 0.0) discard;
                color = paint;
            }
            """,
        )
    } catch (e: RuntimeException) {
        Log.w("Coast", "Odrazy nejsou dostupné.", e)
        null
    }
    private var amount = 1f
    val matrix = FloatArray(16)
    val frustum = FloatArray(16)

    init {
        if (shader != null && !buffer.allocate(WIDTH, HEIGHT)) {
            buffer.release()
            Log.w("Coast", "Nedostupná textura pro odrazy.")
        }
    }

    /** Při adaptaci kvality nenechat obraz břehu na hladině zmizet skokem. */
    fun fade(quality: Int, dt: Float) {
        amount = (amount + (if (quality == 2) 1.8f else -2.6f) * dt).coerceIn(0f, 1f)
    }

    fun begin(vp: FloatArray, sky: SkyLight, x: Float, y: Float, z: Float): Float {
        val strength = amount * (1f - World.smoothstep(165f, 320f, y))
        if (strength <= 0f || y <= 0f || shader == null || buffer.fbo == 0) return 0f
        // Násobení matice odrazem podle roviny y = 0 změní jen druhý sloupec.
        vp.copyInto(matrix)
        for (i in 4..7) matrix[i] = -matrix[i]
        glBindFramebuffer(GL_FRAMEBUFFER, buffer.fbo)
        glViewport(0, 0, WIDTH, HEIGHT)
        glClearColor(0f, 0f, 0f, 0f)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        shader.use()
        shader.setMatrix("uViewProj", matrix)
        shader.set("uRange", x, z, 1f / RANGE)
        shader.set("uSun", sky.dir[0], sky.dir[1], sky.dir[2])
        shader.set("uLight", sky.light[0], sky.light[1], sky.light[2])
        shader.set("uAmbient", sky.ambSky[0], sky.ambSky[1], sky.ambSky[2])
        return strength
    }

    fun end(width: Int, height: Int) = buffer.restore(width, height)
}
