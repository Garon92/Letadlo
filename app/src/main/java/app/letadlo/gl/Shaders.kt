package app.letadlo.gl

object Shaders {

    const val MODE_TERRAIN = 0
    const val MODE_OBJECTS = 1
    const val MODE_PLANE = 2
    const val MODE_WATER = 3
    const val MODE_SHADOW = 4
    const val MODE_EFFECT = 5
    const val MODE_DECAL = 6
    const val MODE_GLOW = 7
    const val MODE_CLOUD = 8

    val WORLD_VS = """
        #version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec4 aColor;
        uniform mat4 uViewProj;
        uniform mat4 uModel;
        out vec3 vWorld;
        out vec3 vNormal;
        out vec4 vColor;
        void main() {
            vec4 w = uModel * vec4(aPos, 1.0);
            vWorld = w.xyz;
            vNormal = mat3(uModel) * aNormal;
            vColor = aColor;
            gl_Position = uViewProj * w;
        }
    """.trimIndent()

    val WORLD_FS = """
        #version 300 es
        precision highp float;
        in vec3 vWorld;
        in vec3 vNormal;
        in vec4 vColor;
        uniform int uMode;
        uniform vec3 uSunDir;
        uniform vec3 uCamPos;
        uniform vec3 uFogColor;
        uniform vec2 uFog;
        uniform vec4 uRunway;
        uniform float uRunwayY;
        uniform vec4 uCity;
        uniform vec4 uCityGrid;
        uniform vec4 uTint;
        uniform float uTime;
        uniform float uNight;
        uniform vec3 uLightColor;
        uniform vec3 uAmbSky;
        uniform vec3 uAmbGround;
        uniform vec3 uSkyColor;
        uniform vec4 uSpot;
        uniform vec3 uSpotDir;
        out vec4 fragColor;

        const vec3 WARM = vec3(1.0, 0.78, 0.46);

        float hash12(vec2 p) {
            vec3 p3 = fract(vec3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        vec3 runwayColor(vec2 p, float dist, inout vec3 emis) {
            float halfW = 0.5 * (uRunway.z - uRunway.x);
            float halfL = 0.5 * (uRunway.w - uRunway.y);
            float u = p.x - 0.5 * (uRunway.x + uRunway.z);
            float v = p.y - 0.5 * (uRunway.y + uRunway.w);
            // Pásy asfaltu a stopy po kolech po stranách osy.
            vec3 col = vec3(0.20, 0.235, 0.28);
            float x = abs(u);
            float depth = halfL - abs(v);
            float grain = hash12(floor(vec2(u * 5.0, v * 0.14)));
            float rubber = 1.0 - smoothstep(0.45, 1.50, abs(x - 2.0));
            col *= 0.97 + 0.055 * step(0.5, fract(x / 8.0)) - rubber * (0.12 + 0.12 * grain);
            col *= mix(0.92 + 0.08 * hash12(floor(p * 3.0)), 1.0, smoothstep(30.0, 115.0, dist));
            float fade = 1.0 - smoothstep(500.0, 1800.0, dist);
            float paint = step(halfW - 1.4, x) * step(x, halfW - 0.5);
            paint = max(paint, step(x, 0.45) * step(fract(v / 50.0), 0.55) * step(120.0, depth));
            float thr = step(depth, 62.0) * step(14.0, depth);
            paint = max(paint, thr * step(fract((u + halfW) / 3.6), 0.55) * step(x, halfW - 3.0));
            // Označení dráhy 36 / 18 otočené proti příletu z každého směru.
            float dy = depth - 98.0;
            if (abs(dy) < 11.0 && abs(x - 3.75) < 2.75) {
                float dx = u * sign(v);
                bool left = dx < 0.0;
                dx -= sign(dx) * 3.75;
                bool bar = abs(dy) < 1.9 || abs(dy) > 9.1;
                if (v > 0.0) {
                    bool side = left ? dx > 1.15 : dx < -1.15 || (dy < 0.0 && dx > 1.15);
                    if (bar || side) paint = 1.0;
                } else if (left ? abs(dx) < 0.8 : bar || abs(dx) > 1.15) paint = 1.0;
            }
            if (depth > 140.0 && depth < 780.0) {
                float mark = mod(depth + 10.0, 150.0);
                if (mark < 25.0 && x > 6.0 && x < 15.0 && mod(x, 3.0) < 1.5) paint = 1.0;
                if (depth > 290.0 && depth < 340.0 && x > 5.5 && x < 12.0) paint = 1.0;
            }
            if (uNight > 0.5) {
                // světla podél okrajů a na prazích dráhy
                float lr = max(0.9, dist * 0.004);
                vec2 q = vec2(x - (halfW - 1.1), mod(v + 30.0, 60.0) - 30.0);
                float edge = 1.0 - smoothstep(lr * 0.6, lr, length(q * vec2(1.0, 0.35)));
                edge += 0.28 * (1.0 - smoothstep(0.0, 5.5, length(q * vec2(1.0, 0.6))));
                vec2 qt = vec2(mod(u + 2.5, 5.0) - 2.5, depth - 3.0);
                float th = 1.0 - smoothstep(lr * 0.6, lr, length(qt));
                vec3 tcol = v > 0.0 ? vec3(0.2, 1.0, 0.35) : vec3(1.0, 0.2, 0.15);
                emis += (vec3(1.0, 0.92, 0.7) * edge + tcol * th) * 2.5;
            }
            return mix(col, vec3(0.90), paint * mix(0.45, 1.0, fade));
        }

        vec3 cityColor(vec2 p, float dist, inout vec3 emis) {
            vec2 l = mod(p - uCity.xy, uCityGrid.x);
            float road = uCityGrid.y;
            float isRoad = max(step(l.x, road), step(l.y, road));
            vec3 asphalt = vec3(0.21, 0.215, 0.22);
            vec3 walk = vec3(0.60, 0.59, 0.56);
            if (distance(p, uCity.xy) > uCityGrid.z) {
                vec2 lot = floor((p - uCity.xy) / 40.0);
                walk = mix(vec3(0.36, 0.52, 0.23), vec3(0.30, 0.46, 0.20), hash12(lot));
            }
            float fade = 1.0 - smoothstep(300.0, 1300.0, dist);
            float lineX = step(abs(l.x - road * 0.5), 0.22) * step(fract(p.y / 12.0), 0.5) * step(road, l.y);
            float lineZ = step(abs(l.y - road * 0.5), 0.22) * step(fract(p.x / 12.0), 0.5) * step(road, l.x);
            vec3 roadCol = mix(asphalt, vec3(0.92, 0.9, 0.78), max(lineX, lineZ) * fade);
            float curb = (1.0 - isRoad) * max(step(l.x, road + 1.2), step(l.y, road + 1.2));
            if (uNight > 0.5) {
                // pouliční lampy po obou stranách ulic
                bool horiz = l.y < road;
                float along = horiz ? p.x : p.y;
                float lat = horiz ? l.y : l.x;
                float da = abs(mod(along, 32.0) - 16.0);
                float dl = min(lat, road - lat);
                float glow = 1.0 - smoothstep(0.0, 13.0, length(vec2(da, dl)));
                glow = mix(glow, 0.3, smoothstep(700.0, 2000.0, dist));
                emis += isRoad * glow * vec3(1.0, 0.7, 0.35) * 0.6;
            }
            vec3 c = mix(walk, roadCol, isRoad);
            return mix(c, walk * 0.78, curb);
        }

        vec3 fieldColor(vec2 p, float dist, vec3 grass) {
            vec2 q = vec2(0.83 * p.x - 0.55 * p.y, 0.55 * p.x + 0.83 * p.y);
            vec2 size = vec2(170.0, 115.0);
            vec2 id = floor(q / size);
            vec2 f = fract(q / size);
            float h = hash12(id + 17.0);
            vec3 c;
            if (h < 0.22) c = vec3(0.80, 0.70, 0.36);
            else if (h < 0.42) c = vec3(0.42, 0.58, 0.24);
            else if (h < 0.58) c = vec3(0.52, 0.40, 0.25);
            else if (h < 0.74) c = vec3(0.33, 0.50, 0.20);
            else if (h < 0.86) c = vec3(0.72, 0.74, 0.30);
            else c = grass;
            float fade = 1.0 - smoothstep(250.0, 900.0, dist);
            float rows = 0.9 + 0.1 * sin(q.x * (h > 0.42 && h < 0.58 ? 1.7 : 0.9));
            c *= mix(1.0, rows, fade);
            vec2 e = min(f, 1.0 - f) * size;
            float edge = 1.0 - step(2.0, min(e.x, e.y));
            return mix(c, vec3(0.28, 0.40, 0.19), edge * 0.7);
        }

        vec3 towerWindows(vec3 base, vec3 p, vec3 n, float dist, inout vec3 emis) {
            if (abs(n.y) > 0.5) return base;
            float u = abs(n.x) > abs(n.z) ? p.z : p.x;
            // Měkčí hrany malých oken a přechod k průměru omezují blikání v dálce.
            vec2 pane = abs(fract(vec2(u / 3.2, p.y / 3.6)) - vec2(0.50, 0.56));
            float blur = clamp(dist * 0.00027, 0.01, 0.22);
            vec2 coverage = smoothstep(vec2(-blur), vec2(blur), vec2(0.32, 0.26) - pane);
            float win = coverage.x * coverage.y;
            vec2 cell = vec2(floor(u / 3.2), floor(p.y / 3.6)) + floor(p.xz * 0.013);
            float r = hash12(cell);
            vec3 glass = mix(vec3(0.15, 0.21, 0.29), uSkyColor, 0.35 * r + 0.30 * smoothstep(0.0, 180.0, p.y - uCity.w));
            float far = smoothstep(380.0, 1350.0, dist);
            vec3 detailed = mix(base, glass, win);
            vec3 avg = mix(base, vec3(0.30, 0.38, 0.47), 0.32);
            if (uNight > 0.5) {
                float lit = step(0.45, hash12(cell + 71.3));
                emis += mix(win * lit * (0.90 + 0.45 * r), 0.20, far) * WARM;
            }
            return mix(detailed, avg, far);
        }

        vec3 houseWindows(vec3 base, vec3 p, vec3 n, float dist, inout vec3 emis) {
            if (abs(n.y) > 0.5) return base;
            float u = abs(n.x) > abs(n.z) ? p.z : p.x;
            float wx = fract(u / 3.2);
            float wy = fract(p.y / 3.0);
            float win = step(0.25, wx) * step(wx, 0.75) * step(0.33, wy) * step(wy, 0.75);
            float far = smoothstep(250.0, 900.0, dist);
            vec2 cell = vec2(floor(u / 3.2), floor(p.y / 3.0)) + floor(p.xz * 0.05);
            if (uNight > 0.5) {
                float lit = step(0.28, hash12(cell));
                // okna svítí, celá stěna navíc slabě září od lamp a oken
                emis += (mix(win * lit * 1.7, 0.42, far) + 0.06) * WARM;
            }
            return mix(base, vec3(0.18, 0.22, 0.28), win * (1.0 - far));
        }

        vec3 applyFog(vec3 c, float dist) {
            // Chladnější mezivrstva zvýrazní siluety nejbližších hřebenů.
            float haze = smoothstep(0.0, uFog.y, dist);
            vec3 mist = mix(uSkyColor, uFogColor, haze);
            return mix(c, mist, mix(haze, smoothstep(uFog.x, uFog.y, dist), 0.6));
        }

        void main() {
            float dist = length(vWorld - uCamPos);
            if (uMode == 4) {
                fragColor = vec4(0.0, 0.0, 0.0, uTint.a);
                return;
            }
            if (uMode == 5) {
                fragColor = vec4(applyFog(vColor.rgb * uTint.rgb, dist), uTint.a);
                return;
            }
            if (uMode == 7) {
                // zářící prvky misí – bez mlhy, aby byly vidět i zdálky
                fragColor = vec4(vColor.rgb * uTint.rgb, uTint.a);
                return;
            }
            if (uMode == 6) {
                // spálená zem – tmavá skvrna s měkkým okrajem
                fragColor = vec4(applyFog(vColor.rgb * (1.0 - 0.6 * uNight), dist), vColor.a);
                return;
            }
            if (uMode == 2 && vColor.a < 0.9) {
                // svítící plocha (polohová světla, budíky, světla aut, plamen)
                fragColor = vec4(applyFog(vColor.rgb * 1.15, dist), 1.0);
                return;
            }
            vec3 v = normalize(uCamPos - vWorld);
            if (uMode == 3) {
                vec2 p = vWorld.xz;
                float amp = 1.0 - smoothstep(150.0, 1400.0, dist);
                vec3 wn = normalize(vec3(
                    amp * (0.05 * sin(p.x * 0.09 + uTime * 1.3) + 0.035 * sin(p.y * 0.13 + p.x * 0.05 - uTime * 1.7)),
                    1.0,
                    amp * (0.05 * cos(p.y * 0.08 + uTime * 1.1) + 0.035 * cos(p.x * 0.11 - uTime * 1.9))));
                float fres = pow(1.0 - max(dot(wn, v), 0.0), 3.0);
                vec3 deep = mix(vec3(0.02, 0.37, 0.46), vec3(0.008, 0.03, 0.08), uNight);
                vec3 col = mix(deep, uSkyColor, 0.2 + 0.7 * fres);
                float spec = pow(max(dot(reflect(-uSunDir, wn), v), 0.0), 90.0);
                col += uLightColor * 1.2 * spec;
                fragColor = vec4(applyFog(col, dist), 1.0);
                return;
            }

            vec3 n = normalize(vNormal);
            vec3 base = vColor.rgb;
            vec3 emis = vec3(0.0);
            if (uMode == 0) {
                // Na strmých svazích nech vyniknout fasety horských skal.
                vec3 face = cross(dFdx(vWorld), dFdy(vWorld));
                if (face.y > 0.0 && n.y < 0.999) {
                    n = normalize(mix(n, normalize(face), 0.60 * (1.0 - smoothstep(0.78, 1.0, n.y))));
                }
                if (vWorld.x > uRunway.x && vWorld.x < uRunway.z && vWorld.z > uRunway.y && vWorld.z < uRunway.w &&
                    abs(vWorld.y - uRunwayY) < 0.6) {
                    base = runwayColor(vWorld.xz, dist, emis);
                } else if (uCity.z > 0.0 && abs(vWorld.y - uCity.w) < 0.6 && distance(vWorld.xz, uCity.xy) < uCity.z + 40.0) {
                    base = cityColor(vWorld.xz, dist, emis);
                } else {
                    if (vColor.a < 0.5) base = fieldColor(vWorld.xz, dist, base);
                    float grain = hash12(floor(vWorld.xz * 0.5));
                    base *= mix(0.94 + 0.06 * grain, 1.0, smoothstep(150.0, 600.0, dist));
                    base *= vec3(0.95, 1.03, 1.13);
                }
            } else if (uMode == 1 && vColor.a < 0.6) {
                base = towerWindows(base, vWorld, n, dist, emis);
            } else if (uMode == 1 && vColor.a < 0.9) {
                base = houseWindows(base, vWorld, n, dist, emis);
            }

            float diff = max(dot(n, uSunDir), 0.0);
            float hemi = 0.5 + 0.5 * n.y;
            vec3 lit = base * (mix(uAmbGround, uAmbSky, hemi) + uLightColor * diff);
            if (uMode == 2) {
                float spec = pow(max(dot(reflect(-uSunDir, n), v), 0.0), 28.0);
                float rim = 1.0 - abs(dot(n, v));
                lit += uLightColor * spec * 0.50 + uSkyColor * rim * rim * 0.25;
            } else if (uMode == 8) {
                // I pod mraky je rozptýlené světlo, spodky proto nejsou černé.
                lit = base * (uAmbSky + uLightColor * (0.26 + 0.62 * diff));
            }
            if (uSpot.w > 0.0) {
                // přistávací světlo letadla
                vec3 d = vWorld - uSpot.xyz;
                float dl = max(length(d), 0.001);
                float cone = smoothstep(0.93, 0.985, dot(d / dl, uSpotDir));
                float att = 1.0 / (1.0 + dl * dl * 0.00004);
                lit += base * vec3(1.0, 0.95, 0.85) * cone * att * uSpot.w;
            }
            fragColor = vec4(applyFog(lit + emis * uNight, dist), 1.0);
        }
    """.trimIndent()

