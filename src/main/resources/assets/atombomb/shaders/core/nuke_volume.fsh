#version 150

// Volumetric nuclear explosion, ray marched. All positions in metres relative to ground zero.

uniform sampler2D Sampler0;   // tileable 3D noise, 64^3 stored as 8x8 slices of 66x66
uniform sampler2D Sampler1;   // fluid simulation frames, 8x4 tiles of 98x162 (R smoke, G heat, B dust)
uniform sampler2D Sampler2;   // scene depth

uniform mat4 InvViewProj;     // clip space -> camera relative world space
uniform vec3 GroundZero;      // ground zero relative to the camera
uniform float Time;
uniform vec4 Cloud;           // top height, cap radius, animation frame, opacity
uniform vec4 Core;            // vortex core r, vortex core z, simulated cap base, cap heat
uniform vec4 Roll;            // roll rate, roll period, displayed cap base, roll phase (integrated on the CPU)
uniform vec3 Skirt;           // dust skirt radius, height, density
uniform vec4 Stem;            // stem radius, stem density, wind shift at the top, unused
uniform vec4 Fire;            // fireball centre height, radius, temperature, weight
uniform vec4 Shock;           // shock radius, condensation shell alpha, ground ring alpha, glow
uniform vec3 SunDir;
uniform vec3 SunColor;
uniform vec3 SkyColor;
uniform vec4 Quality;         // cloud steps, light steps, ground-dust steps, unused

in vec2 uv;
out vec4 fragColor;

const float WIND_REACH = 2100.0;

vec4 tnoise(vec3 p) {
    p = fract(p);
    float z = p.z * 64.0 - 0.5;
    float z0 = floor(z);
    float f = z - z0;
    z0 = mod(z0, 64.0);
    float z1 = mod(z0 + 1.0, 64.0);
    vec2 xy = p.xy * 64.0 + 1.0;
    vec2 a = vec2(mod(z0, 8.0), floor(z0 / 8.0)) * 66.0 + xy;
    vec2 b = vec2(mod(z1, 8.0), floor(z1 / 8.0)) * 66.0 + xy;
    return mix(textureLod(Sampler0, a / 528.0, 0.0), textureLod(Sampler0, b / 528.0, 0.0), f);
}

vec3 simFrame(float k, vec2 st) {
    vec2 px = vec2(mod(k, 8.0) * 98.0, floor(k / 8.0) * 162.0) + 1.0 + st * vec2(96.0, 160.0);
    return textureLod(Sampler1, px / vec2(784.0, 648.0), 0.0).rgb;
}

// rho and y normalised by cap radius / cloud height
vec3 sim(float rho, float y) {
    vec2 st = vec2(rho / 1.6, y / 1.12);
    if (st.x >= 1.0 || st.y >= 1.0 || st.y < 0.0) return vec3(0.0);
    float k0 = floor(Cloud.z);
    float k1 = min(k0 + 1.0, 31.0);
    return mix(simFrame(k0, st), simFrame(k1, st), Cloud.z - k0);
}

// remaps the displayed height to the simulated one (the displayed cap is flatter than the simulated one)
float simHeight(float h) {
    float gb = Roll.z;
    float sb = Core.z;
    if (gb <= 0.001) return h;
    return h < gb ? h * sb / gb : sb + (h - gb) * (1.0 - sb) / max(1.0 - gb, 0.001);
}

vec3 windShifted(vec3 p) {
    float h = clamp(p.y / Cloud.x, 0.0, 1.2);
    p.x -= Stem.z * h * h;
    return p;
}

// noise coordinates that rotate around the vortex ring, so the cap visibly rolls
vec3 rolled(vec3 p, float rho, float phase) {
    float R = Cloud.y;
    vec2 core = vec2(Core.x * R, Core.y * Cloud.x);
    vec2 m = vec2(rho, p.y) - core;
    float ang = (phase - 0.5) * Roll.x * Roll.y * exp(-dot(m, m) / (0.7 * R * R));
    float c = cos(ang), s = sin(ang);
    vec2 r = core + vec2(c * m.x - s * m.y, s * m.x + c * m.y);
    vec2 dir = rho > 0.001 ? p.xz / rho : vec2(1.0, 0.0);
    return vec3(dir.x * r.x, r.y, dir.y * r.x) / R;
}

