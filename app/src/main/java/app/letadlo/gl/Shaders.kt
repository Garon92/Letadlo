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
    const val CLOUD_EDGE = .93f
    const val CLOUD_MIN_RANGE = 300f

    // Přízemní opar města: v jaké výšce nad ulicí z něj věže vystupují a jak moc jsou na konci
    // dohledu modré. Detailní město i vzdálená silueta (Backdrop) ho musí mít stejný, jinak by
    // bledé bližší věže ukously tmavší siluetu za sebou a ta by visela ve vzduchu.
    const val HAZE_FROM = 15f
    const val HAZE_TO = 170f
    const val HAZE_BLUE = 0.42f

    val WORLD_VS = """
        #version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec4 aColor;
        uniform mat4 uViewProj;
        uniform mat4 uModel;
        uniform highp int uMode;
        uniform float uCloudDepth;
        out vec3 vWorld;
        out vec3 vNormal;
        out vec4 vColor;
        void main() {
            vec4 w = uModel * vec4(aPos, 1.0);
            vWorld = w.xyz;
            vNormal = mat3(uModel) * aNormal;
            vColor = aColor;
            gl_Position = uViewProj * w;
            // Při průletu nech nejbližší povrch oblaku opticky za vlastním
            // strojem. Skutečná vzdálenost pro mlhu a prostorové osvětlení zůstává.
            if (uMode == ${MODE_CLOUD} && uCloudDepth > 0.0) {
                gl_Position.z = max(gl_Position.z, uCloudDepth * gl_Position.w);
            }
        }
    """.trimIndent()

    val WORLD_FS = """
        #version 300 es
        precision highp float;
        in vec3 vWorld;
        in vec3 vNormal;
        in vec4 vColor;
        uniform highp int uMode;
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
        uniform vec4 uAloft;
        uniform float uCityHaze;
        uniform float uCloudMix;
        uniform vec4 uSpot;
        uniform vec3 uSpotDir;
        uniform int uWeather;
        uniform float uAlpine;
        uniform float uCanyon;
        uniform float uIslands;
        uniform vec3 uMirror;
        uniform sampler2D uCoast;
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
                    // na hranici dosahu stíny plynule zeslábnou, místo aby skončily ostrým kruhem
                    sun = mix(sun, 1.0, smoothstep(1200.0, 1550.0, dist));
                }
            }
            if (dist < uShadows.y) {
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

        // Pískovec s vodorovnými vrstvami, na plochách písek a prach. Vrstvy jsou jen mírně
        // zvlněné, takže na sebe navazují přes celý kaňon.
        vec3 sandstone(vec3 p, vec3 base, vec3 n, vec4 region, vec4 detail, vec4 fine, float dist) {
            float h = p.y + (region.g - 0.5) * 34.0 + (detail.r - 0.5) * 9.0;
            float thick = texture(uNoise, vec2(h * 0.0024, 0.31)).r;
            float mid = texture(uNoise, vec2(h * 0.0061, 0.77)).r;
            float thin = texture(uNoise, vec2(h * 0.031, 0.13)).g;
            vec3 stone = mix(vec3(0.50, 0.19, 0.10), vec3(0.84, 0.47, 0.27), smoothstep(0.32, 0.66, thick));
            stone = mix(stone, vec3(0.93, 0.74, 0.53), smoothstep(0.54, 0.64, mid) * 0.62);
            stone *= 0.83 + 0.36 * mix(thin, 0.5, smoothstep(900.0, 3200.0, dist));
            // stékající pouštní lak a svislé spáry
            vec2 wall = p.xz * 0.011;
            float height = p.y * 0.0011;
            float streak = mix(texture(uNoise, vec2(wall.x, height)).r,
                               texture(uNoise, vec2(wall.y, height)).r,
                               smoothstep(-0.2, 0.2, abs(n.x) - abs(n.z)));
            stone *= 0.80 + 0.36 * streak;
            vec3 ground = base * mix(vec3(0.88, 0.90, 0.94), vec3(1.13, 1.06, 0.98), region.r * 0.6 + detail.r * 0.4);
            // řídké trsy trávy a kamínky zblízka
            float tuft = smoothstep(0.60, 0.80, fine.r) * (1.0 - smoothstep(250.0, 1100.0, dist));
            ground *= 1.0 - tuft * vec3(0.15, 0.10, 0.17);
            float slope = clamp(1.0 - n.y + (detail.g - 0.5) * 0.12, 0.0, 1.0);
            // hliněný břeh řeky není skála
            return mix(ground, stone, smoothstep(0.10, 0.30, slope) * mix(0.2, 1.0, smoothstep(26.0, 62.0, p.y)));
        }

        // Střídání světlých luk, pastvin a kamenitých svahů v několika měřítkách.
        vec3 landscape(vec3 p, vec3 base, vec3 n, float dist) {
            vec2 uv = p.xz + p.y * vec2(0.36, 0.54);
            vec4 region = texture(uNoise, uv * 0.00058);
            vec4 detail = texture(uNoise, uv * 0.0045);
            vec4 fine = texture(uNoise, uv * 0.043);
            float meadow = region.r * 0.63 + detail.r * 0.25 + fine.r * 0.12;
            vec3 tint = mix(vec3(0.52, 0.79, 1.13), vec3(1.38, 1.14, 0.82), smoothstep(0.27, 0.72, meadow));
            if (uCanyon > 0.5) base = sandstone(p, base, n, region, detail, fine, dist);
            else if (uIslands > 0.5) {
                base *= mix(vec3(0.65, 0.78, 0.89), vec3(1.37, 1.18, 0.93), meadow);
                float grove = smoothstep(0.30, 0.72, detail.r + 0.25 * (fine.g - 0.5));
                base *= 0.84 + 0.33 * grove;
            } else base *= tint;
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
            if (p.y < 5.0) {
                // Břeh kopíruje průsečnici terénu s vodou v nule. Vlhký proužek u
                // hladiny přechází do štěrku a písku i na prudkém svahu kaňonu.
                float shore = p.y + (detail.g - 0.5) * 1.4 + (fine.r - 0.5) * 0.7;
                vec3 sand = mix(vec3(0.36, 0.27, 0.19), vec3(0.85, 0.73, 0.49), smoothstep(0.3, 1.8, shore));
                sand *= 0.80 + 0.22 * fine.r + 0.16 * fine.a;
                float wash = (1.0 - smoothstep(0.12, 0.52, p.y)) * smoothstep(0.32, 0.64, fine.r);
                if (uIslands > 0.5) {
                    sand = mix(vec3(0.76, 0.73, 0.57), vec3(1.05, 0.98, 0.82), smoothstep(0.2, 1.1, shore));
                    float surf = p.y + 0.26 * sin(1.8 * uTime + 10.0 * detail.g) + 0.42 * (fine.r - 0.5);
                    wash = 1.0 - smoothstep(0.25, 0.72, surf);
                    sand *= 0.90 + 0.20 * fine.r;
                }
                base = mix(mix(sand, vec3(0.81, 0.96, 0.98), wash), base, smoothstep(1.7, 3.8, shore));
            }
            vec2 outside = max(abs(p.xz) - uRunway.zw, vec2(0.0));
            float border = length(outside);
            if (border < 165.0 && abs(p.y - uRunwayY) < 1.0) {
                float stripe = smoothstep(-0.15, 0.15, sin(0.21 * p.z)) - 0.5;
                vec3 edge = mix(vec3(0.22, 0.41, 0.16), vec3(0.57, 0.66, 0.26), detail.r);
                if (uCanyon > 0.5) edge = mix(vec3(0.66, 0.46, 0.30), vec3(0.80, 0.59, 0.40), detail.r) * (0.91 + fine.r * 0.18);
                else edge *= 0.91 + 0.10 * stripe + fine.r * 0.18;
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
            // Šířka hrany roste se vzdáleností, aby se úzké čáry při rozjezdu netřepily.
            float aa = clamp(dist * 0.00072, 0.025, 0.55);
            float paint = 1.0 - smoothstep(0.45 - aa, 0.45 + aa, abs(x - halfW + 0.95));
            paint = max(paint, (1.0 - smoothstep(0.45 - aa, 0.45 + aa, x)) * step(fract(v / 50.0), 0.55) * step(120.0, depth));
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

        // Stejný Noise.hash(bx, bz, 7) jako ve World.placeBlock. Trávník a pěšiny
        // se objeví pod stromy v parku, na zastavěných parcelách zůstane dlažba.
        bool isPark(vec2 block) {
            highp uvec2 cell = uvec2(ivec2(block));
            highp uint h = cell.x * 0x27d4eb2du ^ cell.y * 0x165667b1u ^ 7u * 0x5bd1e995u;
            h = (h ^ (h >> 15)) * 0x2c1b3c6du;
            h = (h ^ (h >> 12)) * 0x297a2d39u;
            return ((h ^ (h >> 15)) >> 8) < 1174406u; // ceil(0.07 * 2^24)
        }

        vec3 cityColor(vec2 p, float dist, inout vec3 emis) {
            vec2 block = floor((p - uCity.xy) / uCityGrid.x);
            vec2 l = p - uCity.xy - block * uCityGrid.x;
            float road = uCityGrid.y;
            if (min(l.x, l.y) > road) {
                vec3 walk = vec3(0.60, 0.59, 0.56);
                vec2 offset = abs(l - 0.5 * (uCityGrid.x + road));
                float border = 0.5 * (uCityGrid.x - road) - max(offset.x, offset.y);
                vec2 center = block * uCityGrid.x + 0.5 * (uCityGrid.x + road);
                bool suburb = length(center) > uCityGrid.z - 20.0;
                bool park = !suburb && isPark(block);
                if (park || suburb) {
                    float path = park ? min(border, min(offset.x, offset.y)) : border;
                    vec2 lot = floor((l - road - 4.0) / 40.0) + block * 3.0;
                    vec3 grass = mix(vec3(0.21, 0.42, 0.19), vec3(0.43, 0.59, 0.25), park ? 0.30 : hash12(lot));
                    walk = mix(walk, grass, smoothstep(1.7, 2.7, path));
                }
                return min(l.x, l.y) <= road + 1.2 ? walk * 0.78 : walk;
            }
            vec3 asphalt = vec3(0.19, 0.22, 0.27);
            float fade = 1.0 - smoothstep(300.0, 1300.0, dist);
            float lineX = step(abs(l.x - road * 0.5), 0.22) * step(fract(p.y / 12.0), 0.5) * step(road, l.y);
            float lineZ = step(abs(l.y - road * 0.5), 0.22) * step(fract(p.x / 12.0), 0.5) * step(road, l.x);
            vec3 roadCol = mix(asphalt, vec3(0.92, 0.9, 0.78), max(lineX, lineZ) * fade);
            if (uNight > 0.5) {
                // pouliční lampy po obou stranách ulic
                bool horiz = l.y < road;
                float along = horiz ? p.x : p.y;
                float lat = horiz ? l.y : l.x;
                float da = abs(mod(along, 32.0) - 16.0);
                float dl = min(lat, road - lat);
                float avenue = step(0.5, 1.0 - mod(horiz ? block.y : block.x, 4.0));
                float glow = 1.0 - smoothstep(1.0, 17.0, length(vec2(da, dl)));
                float pools = mix(0.16 + 0.62 * glow, 0.42, smoothstep(740.0, 2150.0, dist));
                vec3 lamp = mix(vec3(0.55, 0.66, 0.88), vec3(1.0, 0.52, 0.19), avenue);
                float junction = step(l.x, road) * step(l.y, road);
                emis += lamp * (pools * (0.57 + 0.75 * avenue) + 0.19 * junction);
            }
            if (dist < 700.0) {
                vec2 along = l.x < road ? l.yx : l;
                float side = abs(along.y - road * 0.5);
                float crossing = min(abs(along.x - road - 4.0), abs(along.x - uCityGrid.x + 4.0));
                float paint = step(crossing, 1.65) * step(fract(side / 1.75), 0.52) * step(side, road * 0.46);
                paint = max(paint, step(abs(side - road * 0.425), 0.14) * step(road, along.x));
                roadCol = mix(roadCol, vec3(0.90, 0.89, 0.78), paint * (1.0 - smoothstep(240.0, 700.0, dist)));
            }
            return roadCol;
        }

        vec3 fieldColor(vec2 p, float dist, vec3 grass) {
            vec2 q = vec2(0.83 * p.x - 0.55 * p.y, 0.55 * p.x + 0.83 * p.y);
            vec2 size = vec2(170.0, 115.0);
            // Posun sousedních lánů proti sobě a rozdílný směr setí.
            q.x += floor(q.y / size.y) * 63.0;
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
            float across = fract(h * 6.0) > 0.5 ? q.x : q.y;
            float rows = 0.9 + 0.1 * sin(across * (h > 0.42 && h < 0.58 ? 1.7 : 0.9));
            float tracks = 1.0 - smoothstep(0.27, 0.66, abs(abs(mod(across, 23.0) - 11.5) - 1.10));
            c *= mix(1.0, rows - 0.15 * tracks, fade);
            vec2 e = min(f, 1.0 - f) * size;
            float edge = 1.0 - step(2.0, min(e.x, e.y));
            return mix(c, vec3(0.28, 0.40, 0.19), edge * 0.7);
        }

        vec3 towerWindows(vec3 base, vec3 p, vec3 n, vec3 view, float dist, inout vec3 emis) {
            if (abs(n.y) > 0.5) return base;
            bool curtain = vColor.a < 0.4;
            if (curtain) base = base * 0.5 + vec3(0.08, 0.13, 0.18);
            vec3 avg = mix(base, vec3(0.30, 0.38, 0.47), 0.32);
            // Výšku pater odvozuj od chodníku, semínko oken jen od polohy stěny.
            vec2 wall = abs(n.x) > abs(n.z) ? p.zx : p.xz;
            float seed = floor(wall.y * 0.25 + 0.5);
            float h = p.y - uCity.w;
            const float end = 1350.0;
            vec3 tint = WARM;
            vec3 glow = vec3(0.0);
            float occupancy = 0.0;
            if (uNight > 0.5) {
                // Skleněné kanceláře a teplejší byty. Na velkou vzdálenost přežije
                // barva budovy a velké skupiny podlaží, drobná okna plynule zmizí.
                float facade = hash12(vec2(seed, 15.0));
                float group = hash12(vec2(seed, floor(h / 14.4)));
                float cool = curtain ? 0.28 + 0.72 * facade : 0.56 * facade * facade;
                vec3 office = mix(vec3(0.23, 0.52, 1.0), vec3(0.37, 0.95, 1.0), group);
                tint = mix(vec3(1.0, 0.57, 0.24), office, cool);
                occupancy = 0.12 + 0.32 * group + 0.23 * fract(facade * 3.7);
                glow = tint * occupancy * (curtain ? 0.48 : 0.34);
                avg *= 0.62;
            }
            if (dist >= end) {
                emis += glow;
                return avg;
            }
            vec2 grid = vec2(wall.x / 3.2, h / 3.6);
            vec2 cell = floor(grid) + vec2(seed, 0.0);
            float r = hash12(cell);
            vec2 uv = fract(grid) - vec2(0.50, 0.56);
            vec2 edge = (curtain ? vec2(0.46, 0.42) : vec2(0.32, 0.26)) - abs(uv);
            float blur = clamp(dist * 0.00027, 0.01, 0.22);
            vec2 coverage = smoothstep(vec2(-blur), vec2(blur), edge);
            float win = coverage.x * coverage.y;
            vec3 glass;
            if (curtain) {
                vec3 ray = reflect(-view, n);
                float sheen = smoothstep(-0.24, 0.6, ray.y + 0.07 * sin(wall.x * 0.06));
                glass = mix(vec3(0.08, 0.17, 0.26), uSkyColor, 0.22 + 0.70 * sheen);
                glass += uLightColor * pow(max(dot(ray, uSunDir), 0.0), 60.0);
                glass *= 0.86 + r * 0.21;
                // Výlohy pod barevným nadpražím, jen v přízemí městských bloků.
                if (h < 3.8 && dist < 300.0 && uCity.z > 0.0 && p.z < uCity.y + uCity.z) {
                    float nearShop = 1.0 - smoothstep(115.0, 300.0, dist);
                    float band = 1.0 - smoothstep(0.26, 0.36, abs(h - 3.10));
                    float shop = fract(floor((grid.x + seed) * 0.25) * 0.382);
                    vec3 trim = mix(vec3(0.05, 0.52, 0.55), vec3(0.90, 0.34, 0.14), shop);
                    base = mix(base, trim, band * nearShop);
                    win *= 1.0 - nearShop * smoothstep(2.58, 2.77, h);
                    emis += trim * (0.44 * band * nearShop);
                }
            } else {
                glass = mix(vec3(0.15, 0.21, 0.29), uSkyColor, 0.35 * r + 0.30 * smoothstep(0.0, 180.0, h));
                if (dist < 500.0) {
                    // Střídání zapuštěných sekcí po 3–4 oknech, tmavé ostění a světlý parapet.
                    float detail = 1.0 - smoothstep(180.0, 500.0, dist);
                    float period = fract(seed * 0.5) < 0.5 ? 0.125 : 1.0 / 6.0;
                    float bay = abs(fract((grid.x + seed) * period) - 0.5);
                    float inset = 1.0 - smoothstep(0.225, 0.255, bay);
                    float reveal = 1.0 - smoothstep(0.01, 0.06 + blur, -min(edge.x, edge.y));
                    float sill = smoothstep(0.22, 0.30, -uv.y);
                    base *= 1.0 - detail * (inset * vec3(0.20, 0.14, 0.09) + reveal * (0.33 - 0.51 * sill));
                    glass *= 1.0 - detail * (0.12 * inset + 0.29 * smoothstep(0.06, 0.26, uv.y));
                }
            }
            vec3 detailed = mix(base, glass, win);
            float far = smoothstep(380.0, end, dist);
            if (uNight > 0.5) {
                // Jedna kancelář zabere několik sousedních oken. V jednotlivých
                // místnostech se liší jas, odraz stropu a výška stažené žaluzie.
                float room = hash12(vec2(floor(cell.x * 0.25), cell.y) + seed * 0.37);
                float lit = step(1.0 - occupancy, 0.70 * room + 0.30 * r);
                float spread = smoothstep(-0.4, 0.33, uv.y);
                float blind = 1.0 - 0.48 * smoothstep(0.19, 0.27, uv.y + 0.43 * room - 0.18);
                vec3 bulb = mix(tint, vec3(0.97, 0.91, 0.78), 0.42 * r);
                vec3 roomLight = bulb * (lit * (0.69 + 0.48 * r) * (0.79 + 0.42 * spread) * blind);
                emis += mix(win * (roomLight + tint * 0.049), glow, far);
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
            // Co vyčnívá nad obzor, bledne do modré oblohy za sebou – bílá stěna by vypadala jako ledovec.
            float up = clamp((vWorld.y - uCamPos.y) / max(dist, 1.0), 0.0, 1.0);
            float rise = up / (0.18 + 0.82 * up);
            float blue = max(uAloft.a * rise, uCityHaze * smoothstep(${HAZE_FROM}, ${HAZE_TO}, vWorld.y - uCity.w));
            vec3 mist = mix(uSkyColor, mix(uFogColor, uAloft.rgb, blue), haze);
            return mix(c, mist, mix(haze, smoothstep(uFog.x, uFog.y, dist), 0.6));
        }

        void main() {
            float dist = length(vWorld - uCamPos);
            if (uMode == 4) {
                fragColor = vec4(0.0, 0.0, 0.0, uTint.a * vColor.a);
                return;
            }
            if (uMode == ${MODE_EFFECT}) {
                // Rázový kužel. Obě vrstvy se přes šev obtáčí celým počtem period.
                float age = uTint.r;
                float along = vColor.g;
                vec2 cloud = texture(uNoise, vec2(vColor.r + age * 0.018, along * 0.35 - age * 0.31 + 0.27)).rg - 0.5;
                vec2 wisps = texture(uNoise, vec2(vColor.r * 3.0 - age * 0.028, along * 0.79 - age * 0.93 + 0.65)).rg - 0.5;
                float billow = dot(cloud, vec2(0.72, 0.19)) + dot(wisps, vec2(0.32, 0.13));
                float h = along - 0.355 * billow;
                float crest = smoothstep(0.42, 0.63, h);
                float tuft = smoothstep(-0.18, 0.21, billow + 0.3 * wisps.y);
                // U trupu zůstává řidší závoj. Na obou okrajích i z boku mizí do ztracena.
                vec3 n = normalize(vNormal);
                float facing = abs(dot(n, (vWorld - uCamPos) / max(dist, 0.001)));
                float veil = smoothstep(0.08, 0.47, along) * (1.0 - smoothstep(0.85, 1.0, along));
                float tail = 1.0 - smoothstep(0.60, 0.90, h);
                float opacity = uTint.a * veil * tail * smoothstep(0.01, 0.17, facing)
                    * mix(0.34, 1.0, crest) * (0.54 + 0.46 * tuft);
                float light = clamp(0.5 + 0.5 * dot(n, uSunDir), 0.0, 1.0);
                vec3 shade = uAmbSky * 0.79 + uLightColor * (0.18 + 0.28 * light);
                vec3 pearl = min(vec3(1.0), (uAmbSky * 0.86 + uLightColor * 0.73 + vec3(0.33))
                    * (1.0 - 0.38 * uNight * uNight));
                vec3 col = mix(shade, pearl, clamp(0.06 + 0.68 * crest + 0.24 * tuft + 0.50 * wisps.y, 0.0, 1.0));
                fragColor = vec4(applyFog(col, dist), opacity);
                return;
            }
            if (uMode == 7) {
                // zářící prvky misí – bez mlhy, aby byly vidět i zdálky
                fragColor = vec4(vColor.rgb * uTint.rgb, uTint.a);
                return;
            }
            if (uMode == 6) {
                // Průsvitná kresba trosek, stop a roztočených vrtulí.
                fragColor = vec4(applyFog(vColor.rgb * (1.0 - 0.6 * uNight), dist), vColor.a * uTint.a);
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
            if (uMode == ${MODE_CLOUD}) {
                // Měkké členění v oblačnosti. Jeden vzorek sdílené textury pro
                // více měřítek, promítnutý šikmo, aby fungoval i při pohledu zdola.
                vec2 uv = vWorld.xz + vec2(0.61, -0.85) * vWorld.y;
                vec3 mass = texture(uNoise, uv * 0.0027).rgb;
                float variation = dot(mass - vec3(0.5), vec3(0.42, 0.14, 0.08));
                vec3 n = normalize(vNormal);
                float scatter = smoothstep(-0.56, 0.91, dot(n, uSunDir) + variation);
                float rim = 1.0 - abs(dot(n, v));
                float light = 0.155 + scatter * (0.39 + 0.13 * rim * rim) + variation * 0.25;
                vec3 cloud = vColor.rgb * (uAmbSky * 0.93 + uLightColor * light);
                // V těsné blízkosti plášť z obou stran zanikne v barvě oparu.
                float fog = max(smoothstep(0.0, 0.64, uCloudMix), 1.0 - smoothstep(2.0, 23.0, dist));
                // Modrá barva oparu by na světlém pozadí vyřízla ostré skvrny.
                // Vzdálené okraje mizí dřív než osvětlené jádro. Průlet uvnitř zůstane plný.
                float range = dist / max($CLOUD_MIN_RANGE, uFog.y);
                float fade = smoothstep(0.20, $CLOUD_EDGE, range + 0.13 * rim * rim * smoothstep(0.20, 0.6, range));
                float haze = 0.32 * smoothstep(0.04, 0.77, range);
                fragColor = vec4(mix(cloud, uFogColor, max(fog, haze)), 1.0 - fade);
                return;
            }
            float sun = visibility(dist);
            if (uMode == 3) {
                vec2 p = vWorld.xz;
                // Dvě křížící se vlnění. Rychlé drobné vlnky blízko kamery zanikají
                // v mipmapách, takže v dálce nehází blikající odlesky.
                vec2 waves = texture(uNoise, p * vec2(0.002, 0.004) + uTime * vec2(0.005, -0.003)).rg;
                vec2 chop = texture(uNoise, p.yx * vec2(0.048, 0.015) + uTime * vec2(0.031, 0.01)).gr;
                float amp = 1.0 - smoothstep(170.0, 1400.0, dist);
                vec2 slope = 0.14 * (waves - 0.5) + 0.24 * (chop - 0.5);
                vec3 wn = normalize(vec3(slope.x * amp, 1.0, slope.y * amp));
                vec3 ray = reflect(-v, wn);
                float grazing = 1.0 - clamp(dot(wn, v), 0.0, 1.0);
                float fres = grazing * grazing * grazing;
                vec3 lake = mix(vec3(0.01, 0.26, 0.41), vec3(0.03, 0.61, 0.60), waves.r);
                if (uIslands > 0.5) {
                    float reef = texture(uNoise, p * 0.00055).g;
                    float shelf = smoothstep(0.26, 0.68, reef + 0.32 * (waves.g - 0.5));
                    lake = mix(vec3(0.0, 0.36, 0.59), vec3(0.06, 0.84, 0.77), shelf);
                    lake *= 0.84 + 0.28 * waves.r + 0.12 * chop.g;
                    lake *= uWeather == 3 ? 0.72 : 1.0;
                    fres *= 0.64;
                }
                vec3 deep = mix(lake, vec3(0.008, 0.03, 0.08), uNight);
                vec3 sky = mix(uSkyColor, uFogColor, 1.0 - smoothstep(-0.15, 0.38, ray.y));
                vec3 col = mix(deep, sky, 0.12 + 0.76 * fres);
                if (uIslands > 0.5) {
                    // Hladina i zrcadlená krajina používají stejnou projekci.
                    // Zlomy odrazu sledují krátké vlny, stejně jako odlesk slunce.
                    if (uMirror.z > 0.0) {
                        vec2 screen = gl_FragCoord.xy * uMirror.xy;
                        vec2 uv = screen + slope * vec2(0.064, 0.26) * (0.20 + 0.80 * amp);
                        vec4 coast = texture(uCoast, uv);
                        float weight = coast.a * uMirror.z * (0.09 + 0.56 * grazing * grazing);
                        col = mix(col, coast.rgb, weight);
                    }
                    float crest = smoothstep(0.55, 0.88, chop.y + 0.36 * (waves.x - 0.55));
                    col += amp * (0.058 * (chop.y - 0.50) + crest * 0.17) * uLightColor;
                }
                float shine = max(dot(ray, uSunDir), 0.0);
                float glint = pow(shine, 64.0);
                col += uLightColor * (glint * 0.48 + glint * glint * glint * 1.36);
                col *= 0.59 + sun * 0.41;
                if (uSpot.w > 0.0 && dist < 520.0) {
                    vec3 d = vWorld - uSpot.xyz;
                    float d2 = max(dot(d, d), 0.001);
                    float cone = dot(d * inversesqrt(d2), uSpotDir);
                    float beam = smoothstep(0.94, 0.986, cone) + 0.44 * smoothstep(0.988, 1.0, cone);
                    float ripple = 0.70 + 0.46 * chop.g + 0.26 * waves.r;
                    float strength = beam * ripple * uSpot.w * (1.0 - smoothstep(310.0, 520.0, dist));
                    col += vec3(0.047, 0.135, 0.148) * strength / (1.0 + 0.00024 * d2);
                }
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
                    // Vrstvený pískovec v bočním světle jinak odhaluje diagonály výškové sítě.
                    float facet = uCanyon > 0.5 ? 0.22 : 0.88;
                    n = normalize(mix(n, normalize(face), facet * (1.0 - smoothstep(0.75, 1.0, n.y))));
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
            } else if (uMode == 1 && vColor.a > 2.5 && dist < 240.0) {
                // Štěrkové lože, pražce a krajnice. S úhlem mizí i jemný rastr napříč kolejemi.
                float across = abs(vWorld.z - ${app.letadlo.game.AlpineRail.Z});
                float tie = vWorld.x * 1.24;
                float aa = clamp(fwidth(tie), 0.02, 0.5);
                float detail = 1.0 - smoothstep(0.13, 0.5, aa);
                float bars = 1.0 - smoothstep(0.16 - aa, 0.16 + aa, abs(fract(tie) - 0.5));
                float gravel = texture(uNoise, vWorld.xz * 0.31).b;
                float edge = smoothstep(1.7, 2.1, across);
                vec3 rock = base * (0.67 + 0.69 * gravel + edge * 0.28);
                vec3 ties = mix(rock, vec3(0.21, 0.16, 0.14), bars * detail * (1.0 - step(1.35, across)));
                base = mix(ties, base, smoothstep(85.0, 240.0, dist));
            } else if (uMode == 1 && vColor.a > 1.5 && dist < 650.0) {
                vec2 blocks = vec2(vWorld.x + vWorld.z, vWorld.y) * vec2(0.29, 0.7);
                blocks.x += 0.5 * mod(floor(blocks.y), 2.0);
                vec2 gap = abs(fract(blocks) - 0.5);
                float mortar = smoothstep(0.42, 0.5, max(gap.x, gap.y));
                float patina = texture(uNoise, vWorld.xy * 0.013).r - 0.5;
                float stone = 0.15 * (hash12(floor(blocks)) - 0.5) - 0.15 * mortar;
                base *= 1.0 + (stone * (1.0 - smoothstep(130.0, 350.0, dist)) + patina * 0.26)
                    * (1.0 - smoothstep(400.0, 650.0, dist));
            } else if (uMode == 1 && vColor.a < 0.6) {
                base = towerWindows(base, vWorld, n, v, dist, emis);
            } else if (uMode == 1 && vColor.a < 0.9) {
                base = houseWindows(base, vWorld, n, dist, emis);
            } else if (uMode == 1 && vColor.a < 0.97) {
                base = landscape(vWorld, base, n, dist); // skalní oblouk
            }

            float diff = max(dot(n, uSunDir), 0.0);
            float hemi = 0.5 + 0.5 * n.y;
            vec3 ambient = mix(uAmbGround, uAmbSky, hemi);
            if (uMode <= 1 && uWeather != 3) {
                float cloud = texture(uNoise, vWorld.xz * 0.00036 + vec2(0.13 + uTime * 0.0015, 0.32)).r;
                sun *= 1.0 - smoothstep(0.48, 0.78, cloud) * (uWeather == 2 ? 0.29 : 0.54);
            }
            vec3 lit = base * (ambient * (0.78 + sun * 0.22) + uLightColor * diff * sun);
            // Chladný svit na mírných svazích oddělí krajinu od siluet stromů a staveb.
            if (uWeather == 2 && uMode == ${MODE_TERRAIN}) lit += uSkyColor * (0.15 + 0.18 * n.y);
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
                if (vColor.a > 1.0) {
                    // Látka balónu prosvícená hořákem. Teplé barvy propustí nejvíc světla.
                    lit += (vColor.a - 1.0) * (base * vec3(1.70, 1.02, 0.47) + vec3(0.42, 0.10, 0.018));
                } else if (vColor.a < 0.96) {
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
                // Jen vlastní stroj se kreslí v souřadnicích vůči kameře. Chladný
                // okraj křídel a kabiny zvýrazní jejich náklon i proti tmavému lesu.
                if (uWeather == 2 && uWorldOffset != vec3(0.0)) {
                    float edge = fres * (0.24 + 0.40 * hemi + 0.36 * diff);
                    lit += base * 0.12 + vec3(0.16, 0.22, 0.28) * edge;
                }
                // V odlescích bílého laku ponechat kresbu hran i barevných pruhů.
                vec3 bright = max(vec3(0.0), lit - 0.78);
                lit = min(lit, vec3(0.78)) + 0.22 * bright / (0.22 + bright);
            }
            if (uSpot.w > 0.0) {
                // přistávací světlo letadla
                vec3 d = vWorld - uSpot.xyz;
                float dl = max(length(d), 0.001);
                float cone = smoothstep(0.93, 0.985, dot(d / dl, uSpotDir));
                float att = 1.0 / (1.0 + dl * dl * 0.00004);
                // Při visu osvítí světlomet střechu i bok člunu pod jiným úhlem.
                float exposure = uMode == 2 ? 0.17 + 0.29 * max(0.0, -dot(n, d / dl)) : 1.0;
                lit += base * vec3(1.0, 0.95, 0.85) * cone * att * uSpot.w * exposure;
            }
            fragColor = vec4(applyFog(lit + emis * uNight, dist), 1.0);
        }
    """.trimIndent()

    // Měkké částice (kouř, oheň, stopy, jiskry) – viz SoftBatch. Souřadnice jsou vůči kameře.
    val SOFT_VS = """
        #version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aShape;
        layout(location = 2) in vec4 aColor;
        uniform mat4 uViewProj;
        uniform vec3 uSunDir;
        out vec3 vPos;
        out vec3 vSun;
        out vec2 vUv;
        flat out float vKind;
        flat out float vSeed;
        out vec4 vColor;
        void main() {
            vPos = aPos;
            vUv = aShape.xy;
            vKind = floor(aShape.z);
            vSeed = fract(aShape.z);
            vColor = aColor;
            // slunce v osách čtverce: doprava, nahoru, ke kameře
            vec3 back = -normalize(aPos);
            vec3 right = normalize(vec3(back.z, 0.0, -back.x) + vec3(1e-5, 0.0, 0.0));
            vSun = vec3(dot(uSunDir, right), dot(uSunDir, cross(back, right)), dot(uSunDir, back));
            gl_Position = uViewProj * vec4(aPos, 1.0);
        }
    """.trimIndent()

    val SOFT_FS = """
        #version 300 es
        precision highp float;
        in vec3 vPos;
        in vec3 vSun;
        in vec2 vUv;
        flat in float vKind;
        flat in float vSeed;
        in vec4 vColor;
        uniform sampler2D uNoise;
        uniform vec3 uFogColor;
        uniform vec3 uSkyColor;
        uniform vec4 uAloft;
        uniform vec2 uFog;
        uniform vec3 uLightColor;
        uniform vec3 uAmbSky;
        uniform float uTime;
        uniform float uNear;
        out vec4 fragColor;

        // 0 sotva doutná … 1 bílý žár
        vec3 glowing(float h) {
            vec3 c = mix(vec3(0.38, 0.05, 0.01), vec3(1.0, 0.30, 0.04), smoothstep(0.05, 0.40, h));
            c = mix(c, vec3(1.0, 0.70, 0.18), smoothstep(0.34, 0.66, h));
            return mix(c, vec3(1.0, 0.96, 0.74), smoothstep(0.62, 0.98, h));
        }

        // Výstup má průhlednost už přinásobenou: kouř obraz zakrývá, záře se jen přičítá.
        void main() {
            float dist = length(vPos);
            float haze = smoothstep(0.0, uFog.y, dist);
            float fog = mix(haze, smoothstep(uFog.x, uFog.y, dist), 0.6);
            float r2 = dot(vUv, vUv);
            // stopa vedoucí těsně kolem kamery se rozplyne dřív, než ji rovně uřízne přední rovina obrazu
            float strength = vColor.a * smoothstep(uNear, uNear + 9.0, 1.0 / gl_FragCoord.w);
            if (vKind > 5.5) {
                float nearFlake = 1.0 - smoothstep(2.0, 10.0, dist);
                float soft = 1.0 - smoothstep(0.13 - nearFlake * 0.13, 0.96, r2);
                float a = vColor.a * soft * (1.0 - 0.72 * nearFlake) * smoothstep(0.9, 3.4, dist);
                fragColor = vec4(vColor.rgb * a, a);
                return;
            }
            if (vKind > 4.5) {
                vec2 churn = texture(uNoise, vec2(vUv.x * 0.16, vUv.y * 0.055) + uTime * vec2(0.028, 0.01)).rg;
                float crest = abs(vUv.x + (churn.x - 0.5) * 0.45);
                float froth = smoothstep(0.22, 0.8, churn.y + 0.35 - crest * 0.46);
                float a = vColor.a * (1.0 - smoothstep(0.04, 0.95, crest)) * (0.25 + 0.75 * froth);
                vec3 foam = vColor.rgb * (uAmbSky + uLightColor * 0.62);
                fragColor = vec4(mix(foam, uFogColor, fog) * a, a);
                return;
            }
            if (vKind > 3.5) {
                float a = max(0.0, 1.0 - r2);
                a *= a * strength * (1.0 - fog);
                if (a < 0.003) discard;
                fragColor = vec4(vColor.rgb * a, 0.0);
                return;
            }
            if (vKind > 2.5) {
                float a = (1.0 - vUv.x * vUv.x) * strength * (1.0 - fog);
                fragColor = vec4(vColor.rgb * a * 1.2, a * 0.25);
                return;
            }
            vec3 col;
            float a;
            if (vKind > 1.5) {
                vec4 n = texture(uNoise, vec2(vUv.y * 0.012, vUv.x * 0.10 + 0.3));
                float body = 1.0 - vUv.x * vUv.x - (n.r - 0.40) * 1.3;
                a = smoothstep(0.0, 0.8, body) * strength;
                col = vColor.rgb * (uAmbSky + uLightColor * (0.44 + 0.24 * vSun.y + 0.5 * (n.g - 0.5)));
            } else {
                if (r2 > 1.0) discard;
                vec2 q = vUv * 0.17 + vec2(vSeed * 7.31, vSeed * 3.77);
                if (vKind > 0.5) q.y -= uTime * 0.10;
                vec4 n = texture(uNoise, q);
                float fine = texture(uNoise, q * 2.9 + 0.37).r;
                float body = n.r * 0.68 + fine * 0.32;
                a = smoothstep(0.0, 0.62, 1.0 - r2 - (body - 0.34) * 1.5) * strength;
                if (a < 0.004) discard;
                // zaoblený povrch s hrbolky podle šumu
                vec3 nrm = normalize(vec3(vUv * 0.9 + (vec2(n.g, n.b) - 0.5) * 0.8, 0.25 + sqrt(1.0 - r2)));
                float lit = clamp(0.5 + 0.5 * dot(nrm, vSun), 0.0, 1.0);
                vec3 light = uAmbSky * (0.80 + 0.25 * vUv.y) + uLightColor * lit * lit * 1.05;
                if (vKind > 0.5) {
                    float h = vColor.r * (1.42 - 0.62 * r2) - (body - 0.34) * 1.5 * (1.0 - 0.45 * vColor.r);
                    vec3 soot = vec3(vColor.g) * vec3(1.06, 1.0, 0.95) * light;
                    float hot = smoothstep(0.02, 0.26, h);
                    col = mix(soot, glowing(clamp(h, 0.0, 1.0)) * 1.15, hot);
                    fog *= 1.0 - 0.5 * hot;
                    // čistý plamen (b = 1) na okrajích mizí, místo aby přešel v saze
                    a *= mix(1.0, hot, vColor.b);
                } else {
                    col = vColor.rgb * light;
                }
            }
            float up = max(vPos.y / max(dist, 1.0), 0.0);
            vec3 mist = mix(uFogColor, uAloft.rgb, uAloft.a * up / (0.18 + 0.82 * up));
            col = mix(col, mix(uSkyColor, mist, haze), fog);
            fragColor = vec4(col * a, a);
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
        uniform float uAlpine;
        uniform vec3 uCamPos;

        // Vysoká oblačnost vrstvená nad skutečnými prostorovými mraky.
        vec3 clouds(vec3 col, vec3 ray, float s, float h, float altitude) {
            if (h < 0.014 || uWeather == 2) return col;
            bool rain = uWeather == 3;
            float warm = uWeather == 1 ? 1.0 : 0.0;
            // Vůči zemi pluje pomalu po větru. Při stoupání nebo letu se pod ní mění výhled.
            vec2 uv = ray.xz * ((0.13 - 0.045 * altitude) / (0.10 + h));
            uv += uCamPos.xz * 0.000018 + vec2(0.06 + uTime * 0.00037, -0.003);
            vec4 puff = texture(uNoise, uv);
            vec4 edge = texture(uNoise, mat2(2.84, 2.26, -2.26, 2.84) * uv);
            float mass = 0.73 * puff.r + 0.19 * edge.r + 0.08 * edge.g;
            float cover = smoothstep(0.49, 0.56, mass);
            float side = texture(uNoise, uv + 0.014 * uSunDir.xz).r - puff.r;
            if (rain) {
                vec3 tint = mix(uZenith, uFogColor, clamp(1.3 - 1.7 * mass - side * 2.0, 0.0, 1.0));
                return mix(col, tint, 0.94 * smoothstep(0.014, 0.16, h));
            }
            float light = smoothstep(-0.33, 0.75, 0.32 - side * 3.8 - (mass - 0.6) * 2.6);
            vec3 cool = mix(vec3(0.44, 0.65, 0.90), vec3(0.48, 0.28, 0.53), warm);
            vec3 cream = mix(vec3(1.0, 0.99, 0.95), vec3(1.0, 0.68, 0.43), warm);
            vec3 tint = mix(cool, cream, light);
            tint += uSunColor * (0.54 * pow(s, 22.0) + 0.15 * (1.0 - smoothstep(0.53, 0.62, mass)));
            float opacity = cover * smoothstep(0.014, 0.16, h);
            opacity *= uClarity * (0.92 - 0.65 * smoothstep(0.98, 1.0, s));
            return mix(col, tint, opacity);
        }

        // Polární záře v horách. Směr po obzoru používáme jako souřadnice na kružnici,
        // takže závěs nemá šev a při naklopení kamery zůstává na místě.
        vec3 aurora(vec3 dir, float h) {
            if (uAlpine < 0.5 || h < 0.05 || h > 0.82) return vec3(0.0);
            vec2 az = normalize(dir.xz);
            vec2 drift = uTime * vec2(0.0025, -0.0016);
            vec2 arc = texture(uNoise, az * 0.29 + drift).rg - 0.5;
            vec2 ray = texture(uNoise, az * 1.7 - drift * 1.2).rg;
            float y = h - 0.22 - arc.x * 0.45 - arc.y * 0.14;
            float foot = smoothstep(-0.04, 0.028, y);
            float veil = foot * (1.0 - smoothstep(0.0, 0.29, y));
            vec3 color = mix(vec3(0.024, 0.48, 0.31), vec3(0.22, 0.06, 0.46), smoothstep(0.025, 0.18, y));
            float beams = 0.25 + 0.60 * ray.x + 0.40 * ray.y;
            return color * veil * beams * smoothstep(0.05, 0.21, h);
        }

        void main() {
            vec3 dir = normalize(vRay);
            float h = clamp(dir.y, 0.0, 1.0);
            float elevation = h / (0.18 + 0.82 * h);
            float altitude = smoothstep(450.0, 5000.0, uCamPos.y);
            vec3 col = mix(uFogColor, uZenith, elevation);
            float s = max(dot(dir, uSunDir), 0.0);
            if (uNight > 0.9) {
                vec3 cell = dir * 180.0;
                vec3 d = fract(cell) - 0.5;
                float star = smoothstep(0.974, 1.0, hash13(floor(cell))) * max(0.0, 1.0 - 4.0 * dot(d, d));
                col += uClarity * (aurora(dir, h) + vec3(0.86, 0.94, 1.0) * star * star * smoothstep(0.02, 0.2, h));
                col += uClarity * vec3(0.15, 0.22, 0.38) * pow(s, 70.0);
                if (s > 0.9993) {
                    // Jemně stínovaný povrch měsíce, bez hvězd prosvítajících kotoučem.
                    vec2 craters = textureLod(uNoise, dir.xy * 5.3, 0.0).rg;
                    float moon = 0.88 + 0.20 * craters.x + 0.08 * craters.y - (1.0 - s) * 240.0;
                    col = mix(col, uSunColor * moon, uClarity * smoothstep(0.99940, 0.99952, s));
                }
            } else if (uClarity > 0.0) {
                float sunset = (uHalo - 1.0) * 0.4;
                col *= 1.0 - altitude * elevation * uClarity * 0.23;
                col += uClarity * (vec3(0.0, 0.10, 0.10) * (1.0 - sunset) + vec3(0.27, 0.0, 0.0) * sunset)
                     * elevation * (1.0 - elevation) * 4.0;
                col += uClarity * uSunColor * (pow(s, 200.0) * 0.42 + pow(s, 9.0) * 0.21 * uHalo);
                col += uClarity * uSunColor * smoothstep(0.9988, 0.9990, s) * 2.1;
            }
            col = clouds(col, dir, s, h, altitude);
            col = mix(uFogColor, col, smoothstep(0.0, 0.038, h));
            fragColor = vec4(col, 1.0);
        }
    """.trimIndent()
}
