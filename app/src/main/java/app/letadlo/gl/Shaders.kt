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
        uniform int uWeather;
        uniform float uAlpine;
        uniform sampler2D uNoise;
        uniform highp sampler2DShadow uLandDepth;
        uniform highp sampler2DShadow uCraftDepth;
        uniform mat4 uLandVP;
        uniform mat4 uCraftVP;
        uniform vec3 uCraftOrigin;
        uniform vec3 uWorldOffset;
        uniform vec2 uShadows;
        out vec4 fragColor;

        const vec3 WARM = vec3(1.0, 0.78, 0.46);

        float hash12(vec2 p) {
            vec3 p3 = fract(vec3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        float visibility(float dist) {
            float sun = 1.0;
            if (uShadows.x > 0.0 && dist < 1550.0) {
                vec3 q = (uLandVP * vec4(vWorld + uWorldOffset, 1.0)).xyz;
                float edge = max(abs(q.x), abs(q.y));
                if (edge < 1.0 && abs(q.z) < 1.0) {
                    vec3 uv = q * 0.5 + 0.5;
                    uv.z -= 0.000098;
                    float vis = texture(uLandDepth, uv);
                    sun = mix(0.24 + 0.76 * vis, 1.0, smoothstep(0.68, 0.99, edge));
                }
            }
            if (uShadows.y > 0.0) {
                vec3 q = (uCraftVP * vec4(vWorld - uCraftOrigin, 1.0)).xyz;
                if (max(abs(q.x), abs(q.y)) < 1.0 && abs(q.z) < 1.0) {
                    vec3 uv = q * 0.5 + 0.5;
                    uv.z -= 0.00042;
                    float shade = 1.0 - texture(uCraftDepth, uv);
                    shade *= 1.0 - smoothstep(0.58, 0.97, q.z);
                    sun *= 1.0 - shade * (uWeather == 3 ? 0.50 : 0.94);
                }
            }
            return sun;
        }

        // Střídání světlých luk, pastvin a kamenitých svahů v několika měřítkách.
        vec3 landscape(vec3 p, vec3 base, vec3 n, float dist) {
            vec2 uv = p.xz + p.y * vec2(0.36, 0.54);
            vec4 region = texture(uNoise, uv * 0.00058);
            vec4 detail = texture(uNoise, uv * 0.0045);
            vec4 fine = texture(uNoise, uv * 0.043);
            float meadow = region.r * 0.63 + detail.r * 0.25 + fine.r * 0.12;
            vec3 tint = mix(vec3(0.52, 0.79, 1.13), vec3(1.38, 1.14, 0.82), smoothstep(0.27, 0.72, meadow));
            base *= tint;
            if (uAlpine > 0.5) base *= vec3(0.77, 0.92, 1.14);
            if (uAlpine > 0.5) {
                float crags = (detail.g - 0.5) * 0.18 + (region.g - 0.5) * 0.15;
                float slope = clamp(1.0 - n.y + crags, 0.0, 1.0);
                float rock = max(smoothstep(0.09, 0.31, slope), smoothstep(890.0, 1150.0, p.y));
                vec3 stone = mix(vec3(0.24, 0.32, 0.44), vec3(0.60, 0.61, 0.62), detail.r);
                stone *= 0.76 + 0.38 * region.r + 0.17 * detail.b;
                base = mix(base, stone, rock);
                float ice = p.y + 250.0 * (region.g - 0.5) + 115.0 * (detail.b - 0.5) - 520.0 * slope;
                float snow = smoothstep(1000.0, 1110.0, ice);
                base = mix(base, vec3(0.94, 0.98, 1.0), snow);
                if (uWeather == 3) base = mix(base, vec3(0.88, 0.93, 1.0), 0.72 * (1.0 - smoothstep(0.12, 0.58, slope)));
            }
            base *= 0.91 + 0.12 * fine.r + 0.06 * fine.a;
            vec2 outside = max(abs(p.xz) - uRunway.zw, vec2(0.0));
            float border = length(outside);
            if (border < 165.0 && abs(p.y - uRunwayY) < 1.0) {
                float stripe = smoothstep(-0.15, 0.15, sin(0.21 * p.z)) - 0.5;
                vec3 edge = mix(vec3(0.22, 0.41, 0.16), vec3(0.57, 0.66, 0.26), detail.r);
                edge *= 0.91 + 0.10 * stripe + fine.r * 0.18;
                if (uWeather == 3 && uAlpine > 0.5) edge = mix(edge, vec3(0.88, 0.93, 1.0), 0.77);
                vec3 gravel = vec3(0.34, 0.33, 0.30) * (0.8 + fine.a * 0.36);
                edge = mix(gravel, edge, smoothstep(2.4, 3.6, border + fine.r - 0.5));
                base = mix(edge, base, smoothstep(90.0, 165.0, border));
            }
            return base;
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
            vec4 streak = texture(uNoise, vec2(u * 0.13, v * 0.005));
            vec4 grain = texture(uNoise, p * 0.071);
            float rubber = 1.0 - smoothstep(0.18, 1.32, abs(x - 2.25));
            float wear = 0.45 + 0.55 * (1.0 - smoothstep(100.0, 480.0, abs(depth - 350.0)));
            col *= 0.92 + 0.05 * step(0.5, fract(x / 8.0)) + 0.15 * streak.r;
            col *= 0.82 + 0.23 * grain.a + 0.12 * grain.g;
            col *= 1.0 - wear * rubber * (0.14 + 0.34 * streak.g);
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
            vec3 ink = vec3(0.97, 0.97, 0.94) * (0.84 + streak.r * 0.12 + grain.a * 0.08);
            col = mix(col, ink, paint * mix(0.38, 1.0, fade));
            return uWeather == 3 ? col * 0.69 : col;
        }

        vec3 cityColor(vec2 p, float dist, inout vec3 emis) {
            vec2 l = mod(p - uCity.xy, uCityGrid.x);
            float road = uCityGrid.y;
            float isRoad = max(step(l.x, road), step(l.y, road));
            vec3 asphalt = vec3(0.19, 0.22, 0.27);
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
            if (isRoad > 0.5 && dist < 700.0) {
                vec2 along = l.x < road ? l.yx : l;
                float side = abs(along.y - road * 0.5);
                float crossing = min(abs(along.x - road - 4.0), abs(along.x - uCityGrid.x + 4.0));
                float paint = step(crossing, 1.65) * step(fract(side / 1.75), 0.52) * step(side, road * 0.46);
                paint = max(paint, step(abs(side - road * 0.425), 0.14) * step(road, along.x));
                roadCol = mix(roadCol, vec3(0.90, 0.89, 0.78), paint * (1.0 - smoothstep(240.0, 700.0, dist)));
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
            bool curtain = vColor.a < 0.4;
            if (curtain) {
                vec3 ray = reflect(normalize(p - uCamPos), n);
                float sheen = smoothstep(-0.24, 0.6, ray.y + 0.07 * sin(u * 0.06));
                glass = mix(vec3(0.08, 0.17, 0.26), uSkyColor, 0.22 + 0.70 * sheen);
                glass += uLightColor * pow(max(dot(ray, uSunDir), 0.0), 60.0);
                vec2 bars = smoothstep(vec2(-blur), vec2(blur), vec2(0.46, 0.42) - pane);
                win = bars.x * bars.y;
                base = base * 0.5 + vec3(0.08, 0.13, 0.18);
                glass *= 0.86 + r * 0.21;
            }
            vec3 detailed = mix(base, glass, win);
            vec3 avg = mix(base, vec3(0.30, 0.38, 0.47), 0.32);
            if (uNight > 0.5) {
                float lit = step(0.45, hash12(cell + 71.3));
                emis += mix(win * lit * (curtain ? 0.38 + 0.42 * r : 0.72 + 0.42 * r), curtain ? 0.16 : 0.20, far) * WARM;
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
            if (uMode == 1 && vColor.a < 0.2) {
                float gain = vColor.a < 0.1 ? 1.30 + uNight * 0.5 : 0.90 - uNight * 0.23;
                fragColor = vec4(applyFog(vColor.rgb * gain, dist), 1.0);
                return;
            }
            if (uMode == 2 && vColor.a < 0.9) {
                // svítící plocha (polohová světla, budíky, světla aut, plamen)
                fragColor = vec4(applyFog(vColor.rgb * 1.15, dist), 1.0);
                return;
            }
            vec3 v = normalize(uCamPos - vWorld);
            float sun = visibility(dist);
            if (uMode == 3) {
                vec2 p = vWorld.xz;
                float amp = 1.0 - smoothstep(150.0, 1400.0, dist);
                vec3 wn = normalize(vec3(
                    amp * (0.05 * sin(p.x * 0.09 + uTime * 1.3) + 0.035 * sin(p.y * 0.13 + p.x * 0.05 - uTime * 1.7)),
                    1.0,
                    amp * (0.05 * cos(p.y * 0.08 + uTime * 1.1) + 0.035 * cos(p.x * 0.11 - uTime * 1.9))));
                vec2 ripple = texture(uNoise, p * 0.018 + vec2(0.0, uTime * 0.012)).rg - 0.5;
                wn.xz += ripple * amp * 0.21;
                wn = normalize(wn);
                float fres = pow(1.0 - max(dot(wn, v), 0.0), 3.0);
                vec3 deep = mix(vec3(0.02, 0.37, 0.46), vec3(0.008, 0.03, 0.08), uNight);
                vec3 col = mix(deep, uSkyColor, 0.2 + 0.7 * fres);
                float spec = pow(max(dot(reflect(-uSunDir, wn), v), 0.0), 90.0);
                col += uLightColor * 1.65 * spec;
                col *= 0.6 + sun * 0.4;
                col += vec3(0.0, 0.12, 0.08) * (1.0 - uNight) * texture(uNoise, p * 0.001).r;
                fragColor = vec4(applyFog(col, dist), 1.0);
                return;
            }

            vec3 n = normalize(vNormal);
            vec3 base = vColor.rgb;
            vec3 emis = vec3(0.0);
            float runway = 0.0;
            if (uMode == 0) {
                // Na strmých svazích nech vyniknout fasety horských skal.
                vec3 face = cross(dFdx(vWorld), dFdy(vWorld));
                if (face.y > 0.0 && n.y < 0.999) {
                    n = normalize(mix(n, normalize(face), 0.88 * (1.0 - smoothstep(0.75, 1.0, n.y))));
                }
                if (vWorld.x > uRunway.x && vWorld.x < uRunway.z && vWorld.z > uRunway.y && vWorld.z < uRunway.w &&
                    abs(vWorld.y - uRunwayY) < 0.6) {
                    runway = 1.0;
                    base = runwayColor(vWorld.xz, dist, emis);
                } else if (uCity.z > 0.0 && abs(vWorld.y - uCity.w) < 0.6 && distance(vWorld.xz, uCity.xy) < uCity.z + 40.0) {
                    base = cityColor(vWorld.xz, dist, emis);
                } else {
                    if (vColor.a < 0.5) base = fieldColor(vWorld.xz, dist, base);
                    base = landscape(vWorld, base, n, dist);
                }
            } else if (uMode == 1 && vColor.a < 0.6) {
                base = towerWindows(base, vWorld, n, dist, emis);
            } else if (uMode == 1 && vColor.a < 0.9) {
                base = houseWindows(base, vWorld, n, dist, emis);
            }

            float diff = max(dot(n, uSunDir), 0.0);
            float hemi = 0.5 + 0.5 * n.y;
            vec3 ambient = mix(uAmbGround, uAmbSky, hemi);
            if (uMode <= 1 && uWeather != 3) {
                float cloud = texture(uNoise, vWorld.xz * 0.00036 + vec2(0.13 + uTime * 0.0015, 0.32)).r;
                sun *= 1.0 - smoothstep(0.48, 0.78, cloud) * 0.54;
            }
            vec3 lit = base * (ambient * (0.78 + sun * 0.22) + uLightColor * diff * sun);
            if (runway > 0.0) {
                vec3 glint = reflect(-uSunDir, n);
                float sheen = pow(1.0 - max(0.0, v.y), 4.0);
                float wet = uWeather == 3 ? 0.23 : 0.035;
                lit += wet * sheen * uSkyColor * sun;
                lit += sun * uLightColor * 0.26 * pow(max(dot(glint, v), 0.0), 20.0);
            }
            if (uMode == 2) {
                vec3 ray = reflect(-v, n);
                float rim = clamp(1.0 - abs(dot(n, v)), 0.0, 1.0);
                float shine = max(dot(ray, uSunDir), 0.0);
                vec3 sky = mix(uAmbGround * 0.38, uSkyColor, smoothstep(-0.22, 0.24, ray.y));
                float fres = rim * rim * rim;
                if (vColor.a < 0.96) {
                    // Tónované sklo kabin se zřetelným odleskem obzoru.
                    float horizon = 1.0 - smoothstep(0.01, 0.15, abs(ray.y - 0.13));
                    lit = base * ambient * 0.62 + sky * (0.37 + 0.46 * fres);
                    lit += uFogColor * horizon * 0.39;
                    lit += uLightColor * pow(shine, 84.0) * 1.3 * sun;
                } else {
                    float metal = vColor.a < 0.99 ? 1.0 : 0.0;
                    lit *= 1.08;
                    lit += sky * (0.17 * fres + 0.23 * metal);
                    lit += uLightColor * sun * (0.18 * pow(shine, 8.0) + (0.34 + metal) * pow(shine, 50.0));
                    lit += uFogColor * 0.13 * fres;
                }
                // V odlescích bílého laku ponechat kresbu hran i barevných pruhů.
                vec3 bright = max(vec3(0.0), lit - 0.78);
                lit = min(lit, vec3(0.78)) + 0.22 * bright / (0.22 + bright);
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

        uniform sampler2D uNoise;
        uniform float uTime;
        uniform int uWeather;

        // Vysoká oblačnost vrstvená nad skutečnými prostorovými mraky.
        vec3 clouds(vec3 col, vec3 ray, float s, float h) {
            if (h < 0.014 || uWeather == 2) return col;
            bool rain = uWeather == 3;
            float warm = uWeather == 1 ? 1.0 : 0.0;
            vec2 uv = ray.xz * (0.13 / (0.10 + h)) + vec2(0.06 + uTime * 0.0016, -0.003);
            vec4 puff = texture(uNoise, uv);
            vec4 edge = texture(uNoise, uv * 3.73);
            float mass = 0.76 * puff.r + 0.16 * edge.r + 0.08 * edge.g;
            float cover = smoothstep(0.50, 0.56, mass);
            float side = texture(uNoise, uv + 0.014 * uSunDir.xz).r - puff.r;
            float light = clamp(0.64 - side * 4.5 - (mass - 0.6) * 2.8, 0.0, 1.0);
            light = 0.68 * light + 0.32 * floor(light * 4.0) * 0.25;
            vec3 cool = mix(vec3(0.49, 0.69, 0.92), vec3(0.54, 0.30, 0.50), warm);
            vec3 cream = mix(vec3(1.0, 1.0, 0.98), vec3(1.0, 0.67, 0.39), warm);
            vec3 tint = mix(cool, cream, light);
            tint += uSunColor * (0.54 * pow(s, 22.0) + 0.13 * (1.0 - smoothstep(0.53, 0.62, mass)));
            if (rain) {
                cover = 0.94;
                tint = mix(uZenith, uFogColor, clamp(1.3 - 1.7 * mass - side * 2.0, 0.0, 1.0));
            }
            float opacity = cover * smoothstep(0.014, 0.16, h);
            opacity *= rain ? 1.0 : uClarity * (0.88 - 0.64 * smoothstep(0.98, 1.0, s));
            return mix(col, tint, opacity);
        }

        void main() {
            vec3 dir = normalize(vRay);
            float h = clamp(dir.y, 0.0, 1.0);
            float elevation = h / (0.18 + 0.82 * h);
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
            }
            col = clouds(col, dir, s, h);
            col = mix(uFogColor, col, smoothstep(0.0, 0.038, h));
            fragColor = vec4(col, 1.0);
        }
    """.trimIndent()
}