// Extinction (1/m). temp = gas temperature, dusty = share of dirt (brown) in this sample.
float cloudDensity(vec3 p, int lod, out float temp, out float dusty) {
    temp = 0.0;
    dusty = 0.0;
    float H = Cloud.x;
    float R = Cloud.y;
    if (p.y < -26.0) return 0.0;      // the column reaches down into the 23 m crater
    p.y = max(p.y, 0.0);
    p = windShifted(p);

    // large billows deform the simulated shape so it is never a smooth solid of revolution
    vec4 big = tnoise(p / (R * 2.3) + vec3(0.13, -Time * 0.0021, 0.57));
    vec4 big2 = lod > 0 ? tnoise(p / (R * 1.05) + vec3(0.71, -Time * 0.0040, 0.29)) : vec4(0.5);
    vec3 warp = (vec3(big.a, big.r, big.g) - 0.5) * 0.30 + (vec3(big2.g, big2.a, big2.r) - 0.5) * 0.17;
    vec3 pw = p + warp * R * vec3(1.0, 0.85, 1.0);
    float rho = length(p.xz);
    vec3 s = sim(length(pw.xz) / R, simHeight(pw.y / H));

    float smoke = s.r;
    float dust = 0.0;

    // ---------------- dust stem
    float hN = p.y / H;
    float capBase = max(Roll.z, 0.12);
    float rs = Stem.x * (1.0 + 1.6 * exp(-p.y / (0.04 * H + 60.0)) + 0.9 * smoothstep(capBase * 0.6, capBase, hN));
    if (Stem.y > 0.0 && hN < capBase + 0.1 && rho < rs * 2.2) {
        vec3 q = vec3(p.x, (p.y - Time * 38.0) * 0.8, p.z) / (Stem.x * 3.0);
        vec4 n = tnoise(q);
        vec4 n2 = lod > 0 ? tnoise(q * 2.3 + vec3(0.37, -Time * 0.03, 0.11)) : vec4(0.5);
        float edge = rho + (n.g - 0.5) * rs * 1.1 + (n2.r - 0.5) * rs * 0.55;
        dust = (1.0 - smoothstep(rs * 0.55, rs * 1.1, edge)) * (1.0 - smoothstep(capBase - 0.02, capBase + 0.1, hN)) * Stem.y;
    }
    // ---------------- base surge: lumpy, irregular dust around ground zero
    if (Skirt.z > 0.0 && p.y < Skirt.y * 2.6 && rho < Skirt.x * 1.5) {
        vec4 m = tnoise(vec3(p.x, p.y * 1.5 - Time * 5.0, p.z) / (Skirt.y * 3.2 + 120.0));
        vec4 mm = lod > 0 ? tnoise(p / (Skirt.x * 0.9) + vec3(0.21, 0.5, 0.63)) : vec4(0.5);
        float radial = 1.0 - smoothstep(Skirt.x * 0.45, Skirt.x * 1.15, rho + (mm.a - 0.5) * Skirt.x * 0.9);
        float topH = Skirt.y * (0.25 + 1.9 * mm.r * m.g + 0.9 * exp(-rho / (Skirt.x * 0.3)));
        float vert = 1.0 - smoothstep(topH * 0.45, topH * 1.2, p.y);
        float lumps = smoothstep(0.30, 0.72, m.r * 0.55 + m.g * 0.45);
        float ring = 0.40 + 0.60 * smoothstep(Skirt.x * 0.15, Skirt.x * 0.65, rho);
        dust = max(dust, radial * vert * lumps * ring * Skirt.z);
    }

    // ---------------- cauliflower detail that rolls with the vortex ring
    float billow = 0.5;
    float fine = 0.5;
    if (lod > 1 && (smoke > 0.01 || dust > 0.01)) {
        float ph = Roll.w;
        float w = abs(2.0 * ph - 1.0);
        vec3 qa = rolled(p, rho, ph);
        vec3 qb = rolled(p, rho, fract(ph + 0.5));
        vec4 na = tnoise(qa * 1.55);
        vec4 nb = tnoise(qb * 1.55 + 0.43);
        vec4 n = mix(na, nb, w);
        vec4 nf = tnoise(mix(qa, qb, step(0.5, w)) * 5.3);
        billow = clamp(0.5 + (n.r * 0.45 + n.g * 0.55 - 0.5) * 1.35, 0.0, 1.0);
        fine = nf.b;
        float erode = (1.0 - billow) * 0.80 + (1.0 - fine) * 0.22 - 0.14;
        smoke = clamp((smoke - erode) / max(1.0 - erode, 0.2), 0.0, 1.0);
        smoke = smoothstep(0.02, 0.55, smoke);
        dust = clamp((dust - (1.0 - billow) * 0.30 - (1.0 - fine) * 0.12) * 1.3, 0.0, 1.0);
    } else {
        smoke = smoothstep(0.1, 0.8, smoke);
    }

    float patches = mix(1.0, smoothstep(0.34, 0.70, big2.r * 0.65 + billow * 0.35) * 1.6 + 0.1, smoothstep(0.5, 4.0, Time));
    temp = s.g * Core.w * patches;

    // ---------------- early fireball
    if (Fire.w > 0.001) {
        vec3 d = p - vec3(0.0, Fire.x, 0.0);
        float r = length(d);
        if (r < Fire.y * 1.7) {
            vec4 nf = tnoise(d / (Fire.y * 2.4) + vec3(0.0, -Time * 0.10, 0.31));
            vec4 ng = lod > 0 ? tnoise(d / (Fire.y * 0.95) + vec3(0.6, -Time * 0.22, 0.11)) : vec4(0.5);
            float grow = smoothstep(0.15, 1.6, Time);
            float rr = r + ((nf.g - 0.5) * 0.55 + (ng.g - 0.5) * 0.34) * Fire.y * grow;
            float ball = (1.0 - smoothstep(Fire.y * 0.90, Fire.y * 1.03, rr)) * Fire.w;
            if (ball > 0.0) {
                float soot = mix(1.0, smoothstep(0.32, 0.68, ng.r * 0.3 + nf.r * 0.7) * 1.05 + 0.38,
                                 smoothstep(0.4, 3.5, Time));
                temp = mix(temp, Fire.z * soot, clamp(ball * 1.5, 0.0, 1.0));
                smoke = max(smoke, ball);
            }
        }
    }

    float sigSmoke = smoke * 24.0 / (R + 60.0);
    float sigDust = dust * 6.5 / (Stem.x + 20.0);
    float sig = sigSmoke + sigDust;
    dusty = sig > 0.0 ? sigDust / sig : 0.0;
    return sig * Cloud.w;
}

