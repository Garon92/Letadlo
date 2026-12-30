package app.letadlo.gl

import android.opengl.GLES30.*
import app.letadlo.game.RainGlass

/** Celé sklo vykreslí jedna dávka pouze v dešti. Není zapotřebí kopie plného snímku. */
internal class GlassPass {
    private val mesh = DynamicMesh().also { it.init() }
    private val drops = RainGlass()
    private val shader = GlProgram(
        """#version 300 es
        layout(location=0) in vec3 point;
        layout(location=2) in vec4 data;
        out vec2 uv;
        flat out vec3 light;
        void main() {
            gl_Position = vec4(point.xy, 0.0, 1.0);
            uv = vec2(point.z, data.a);
            light = data.rgb;
        }
        """,
        """#version 300 es
        precision mediump float;
        in vec2 uv;
        flat in vec3 light;
        out vec4 color;
        void main() {
            float y = uv.y;
            float tail = clamp(-y * 0.10, 0.0, 1.0);
            float aa = clamp(fwidth(uv.x) * .54, .06, .48);
            // Za velkou kapkou zbude tenká stopa, v jejím čele převrácený odlesk oblohy.
            float line = 1.0 - smoothstep(.08, .28 + aa, abs(uv.x));
            float film = line * (1.0 - smoothstep(-1.7, -.52, y)) * (.19 - .13 * tail);
            vec2 p = vec2(uv.x, y * (y < 0.0 ? .92 : 1.0));
            float r = length(p);
            float up = dot(p, light.xy);
            float side = dot(p, vec2(light.y, -light.x));
            float rim = smoothstep(.37, .88, r);
            float edge = 1.0 - smoothstep(.86 - aa, .94 + aa, r);
            float sky = 1.0 - smoothstep(-.55, .06, up);
            float glint = 1.0 - smoothstep(.03, .29 + aa * .3, length(vec2(side + .27, up - .46)));
            float opacity = edge * (.17 + rim * .39 + sky * .10 + glint * .60);
            vec3 tint = mix(vec3(.035,.071,.104), vec3(.79,.90,1.0), sky * (1.0 - rim * .47));
            tint += glint * vec3(1.0,1.12,1.2);
            color = vec4(tint * opacity + film * vec3(.65,.78,.85), opacity + film) * light.z;
        }
        """,
    )

    fun clear() = drops.clear()

    fun update(dt: Float, speed: Float, bank: Float, aspect: Float) {
        if (drops.update(dt, speed, bank, aspect)) mesh.upload(drops.quads)
    }

    fun draw() {
        shader.use()
        glDisable(GL_DEPTH_TEST)
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
        mesh.draw()
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
        glEnable(GL_DEPTH_TEST)
    }
}
