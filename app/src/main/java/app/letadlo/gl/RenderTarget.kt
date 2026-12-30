package app.letadlo.gl

import android.opengl.GLES30.*
import android.util.Log

/**
 * Okno má stále rozměry displeje. Jen na nejnižší kvalitě se scéna kreslí
 * do menšího bufferu bez MSAA. Vzniká spolu se skyVao v každém novém GL kontextu.
 */
internal class RenderTarget(private val skyVao: Int) {
    // Textura 0 zůstává pro SurfaceNoise, 1 a 2 pro SunShadows.
    private val copy = try {
        GlProgram(
            """#version 300 es
            out highp vec2 uv;
            void main() {
                uv = vec2(gl_VertexID == 1 ? 2.0 : 0.0, gl_VertexID == 2 ? 2.0 : 0.0);
                gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
            }
            """,
            """#version 300 es
            precision mediump float;
            in highp vec2 uv;
            uniform sampler2D uScene;
            out vec4 color;
            void main() { color = vec4(texture(uScene, uv).rgb, 1.0); }
            """,
        ).apply {
            use()
            set("uScene", 3)
            glUseProgram(0)
        }
    } catch (e: RuntimeException) {
        Log.w("RenderTarget", "Nelze zvětšit scénu, ponechávám plné rozlišení.", e)
        null
    }

    private val names = IntArray(3)
    private val fbo get() = names[0]
    private val depthOnly = intArrayOf(GL_DEPTH_ATTACHMENT)
    private var windowWidth = 0
    private var windowHeight = 0
    private var reduced = false
    private var width = 1
    var height = 1
        private set

    /** Před přípravou částic. Při neúspěchu zkusíme znovu až po změně velikosti nebo kvality. */
    fun prepare(w: Int, h: Int, low: Boolean) {
        if (w == windowWidth && h == windowHeight && low == reduced) return
        if (fbo != 0) releaseBuffers()
        windowWidth = w
        windowHeight = h
        reduced = low
        height = h.coerceAtLeast(1)
        if (!low || copy == null || w <= 0 || h <= 0) return

        width = (w * 0.72f).toInt().coerceAtLeast(1)
        height = (h * 0.72f).toInt().coerceAtLeast(1)
        if (!allocate()) {
            Log.w("RenderTarget", "Scéna ${width}×$height není dostupná, ponechávám plné rozlišení.")
            releaseBuffers()
            height = h
        }
    }

    private fun allocate(): Boolean {
        glGenFramebuffers(1, names, 0)
        glGenTextures(1, names, 1)
        glGenRenderbuffers(1, names, 2)
        if (names.any { it == 0 }) return false
        // Na jednotce 3 může zůstat navázaná. Čte ji jen copy po odpojení FBO.
        glActiveTexture(GL_TEXTURE3)
        glBindTexture(GL_TEXTURE_2D, names[1])
        glTexStorage2D(GL_TEXTURE_2D, 1, GL_RGBA8, width, height)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        glActiveTexture(GL_TEXTURE0)
        glBindRenderbuffer(GL_RENDERBUFFER, names[2])
        glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT24, width, height)
        glBindRenderbuffer(GL_RENDERBUFFER, 0)
        glBindFramebuffer(GL_FRAMEBUFFER, fbo)
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, names[1], 0)
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, names[2])
        val valid = glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE
        glBindFramebuffer(GL_FRAMEBUFFER, 0)
        return valid
    }

    private fun releaseBuffers() {
        glDeleteFramebuffers(1, names, 0)
        glDeleteTextures(1, names, 1)
        glDeleteRenderbuffers(1, names, 2)
        names.fill(0)
    }

    /** Až po renderShadows(), které se vrací do okna. */
    fun bind() {
        if (fbo == 0) return
        glBindFramebuffer(GL_FRAMEBUFFER, fbo)
        glViewport(0, 0, width, height)
    }

    /** Po celé scéně včetně kabiny. Renderer tu má vypnuté míchání barev i ořez. */
    fun present() {
        if (fbo == 0 || copy == null) return
        glInvalidateFramebuffer(GL_FRAMEBUFFER, 1, depthOnly, 0)
        glBindFramebuffer(GL_FRAMEBUFFER, 0)
        glViewport(0, 0, windowWidth, windowHeight)
        glDisable(GL_DEPTH_TEST)
        copy.use()
        glBindVertexArray(skyVao)
        glDrawArrays(GL_TRIANGLES, 0, 3)
        glBindVertexArray(0)
        glEnable(GL_DEPTH_TEST)
    }
}