vec3 emissionColor(float t) {
    vec3 c = vec3(0.50, 0.035, 0.0) * smoothstep(0.10, 0.34, t);
    c = mix(c, vec3(1.25, 0.24, 0.015), smoothstep(0.30, 0.58, t));
    c = mix(c, vec3(2.6, 1.15, 0.22), smoothstep(0.56, 0.92, t));
    c = mix(c, vec3(4.5, 3.9, 2.9), smoothstep(0.92, 1.40, t));
    return c;
}

vec3 shoulder(vec3 c) {
    vec3 over = max(c - 0.72, 0.0);
    return min(c, vec3(0.72)) + 0.28 * (1.0 - exp(-over / 0.55));
}

// ray against the infinite cylinder |xz| < rad and the slab y0 < y < y1
bool hitCylinder(vec3 ro, vec3 rd, float rad, float y0, float y1, out float t0, out float t1) {
    float a = dot(rd.xz, rd.xz);
    float b = dot(ro.xz, rd.xz);
    float c = dot(ro.xz, ro.xz) - rad * rad;
    t0 = 0.0;
    t1 = 1.0e9;
    if (a > 1.0e-8) {
        float h = b * b - a * c;
        if (h <= 0.0) return false;
        h = sqrt(h);
        t0 = max(t0, (-b - h) / a);
        t1 = min(t1, (-b + h) / a);
    } else if (c > 0.0) {
        return false;
    }
    if (abs(rd.y) > 1.0e-5) {
        float ta = (y0 - ro.y) / rd.y;
        float tb = (y1 - ro.y) / rd.y;
        t0 = max(t0, min(ta, tb));
        t1 = min(t1, max(ta, tb));
    } else if (ro.y < y0 || ro.y > y1) {
        return false;
    }
    return t1 > t0;
}

