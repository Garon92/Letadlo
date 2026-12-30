package app.letadlo.gl

import android.opengl.GLES30.*
import android.opengl.Matrix
import kotlin.math.abs

/**
 * Podrobná mapa vlastního letadla v lokálních souřadnicích a větší, méně často
 * obnovovaná mapa krajiny. Obě jsou ortografické, se směrem aktuálního světla.
 */
internal class SunShadows(private val span: Float) {
    private val depth = GlProgram(
        """#version 300 es
        layout(location=0) in vec3 aPos;
        uniform mat4 uViewProj;
        uniform mat4 uModel;
        void main() { gl_Position = uViewProj * uModel * vec4(aPos, 1.0); }
        """,
        """#version 300 es
        precision mediump float;
        void main() {}
        """,
    )

    internal class ShadowMap(val size: Int) {
        val matrix = FloatArray(16)
        val fbo: Int
        val texture: Int
        val valid: Boolean

        init {
            val name = IntArray(1)
            glGenTextures(1, name, 0)
            texture = name[0]
            glBindTexture(GL_TEXTURE_2D, texture)
            glTexStorage2D(GL_TEXTURE_2D, 1, GL_DEPTH_COMPONENT24, size, size)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_MODE, GL_COMPARE_REF_TO_TEXTURE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_FUNC, GL_LEQUAL)
            glGenFramebuffers(1, name, 0)
            fbo = name[0]
            glBindFramebuffer(GL_FRAMEBUFFER, fbo)
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, texture, 0)
            glDrawBuffers(1, intArrayOf(GL_NONE), 0)
            glReadBuffer(GL_NONE)
            valid = glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE
            glBindFramebuffer(GL_FRAMEBUFFER, 0)
        }

        fun bind(unit: Int) {
            glActiveTexture(GL_TEXTURE0 + unit)
            glBindTexture(GL_TEXTURE_2D, texture)
        }
    }

    private val craft = ShadowMap(512)
    private val land = ShadowMap(1536)
    private val projection = FloatArray(16)
    private val view = FloatArray(16)
    private var x = 0f
    private var y = 0f
    private var z = 0f
    private var sun: FloatArray? = null
    private var age = 0
    private var lastVersion = -1
    private var landOn = false
    var craftOn = false
        private set

    private fun begin(map: ShadowMap, dir: FloatArray, radius: Float, range: Float, cx: Float, cy: Float, cz: Float) {
        glBindFramebuffer(GL_FRAMEBUFFER, map.fbo)
        glViewport(0, 0, map.size, map.size)
        glClear(GL_DEPTH_BUFFER_BIT)
        Matrix.orthoM(projection, 0, -radius, radius, -radius, radius, 0.1f, range * 2f)
        Matrix.setLookAtM(view, 0, cx + dir[0] * range, cy + dir[1] * range, cz + dir[2] * range,
            cx, cy, cz, 0f, 1f, 0f)
        Matrix.multiplyMM(map.matrix, 0, projection, 0, view, 0)
        depth.setMatrix("uViewProj", map.matrix)
    }

    internal inline fun render(
        width: Int, height: Int, dir: FloatArray, cx: Float, cy: Float, cz: Float, version: Int,
        scenery: Boolean, plane: Boolean, drawLand: (GlProgram, FloatArray) -> Unit, drawCraft: (GlProgram) -> Unit,
    ) {
        age++
        craftOn = plane && craft.valid
        landOn = scenery && land.valid
        val redraw = landOn && (dir !== sun || abs(cx - x) + abs(cy - y) + abs(cz - z) > 160f ||
            version != lastVersion && age > 12)
        if (!craftOn && !redraw) return
        depth.use()
        glEnable(GL_POLYGON_OFFSET_FILL)
        glPolygonOffset(1.7f, 3f)
        if (redraw) {
            sun = dir
            x = cx
            y = cy
            z = cz
            age = 0
            lastVersion = version
            begin(land, dir, 720f, 1800f, cx, cy, cz)
            drawLand(depth, land.matrix)
        }
        if (craftOn) {
            begin(craft, dir, span, span * 2f, 0f, 0f, 0f)
            drawCraft(depth)
        }
        glDisable(GL_POLYGON_OFFSET_FILL)
        glBindFramebuffer(GL_FRAMEBUFFER, 0)
        glViewport(0, 0, width, height)
    }

    fun bind(p: GlProgram, craftDistance: Float) {
        land.bind(1)
        craft.bind(2)
        glActiveTexture(GL_TEXTURE0)
        p.set("uLandDepth", 1)
        p.set("uCraftDepth", 2)
        p.setMatrix("uLandVP", land.matrix)
        p.setMatrix("uCraftVP", craft.matrix)
        // Stínový objem má poloosy span, span a 2×span. Celý se vejde do
        // koule o poloměru √6×span i při pohledu ze strany nebo z dálky.
        val reach = if (craftOn) craftDistance + 2.45f * span + 1f else 0f
        p.set("uShadows", if (landOn) 1f else 0f, reach)
    }
}
