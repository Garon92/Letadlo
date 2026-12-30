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

    private val buffer = SceneBuffer(3)
    private var windowWidth = 0
    private var windowHeight = 0
    private var reduced = false
    var width = 1
        private set
    var height = 1
        private set

    /** Před přípravou částic. Při neúspěchu zkusíme znovu až po změně velikosti nebo kvality. */
    fun prepare(w: Int, h: Int, low: Boolean) {
        if (w == windowWidth && h == windowHeight && low == reduced) return
        if (buffer.fbo != 0) buffer.release()
        windowWidth = w
        windowHeight = h
        reduced = low
        width = w.coerceAtLeast(1)
        height = h.coerceAtLeast(1)
        if (!low || copy == null || w <= 0 || h <= 0) return

        width = (w * 0.72f).toInt().coerceAtLeast(1)
        height = (h * 0.72f).toInt().coerceAtLeast(1)
        if (!buffer.allocate(width, height)) {
            Log.w("RenderTarget", "Scéna ${width}×$height není dostupná, ponechávám plné rozlišení.")
            buffer.release()
            width = w
            height = h
        }
    }

    /** Až po renderShadows(), které se vrací do okna. */
    fun bind() {
        if (buffer.fbo == 0) return
        glBindFramebuffer(GL_FRAMEBUFFER, buffer.fbo)
        glViewport(0, 0, width, height)
    }

    /** Po celé scéně včetně kabiny. Renderer tu má vypnuté míchání barev i ořez. */
    fun present() {
        if (buffer.fbo == 0 || copy == null) return
        buffer.restore(windowWidth, windowHeight)
        glDisable(GL_DEPTH_TEST)
        copy.use()
        glBindVertexArray(skyVao)
        glDrawArrays(GL_TRIANGLES, 0, 3)
        glBindVertexArray(0)
        glEnable(GL_DEPTH_TEST)
    }
}

/** Barevná textura s vlastní hloubkou pro odrazy a nižší rozlišení scény. */
internal class SceneBuffer(private val unit: Int) {
    private val names = IntArray(3)
    val fbo get() = names[0]
    private val depthOnly = intArrayOf(GL_DEPTH_ATTACHMENT)

    fun allocate(width: Int, height: Int): Boolean {
        glGenFramebuffers(1, names, 0)
        glGenTextures(1, names, 1)
        glGenRenderbuffers(1, names, 2)
        if (names.any { it == 0 }) return false
        // Zůstane navázaná na vlastní jednotce až do příští změny velikosti.
        glActiveTexture(GL_TEXTURE0 + unit)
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

    fun release() {
        glDeleteFramebuffers(1, names, 0)
        glDeleteTextures(1, names, 1)
        glDeleteRenderbuffers(1, names, 2)
        names.fill(0)
    }

    fun restore(w: Int, h: Int) {
        glInvalidateFramebuffer(GL_FRAMEBUFFER, 1, depthOnly, 0)
        glBindFramebuffer(GL_FRAMEBUFFER, 0)
        glViewport(0, 0, w, h)
    }
}