float ignoise(vec2 p) {
    return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

vec4 marchCloud(vec3 ro, vec3 rd, float maxDist, float jitter, out float firstHit) {
    firstHit = 1.0e9;
    float H = Cloud.x;
    float R = Cloud.y;
    float rad = R * 1.75 + Stem.z + max(Fire.y * 1.6 - R, 0.0) + 120.0;
    float top = max(H * 1.16, Fire.x + Fire.y * 1.5);
    float t0, t1;
    if (Cloud.w <= 0.001 || !hitCylinder(ro, rd, rad, -26.0, top, t0, t1)) return vec4(0.0);
    t1 = min(t1, maxDist);
    if (t1 <= t0) return vec4(0.0);

    float steps = Quality.x;
    float len = t1 - t0;
    float minDt = max(min(R * 0.022, len / (steps * 0.55)), 2.5);
    float maxDt = max(R * 0.075, len / steps);
    float cosSun = dot(rd, SunDir);
    float g = 0.42;
    float phase = mix(1.0, (1.0 - g * g) / pow(1.0 + g * g - 2.0 * g * cosSun, 1.5), 0.45);

    float t = t0 + minDt * jitter * 0.6;
    float trans = 1.0;
    vec3 col = vec3(0.0);
    float od = 0.0;
    int shaded = 0;
    for (int i = 0; i < 256; i++) {
        if (float(i) >= steps * 1.5 || t > t1 || trans < 0.025) break;
        float dt = clamp(t * 0.016, minDt, maxDt);
        vec3 p = ro + rd * t;
        float temp, dusty;
        float sig = cloudDensity(p, 1, temp, dusty);
        if (sig <= 0.0) {
            t += dt * 1.9;
            continue;
        }
        sig = cloudDensity(p, 2, temp, dusty);
        if (sig > 1.0e-6) {
            if (firstHit > 1.0e8) firstHit = t;
            sig *= mix(1.0, smoothstep(0.0, 140.0, t) * 0.8 + 0.2, dusty);
            float a = 1.0 - exp(-sig * dt);

            // self shadowing towards the sun (smooth, so every other sample is enough; skipped once nearly opaque)
            if (shaded == 0 || (shaded % 2 == 0 && trans > 0.10)) {
                od = 0.0;
                float ds = R * 0.030 + 6.0;
                float ls = ds * 0.7;
                for (int j = 0; j < 8; j++) {
                    if (float(j) >= Quality.y) break;
                    float tt, dd;
                    od += cloudDensity(p + SunDir * ls, 0, tt, dd) * ds;
                    ls += ds * 1.35;
                    ds *= 1.55;
                }
            }
            shaded++;
            float sunT = exp(-od * 0.45);
            float soft = exp(-od * 0.09);

            float hN = clamp(p.y / H, 0.0, 1.0);
            vec3 smokeCol = mix(vec3(0.30, 0.21, 0.16), vec3(0.78, 0.72, 0.67), smoothstep(8.0, 90.0, Time));
            float nox = smoothstep(3.0, 9.0, Time) * (1.0 - smoothstep(25.0, 110.0, Time));
            smokeCol = mix(smokeCol, vec3(0.66, 0.34, 0.19), nox * 0.6);
            smokeCol = mix(smokeCol, vec3(0.97, 0.95, 0.93), smoothstep(0.62, 0.98, hN) * smoothstep(45.0, 220.0, Time) * Stem.w);
            vec3 albedo = mix(smokeCol, vec3(0.70, 0.56, 0.41), dusty);

            float ao = mix(0.62, 1.0, soft);
            vec3 light = SunColor * (sunT * 0.82 + soft * 0.30) * phase
                       + SkyColor * (0.52 + 0.40 * hN) * ao;
            // glow of the fireball lighting nearby smoke and dust
            vec3 toFire = p - vec3(0.0, Fire.x, 0.0);
            float fd = dot(toFire, toFire) / (Fire.y * Fire.y * 2.2);
            light += emissionColor(min(Fire.z, 0.95)) * (0.16 / (1.0 + fd * fd));

            vec3 radiance = albedo * light * (1.0 - 0.55 * smoothstep(0.45, 0.95, temp)) + emissionColor(temp);
            // violet ionised-air fringe of the first seconds
            radiance += vec3(0.22, 0.14, 0.60) * exp(-Time / 3.5) * (1.0 - smoothstep(0.0, 0.0035, sig));

            col += trans * a * radiance;
            trans *= 1.0 - a;
        }
        t += dt;
    }
    return vec4(shoulder(col), 1.0 - trans);
}

// dust lifted from the ground exactly when the blast wave passes, settling afterwards
float wakeDensity(vec3 p) {
    float rho = length(p.xz);
    float age = Time - rho / 343.0;
    if (age <= 0.0 || rho > WIND_REACH) return 0.0;
    float reach = 1.0 - smoothstep(1350.0, 2050.0, rho);
    float h = mix(9.0, 34.0, smoothstep(0.0, 9.0, age)) * (1.0 - 0.45 * rho / WIND_REACH);
    float wall = exp(-pow((age - 0.40) / 0.42, 2.0));
    h *= 1.0 + 1.3 * wall;
    if (p.y > h * 3.2 || p.y < -25.0) return 0.0;
    // two rotated, differently sized noise fields so the tiling never lines up
    vec2 pr = vec2(0.80 * p.x - 0.60 * p.z, 0.60 * p.x + 0.80 * p.z);
    vec4 n = tnoise(vec3(p.x, p.y * 4.0 - Time * 9.0, p.z) / 530.0);
    vec4 m = tnoise(vec3(pr.x, p.y * 1.6 - Time * 3.0, pr.y) / 171.0 + 0.5);
    float amp = smoothstep(0.0, 0.18, age) * (0.62 * exp(-age / 22.0) + 1.35 * wall) * reach;
    float shape = smoothstep(0.30, 0.80, n.r * 0.40 + m.r * 0.35 + m.g * 0.25);
    float billowTop = h * (0.45 + 1.7 * m.a);
    return amp * shape * (1.0 - smoothstep(billowTop * 0.45, billowTop * 1.25, max(p.y, 0.0))) * 0.052;
}

vec4 marchWake(vec3 ro, vec3 rd, float maxDist, float jitter, out float firstHit) {
    firstHit = 1.0e9;
    float steps = Quality.z;
    float rad = min(Shock.x, WIND_REACH);
    float t0, t1;
    if (Time > 110.0 || !hitCylinder(ro, rd, rad, -25.0, 190.0, t0, t1)) return vec4(0.0);
    t1 = min(t1, maxDist);
    if (t1 <= t0) return vec4(0.0);
    float base = max((t1 - t0) / steps, 3.0);
    float t = t0 + base * jitter * 0.45;
    float trans = 1.0;
    vec3 col = vec3(0.0);
    vec3 albedo = vec3(0.60, 0.50, 0.37);
    for (int i = 0; i < 96; i++) {
        if (float(i) >= steps * 1.5 || t > t1 || trans < 0.03) break;
        float dt = clamp(t * 0.05, min(4.0, base), base * 1.25);
        vec3 p = ro + rd * t;
        float sig = wakeDensity(p);
        if (sig > 1.0e-5) {
            if (firstHit > 1.0e8) firstHit = t;
            float a = 1.0 - exp(-sig * dt);
            float od = (wakeDensity(p + SunDir * 14.0) + wakeDensity(p + SunDir * 45.0) * 1.6) * 24.0;
            vec3 light = SunColor * exp(-od) * 0.85 + SkyColor * 0.55;
            vec3 toFire = p - vec3(0.0, Fire.x, 0.0);
            float fl = Shock.w * 0.30 / (1.0 + dot(toFire, toFire) / (Fire.y * Fire.y * 12.0 + 4.0e4));
            light += vec3(1.0, 0.55, 0.22) * fl;
            col += trans * a * albedo * light;
            trans *= 1.0 - a;
        }
        t += dt;
    }
    return vec4(shoulder(col), 1.0 - trans);
}

// thin condensation (Wilson) dome riding on the shock front
vec4 shell(vec3 p, vec3 rd) {
    float Rs = Shock.x;
    float mu = max(abs(dot(rd, p / Rs)), 0.035);
    vec4 n = tnoise(p / (Rs * 0.55 + 90.0) + vec3(0.0, Time * 0.05, 0.0));
    float band = 0.45 + 0.9 * smoothstep(0.30, 0.72, n.g * 0.5 + n.a * 0.5);
    float foot = 1.0 + 1.6 * exp(-p.y / 45.0);
    float a = (1.0 - exp(-0.034 / mu * band * foot)) * Shock.y;
    vec3 c = shoulder(SkyColor * 0.75 + SunColor * 0.55 + vec3(1.0, 0.6, 0.3) * Shock.w * 0.18);
    return vec4(c * a, a);
}

void main() {
    vec2 ndc = uv * 2.0 - 1.0;
    vec4 far = InvViewProj * vec4(ndc, 1.0, 1.0);
    vec3 rd = normalize(far.xyz / far.w);
    vec3 ro = -GroundZero;

    // fetch exactly one depth texel (the volume buffer is smaller than the screen) and unproject that texel
    ivec2 dsize = textureSize(Sampler2, 0);
    ivec2 dtex = clamp(ivec2(uv * vec2(dsize) + 0.25), ivec2(0), dsize - 1);
    float depth = texelFetch(Sampler2, dtex, 0).r;
    vec2 dndc = (vec2(dtex) + 0.5) / vec2(dsize) * 2.0 - 1.0;
    vec4 hp = InvViewProj * vec4(dndc, depth * 2.0 - 1.0, 1.0);
    vec3 rel = hp.xyz / hp.w;
    float relLen = length(rel);
    float sceneDist = depth >= 0.999999 ? 1.0e9 : relLen;
    // surface point and its screen space normal (must run for every pixel)
    vec3 P = ro + rel * min(1.0, 60000.0 / max(relLen, 1.0e-3));
    vec3 nrm = normalize(cross(dFdx(P), dFdy(P)) + vec3(0.0, 1.0e-6, 0.0));
    if (dot(nrm, rd) > 0.0) nrm = -nrm;

    float jitter = ignoise(gl_FragCoord.xy);
    float hitCloud, hitWake;
    vec4 cloud = marchCloud(ro, rd, sceneDist, jitter, hitCloud);
    vec4 wake = marchWake(ro, rd, sceneDist, jitter, hitWake);
    vec4 acc = hitWake < hitCloud ? wake + cloud * (1.0 - wake.a) : cloud + wake * (1.0 - cloud.a);

    // condensation dome: nearer side in front of the cloud, farther side behind it
    if (Shock.y > 0.002 && Shock.x > 5.0) {
        float b = dot(ro, rd);
        float c = dot(ro, ro) - Shock.x * Shock.x;
        float h = b * b - c;
        if (h > 0.0) {
            h = sqrt(h);
            float ta = -b - h;
            float tb = -b + h;
            vec4 back = vec4(0.0);
            if (tb > 0.0 && tb < sceneDist && (ro + rd * tb).y > 0.0) back = shell(ro + rd * tb, rd);
            acc = acc + back * (1.0 - acc.a);
            if (ta > 0.0 && ta < sceneDist && (ro + rd * ta).y > 0.0) {
                vec4 front = shell(ro + rd * ta, rd);
                acc = front + acc * (1.0 - front.a);
            }
        }
    }

    // light of the fireball on the landscape and the shock front sweeping over it
    vec3 extra = vec3(0.0);
    if (sceneDist < 5.0e4) {
        if (Shock.w > 0.015) {
            vec3 L = vec3(0.0, Fire.x, 0.0) - P;
            float dl = length(L);
            float diff = max(dot(nrm, L / dl), 0.0) * 0.6 + 0.4;
            float x = dl / (Fire.y * 3.2 + 220.0);
            extra += vec3(1.0, 0.60, 0.30) * Shock.w * 0.42 * diff / (1.0 + x * x);
        }
        float ring = exp(-pow((length(P.xz) - Shock.x) / (7.0 + Shock.x * 0.006), 2.0));
        extra += vec3(0.34, 0.30, 0.24) * ring * Shock.z * step(0.02, Time);
    }

    // bloom around the fireball
    if (Shock.w > 0.015) {
        vec3 fc = vec3(0.0, Fire.x, 0.0);
        float tc = max(dot(fc - ro, rd), 0.0);
        float bd = length(ro + rd * tc - fc);
        float vis = tc < sceneDist + Fire.y ? 1.0 : 0.2;
        extra += vec3(1.0, 0.62, 0.30) * exp(-bd / (Fire.y * 1.25)) * Shock.w * 0.17 * vis;
    }

    acc.rgb += extra * (1.0 - acc.a * 0.6);
    fragColor = vec4(acc.rgb, clamp(acc.a, 0.0, 1.0));
}