    val SKY_VS = """
        #version 300 es
        uniform mat4 uInvViewProj;
        out vec3 vRay;
        void main() {
            vec2 p = vec2(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0);
            gl_Position = vec4(p, 1.0, 1.0);
            // Obloha se jen otáčí. Paprsek stačí spočítat ve vrcholech a interpolovat.
            vRay = (uInvViewProj * gl_Position).xyz;
        }
    """.trimIndent()

    val SKY_FS = """
        #version 300 es
        precision highp float;
        in vec3 vRay;
        uniform vec3 uSunDir;
        uniform vec3 uFogColor;
        uniform vec3 uZenith;
        uniform float uNight;
        uniform vec3 uSunColor;
        uniform float uHalo;
        uniform float uClarity;
        out vec4 fragColor;

        float hash13(vec3 p3) {
            p3 = fract(p3 * 0.1031);
            p3 += dot(p3, p3.zyx + 31.32);
            return fract((p3.x + p3.y) * p3.z);
        }

        float cloudNoise(vec2 p) {
            vec3 q = vec3(floor(p), 2.0);
            vec2 f = fract(p);
            f = f * f * (3.0 - 2.0 * f);
            return mix(mix(hash13(q), hash13(q + vec3(1,0,0)), f.x),
                       mix(hash13(q + vec3(0,1,0)), hash13(q + vec3(1,1,0)), f.x), f.y);
        }

        void main() {
            vec3 dir = normalize(vRay);
            float h = clamp(dir.y, 0.0, 1.0);
            float elevation = h / (0.24 + 0.76 * h);
            vec3 col = mix(uFogColor, uZenith, elevation);
            float s = max(dot(dir, uSunDir), 0.0);
            if (uNight > 0.9) {
                float star = step(0.9975, hash13(floor(dir * 600.0)));
                col += vec3(0.85, 0.88, 1.0) * star * smoothstep(0.02, 0.2, h) * (0.5 + 0.5 * hash13(floor(dir * 600.0) + 7.0)) * uClarity;
                col += uClarity * (uSunColor * smoothstep(0.99940, 0.99952, s) + vec3(0.17, 0.25, 0.42) * pow(s, 70.0));
            } else if (uClarity > 0.0) {
                float sunset = (uHalo - 1.0) * 0.4;
                col += uClarity * (vec3(0.0, 0.10, 0.08) * (1.0 - sunset) + vec3(0.27, 0.0, 0.0) * sunset)
                     * elevation * (1.0 - elevation) * 4.0;
                col += uClarity * uSunColor * (pow(s, 200.0) * 0.42 + pow(s, 9.0) * 0.21 * uHalo);
                col += uClarity * uSunColor * smoothstep(0.9988, 0.9990, s) * 2.1;
                // Vysoké mraky za skutečnými 3D oblaky. Směr paprsku drží kresbu stabilní při otáčení.
                if (h > 0.02) {
                    vec2 p = dir.xz * (2.2 / (h + 0.09));
                    float cloud = 0.69 * cloudNoise(p) + 0.31 * cloudNoise(mat2(2.4, -2.7, 2.7, 2.4) * p);
                    float cover = smoothstep(0.48, 0.73, cloud) * smoothstep(0.02, 0.18, h);
                    vec3 tint = mix(vec3(1.0, 0.99, 0.97), vec3(1.0, 0.66, 0.45), sunset);
                    col = mix(col, tint, cover * uClarity * 0.65);
                }
            }
            fragColor = vec4(col, 1.0);
        }
    """.trimIndent()
}
