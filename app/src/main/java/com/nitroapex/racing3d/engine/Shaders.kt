package com.nitroapex.racing3d.engine

import android.opengl.GLES30

/**
 * GLSL ES 3.00 (#version 300 es) shader sources and compiler helper.
 * Shader string constants are pure-Kotlin so JVM tests can validate headers,
 * precision qualifiers, attribute bindings, and balanced braces without GL.
 */
object Shaders {

    data class ShaderSource(
        val name: String,
        val vertex: String,
        val fragment: String
    )

    val CAR_PBR = ShaderSource(
        name = "CAR_PBR",
        vertex = """
#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aTexCoord;
layout(location = 3) in vec4 aColor;
layout(location = 4) in vec2 aMatParam;

uniform mat4 uMvp;
uniform mat4 uModel;

out vec3 vWorldPos;
out vec3 vNormal;
out vec2 vTexCoord;
out vec4 vColor;
out vec2 vMatParam;
out vec3 vLocalPos;

void main() {
    vec4 wp = uModel * vec4(aPos, 1.0);
    vWorldPos = wp.xyz;
    vNormal = normalize(mat3(uModel) * aNormal);
    vTexCoord = aTexCoord;
    vColor = aColor;
    vMatParam = aMatParam;
    vLocalPos = aPos;
    gl_Position = uMvp * vec4(aPos, 1.0);
}
""".trimStart(),
        fragment = """
#version 300 es
precision highp float;

in vec3 vWorldPos;
in vec3 vNormal;
in vec2 vTexCoord;
in vec4 vColor;
in vec2 vMatParam;
in vec3 vLocalPos;

uniform vec3 uViewPos;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform vec3 uSkyZenith;
uniform vec3 uSkyHorizon;
uniform vec3 uAccentNeon;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform vec3 uPaintColor;
uniform vec3 uUnderglowColor;
uniform vec3 uHeadlightColor;
uniform float uPaintFinish;
uniform float uBrakeIntensity;
uniform float uNitroGlow;
uniform float uGhostAlpha;
uniform float uIsShowroom;
uniform float uSweepTime;
uniform float uIsMirrored;

out vec4 fragColor;

const float PI = 3.14159265;

float D_GGX(float NdotH, float roughness) {
    float a = roughness * roughness;
    float a2 = a * a;
    float d = (NdotH * NdotH) * (a2 - 1.0) + 1.0;
    return a2 / max(PI * d * d, 0.0001);
}

float G_SchlickGGX(float NdotV, float roughness) {
    float r = roughness + 1.0;
    float k = (r * r) * 0.125;
    return NdotV / max(NdotV * (1.0 - k) + k, 0.0001);
}

float G_Smith(float NdotV, float NdotL, float roughness) {
    return G_SchlickGGX(NdotV, roughness) * G_SchlickGGX(NdotL, roughness);
}

vec3 F_Schlick(float cosTheta, vec3 F0) {
    return F0 + (1.0 - F0) * pow(clamp(1.0 - cosTheta, 0.0001, 1.0), 5.0);
}

vec3 evalEnvReflection(vec3 R, float roughness) {
    float upMix = clamp(R.y * 0.5 + 0.5, 0.0, 1.0);
    vec3 skyEnv = mix(uSkyHorizon, uSkyZenith, smoothstep(0.45, 0.95, upMix));
    vec3 groundEnv = mix(vec3(0.03, 0.035, 0.05), uAccentNeon * 0.25, smoothstep(0.0, 0.18, -R.y));
    vec3 env = R.y >= 0.0 ? skyEnv : groundEnv;

    // Crisp horizon neon reflection band
    float horizonBand = exp(-abs(R.y) * 14.0);
    env += mix(uSkyHorizon, uAccentNeon, 0.45) * horizonBand * (0.65 - roughness * 0.4);

    // Sun specular lobe in reflection
    float sunAlign = max(dot(R, normalize(uSunDir)), 0.0001);
    env += uSunColor * pow(sunAlign, mix(96.0, 8.0, roughness)) * 1.35;

    // Sweeping studio softbox & rim lights in Showroom
    if (uIsShowroom > 0.5) {
        vec3 keyDir = normalize(vec3(cos(uSweepTime * 0.45), 0.72, sin(uSweepTime * 0.45)));
        vec3 rimDir = normalize(vec3(-cos(uSweepTime * 0.45), 0.35, -sin(uSweepTime * 0.45)));
        float softBox1 = smoothstep(0.76, 0.98, dot(R, keyDir));
        float softBox2 = smoothstep(0.80, 0.99, dot(R, normalize(vec3(0.0, 0.96, 0.28))));
        float rimStrip = smoothstep(0.82, 0.99, dot(R, rimDir));
        env += vec3(0.95, 0.98, 1.05) * (softBox1 * 0.95 + softBox2 * 1.15);
        env += uAccentNeon * rimStrip * 0.85;
    }
    return env;
}

void main() {
    vec3 N = normalize(vNormal);
    vec3 V = normalize(uViewPos - vWorldPos);
    vec3 L = normalize(uSunDir);
    vec3 H = normalize(V + L);

    float NdotV = max(dot(N, V), 0.001);
    float NdotL = max(dot(N, L), 0.0);
    float NdotH = max(dot(N, H), 0.0001);
    float HdotV = max(dot(H, V), 0.0);
    float fresnel = pow(clamp(1.0 - NdotV, 0.0001, 1.0), 3.6);

    float matVal = clamp(vMatParam.x, 0.03, 0.99);
    float roughness = clamp(matVal, 0.04, 0.96);
    float metallic = 1.0 - smoothstep(0.18, 0.55, matVal);

    bool isPaint = vColor.a < 0.75;
    vec3 albedo = isPaint ? (uPaintColor * vColor.rgb) : vColor.rgb;
    float clearcoat = isPaint ? 1.0 : (matVal < 0.12 ? 0.85 : 0.0);
    if (isPaint) {
        if (uPaintFinish > 1.5) {
            vec3 shiftCol = vec3(uPaintColor.b, uPaintColor.r, uPaintColor.g) * 1.15;
            albedo = mix(uPaintColor, shiftCol, fresnel * 0.85) * vColor.rgb;
            metallic = 0.88;
            roughness = 0.11;
            clearcoat = 1.2;
        } else if (uPaintFinish > 0.5) {
            metallic = 0.96;
            roughness = 0.08;
            clearcoat = 1.25;
        } else {
            metallic = 0.78;
            roughness = 0.17;
        }
    }

    vec3 F0 = mix(vec3(0.04), albedo, metallic);
    float D = D_GGX(NdotH, roughness);
    float G = G_Smith(NdotV, NdotL, roughness);
    vec3 F = F_Schlick(HdotV, F0);

    vec3 spec = (D * G * F) / max(4.0 * NdotV * NdotL, 0.001);
    vec3 kD = (vec3(1.0) - F) * (1.0 - metallic);
    vec3 direct = (kD * albedo / PI + spec) * uSunColor * NdotL * 1.55;

    // Clearcoat microfacet lobe
    if (clearcoat > 0.01) {
        float Dc = D_GGX(NdotH, 0.06);
        float Gc = G_Smith(NdotV, NdotL, 0.06);
        vec3 Fc = F_Schlick(HdotV, vec3(0.04));
        vec3 coatSpec = (Dc * Gc * Fc) / max(4.0 * NdotV * NdotL, 0.001);
        direct += coatSpec * uSunColor * NdotL * clearcoat * 1.15;
    }

    // Secondary fill light opposite sun for crisp sculpture readability
    vec3 fillDir = normalize(vec3(-L.x, 0.52, -L.z));
    float fillDiff = max(dot(N, fillDir), 0.0);
    direct += albedo * (1.0 - metallic * 0.6) * mix(uSkyHorizon, uAccentNeon, 0.25) * fillDiff * 0.38;

    // Analytical IBL reflection
    vec3 R = reflect(-V, N);
    vec3 envColor = evalEnvReflection(R, roughness);
    vec3 envF = F_Schlick(NdotV, F0);
    vec3 ambientDiffuse = albedo * mix(uSkyHorizon * 0.32, uSkyZenith * 0.45, N.y * 0.5 + 0.5) * (1.0 - metallic);
    vec3 ambientSpec = envColor * envF * (1.0 - roughness * 0.55);

    if (clearcoat > 0.01) {
        vec3 coatEnv = evalEnvReflection(R, 0.05);
        vec3 coatF = F_Schlick(NdotV, vec3(0.04));
        ambientSpec += coatEnv * coatF * clearcoat * 0.92;
    }

    // Rim Fresnel glow + underbody neon bounce
    vec3 rimGlow = mix(uAccentNeon, uSkyHorizon, 0.35) * fresnel * (isPaint ? 0.55 : 0.22);
    float downBounce = (1.0 - smoothstep(-0.35, 0.35, N.y)) * (1.0 - smoothstep(0.05, 0.55, abs(vLocalPos.y)));
    vec3 underBounce = uUnderglowColor * downBounce * 0.38;

    // Emissive lights (headlights, DRLs, dynamic brake taillights, calipers, custom neon wheels/diffusers)
    float emissive = vMatParam.y;
    vec3 emissiveColor = vec3(0.0);
    if (emissive > 0.02) {
        vec3 emissiveBase = isPaint ? albedo : vColor.rgb;
        bool isTaillight = !isPaint && vColor.r > 0.65 && vColor.g < 0.30 && vColor.b < 0.30;
        bool isHeadlight = !isPaint && vColor.r > 0.90 && vColor.g > 0.90 && vColor.b > 0.90;
        bool isNeonAccent = !isPaint && vColor.r < 0.05 && vColor.g > 0.95 && vColor.b > 0.95;
        if (isHeadlight) {
            emissiveBase = uHeadlightColor;
        } else if (isNeonAccent) {
            emissiveBase = uUnderglowColor;
        }
        float mult = emissive;
        if (isTaillight) {
            mult *= (0.85 + uBrakeIntensity * 3.4);
        }
        emissiveColor = emissiveBase * mult;
    }

    // Subtle exhaust heat / nitro bounce at rear (+Z)
    if (uNitroGlow > 0.01 && vLocalPos.z > 1.2) {
        float rearFactor = smoothstep(1.2, 2.3, vLocalPos.z);
        emissiveColor += mix(vec3(0.0, 0.85, 1.0), vec3(0.88, 0.1, 1.0), clamp(uNitroGlow - 1.0, 0.0, 1.0)) * rearFactor * uNitroGlow * 0.45;
    }

    vec3 color = ambientDiffuse + ambientSpec + direct + rimGlow + underBounce + emissiveColor;

    if (uIsMirrored > 0.5) {
        float fade = 1.0 - smoothstep(0.0, 1.6, vLocalPos.y);
        color *= 0.42 * fade;
    }

    // Distance fog (suppressed in showroom)
    if (uIsShowroom < 0.5 && uFogDensity > 0.00001) {
        float dist = length(uViewPos - vWorldPos);
        float fogAmt = 1.0 - exp(-pow(dist * uFogDensity, 2.0));
        color = mix(color, uFogColor, clamp(fogAmt, 0.0, 0.92));
    }

    // Holographic ghost override
    float outAlpha = 1.0;
    if (uGhostAlpha < 0.99) {
        vec3 ghostCol = mix(vec3(0.0, 0.92, 1.0), vec3(0.65, 0.98, 1.0), fresnel);
        color = mix(color * 0.4, ghostCol * 1.4, 0.65 + fresnel * 0.35);
        outAlpha = uGhostAlpha * (0.45 + 0.55 * fresnel);
    }

    fragColor = vec4(clamp(color, 0.0, 3.0), outAlpha);
}
""".trimStart()
    )

    val TRACK_PBR = ShaderSource(
        name = "TRACK_PBR",
        vertex = """
#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aTexCoord;
layout(location = 3) in vec4 aColor;
layout(location = 4) in vec2 aMatParam;

uniform mat4 uMvp;
uniform mat4 uModel;

out vec3 vWorldPos;
out vec3 vNormal;
out vec2 vTexCoord;
out vec4 vColor;
out vec2 vMatParam;

void main() {
    vec4 wp = uModel * vec4(aPos, 1.0);
    vWorldPos = wp.xyz;
    vNormal = normalize(mat3(uModel) * aNormal);
    vTexCoord = aTexCoord;
    vColor = aColor;
    vMatParam = aMatParam;
    gl_Position = uMvp * vec4(aPos, 1.0);
}
""".trimStart(),
        fragment = """
#version 300 es
precision highp float;

in vec3 vWorldPos;
in vec3 vNormal;
in vec2 vTexCoord;
in vec4 vColor;
in vec2 vMatParam;

uniform vec3 uViewPos;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform vec3 uSkyZenith;
uniform vec3 uSkyHorizon;
uniform vec3 uAccentNeon;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform float uWetness;
uniform float uTime;
uniform vec3 uPlayerPos;
uniform vec3 uPlayerForward;
uniform float uHeadlightStrength;
uniform vec3 uCarShadowPos[6];
uniform float uCarShadowHeight[6];
uniform float uIsShowroomFloor;
uniform vec3 uUnderglowColor;
uniform vec3 uHeadlightColor;

out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float valueNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float headlightBeam(vec3 worldPos, vec3 origin, vec3 fwd) {
    vec3 delta = worldPos - origin;
    float along = dot(delta, fwd);
    if (along < 0.4 || along > 62.0) return 0.0;
    vec3 right = normalize(cross(fwd, vec3(0.0, 1.0, 0.0)));
    float lat = dot(delta, right);
    float coneWidth = 1.1 + along * 0.22;
    float lateralFalloff = exp(-pow(lat / coneWidth, 2.0) * 2.1);
    float distFalloff = smoothstep(0.4, 3.0, along) * exp(-along * 0.038);
    return lateralFalloff * distFalloff;
}

void main() {
    vec3 N = normalize(vNormal);
    vec3 V = normalize(uViewPos - vWorldPos);
    vec3 L = normalize(uSunDir);
    vec3 H = normalize(V + L);

    vec3 albedo = vColor.rgb;
    float roughness = clamp(vMatParam.x, 0.05, 0.98);
    float emissive = vMatParam.y;
    float metallic = 1.0 - smoothstep(0.20, 0.55, roughness);

    // Showroom studio turntable floor
    if (uIsShowroomFloor > 0.5) {
        float r = length(vWorldPos.xz);
        float ring1 = 1.0 - smoothstep(0.0, 0.08, abs(r - 3.05));
        float ring2 = 1.0 - smoothstep(0.0, 0.06, abs(r - 4.45));
        float gridX = 1.0 - smoothstep(0.0, 0.04, abs(fract(vWorldPos.x * 0.25) - 0.5));
        float gridZ = 1.0 - smoothstep(0.0, 0.04, abs(fract(vWorldPos.z * 0.25) - 0.5));
        float micro = valueNoise(vWorldPos.xz * 24.0) * 0.04;
        vec3 floorBase = vec3(0.035, 0.042, 0.062) + vec3(micro);
        floorBase += uUnderglowColor * (exp(-r * 0.72) * 0.36 + ring1 * 0.85);
        floorBase += uAccentNeon * (ring2 * 0.55 + (gridX + gridZ) * 0.04 * exp(-r * 0.14));

        vec3 R = reflect(-V, N);
        float spec = pow(max(dot(N, H), 0.0001), 64.0) * 0.45;
        float rimEnv = exp(-abs(R.y) * 10.0);
        vec3 col = floorBase + mix(uSkyHorizon, uAccentNeon, 0.4) * rimEnv * 0.18 + uSunColor * spec;
        float radialFade = 1.0 - smoothstep(4.0, 26.0, r);
        col = mix(vec3(0.018, 0.022, 0.035), col, radialFade);
        fragColor = vec4(col, 0.84);
        return;
    }

    // Asphalt micro-grain, lane markings, and wet puddles (tagged by alpha ~0.92)
    bool isAsphalt = abs(vColor.a - 0.92) < 0.03;
    float puddle = 0.0;
    if (isAsphalt) {
        float grain = valueNoise(vWorldPos.xz * 18.0) * 0.14 + valueNoise(vWorldPos.xz * 4.5) * 0.08;
        albedo *= (0.86 + grain);

        // Racing groove subtle tire darkening around lanes
        float u = vTexCoord.x;
        float v = vTexCoord.y;
        float groove = exp(-pow((u - 0.33) * 8.0, 2.0)) + exp(-pow((u - 0.67) * 8.0, 2.0));
        albedo *= (1.0 - groove * 0.16);

        // Crisp road edge lines + center dashed lane lines
        float edgeLine = (1.0 - smoothstep(0.005, 0.016, abs(u - 0.08))) + (1.0 - smoothstep(0.005, 0.016, abs(u - 0.92)));
        float dashMask = step(0.45, fract(v * 0.065));
        float laneLine = ((1.0 - smoothstep(0.003, 0.010, abs(u - 0.34))) + (1.0 - smoothstep(0.003, 0.010, abs(u - 0.66)))) * dashMask;
        float centerLine = (1.0 - smoothstep(0.004, 0.012, abs(u - 0.50))) * step(0.55, fract(v * 0.055));

        albedo = mix(albedo, vec3(0.88, 0.90, 0.94), clamp(edgeLine, 0.0, 1.0) * 0.78);
        albedo = mix(albedo, vec3(0.75, 0.80, 0.88), clamp(laneLine, 0.0, 1.0) * 0.42);
        albedo = mix(albedo, uAccentNeon * 0.85 + vec3(0.25), clamp(centerLine, 0.0, 1.0) * 0.55);

        // Wet puddle reflection mask
        float puddleNoise = valueNoise(vWorldPos.xz * 0.14) * 0.65 + valueNoise(vWorldPos.xz * 0.42) * 0.35;
        puddle = smoothstep(0.58 - uWetness * 0.42, 0.78 - uWetness * 0.35, puddleNoise) * uWetness;
        roughness = mix(roughness, 0.07, puddle);
        albedo *= mix(1.0, 0.68, puddle * 0.7);
    }

    // Animated pulsing boost pad chevrons (tagged via color.a ~0.82)
    if (abs(vColor.a - 0.82) < 0.03) {
        float scroll = fract(vTexCoord.y * 2.5 - uTime * 3.4);
        float chev = abs(vTexCoord.x - 0.5) * 1.4;
        float wave = 1.0 - smoothstep(0.04, 0.32, abs(fract(scroll + chev) - 0.5));
        float border = smoothstep(0.44, 0.49, abs(vTexCoord.x - 0.5));
        albedo = mix(vec3(0.02, 0.14, 0.24), vColor.rgb, 0.35 + wave * 0.65);
        emissive = 0.8 + wave * 2.0 + border * 1.2;
    }

    // Animated chevron turn warning arrows (tagged via color.a ~0.72)
    if (abs(vColor.a - 0.72) < 0.03) {
        float pulse = 0.65 + 0.35 * sin(uTime * 6.5 - vTexCoord.y * 3.14);
        emissive *= pulse;
    }

    // Lighting
    float NdotL = max(dot(N, L), 0.0);
    float NdotV = max(dot(N, V), 0.001);
    float NdotH = max(dot(N, H), 0.0001);

    vec3 ambient = albedo * mix(uSkyHorizon * 0.34, uSkyZenith * 0.46, N.y * 0.5 + 0.5);
    vec3 diffuse = albedo * uSunColor * NdotL * (1.0 - metallic * 0.55) * 1.15;

    float shininess = mix(128.0, 8.0, roughness);
    float specFactor = pow(NdotH, shininess) * mix(1.35, 0.08, roughness);
    vec3 spec = mix(vec3(0.04), albedo, metallic) * uSunColor * specFactor * 1.4;

    // Wet puddle sky & neon mirror reflection
    if (puddle > 0.02) {
        vec3 R = reflect(-V, N);
        vec3 skyRefl = mix(uSkyHorizon, uSkyZenith, smoothstep(0.0, 0.85, max(R.y, 0.0)));
        float fres = pow(max(1.0 - NdotV, 0.0001), 3.2);
        spec += (skyRefl + uAccentNeon * 0.35) * puddle * (0.28 + 0.72 * fres);
    }

    // Dual player headlight cones projected onto road ahead
    vec3 headlightLight = vec3(0.0);
    if (uHeadlightStrength > 0.01 && N.y > 0.35) {
        vec3 fwd = normalize(uPlayerForward);
        vec3 right = normalize(cross(fwd, vec3(0.0, 1.0, 0.0)));
        vec3 leftOrigin = uPlayerPos - right * 0.72 + fwd * 1.6;
        vec3 rightOrigin = uPlayerPos + right * 0.72 + fwd * 1.6;
        float cone = headlightBeam(vWorldPos, leftOrigin, fwd) + headlightBeam(vWorldPos, rightOrigin, fwd);
        headlightLight = albedo * mix(vec3(0.95, 0.98, 1.08), uHeadlightColor * 1.15, 0.85) * cone * uHeadlightStrength * 1.15;
    }

    // Dynamic contact AO shadows under up to 6 cars (height-gated so shadows never bleed under bridges)
    float ao = 1.0;
    for (int i = 0; i < 6; i++) {
        float h = uCarShadowHeight[i];
        float dy = uCarShadowPos[i].y - vWorldPos.y;
        if (h >= 0.0 && dy >= -0.45 && dy < 6.0) {
            vec2 d = vWorldPos.xz - uCarShadowPos[i].xz;
            float distSq = dot(d, d);
            float effHeight = max(dy, 0.0);
            float heightFade = 1.0 - smoothstep(0.05, 5.5, effHeight);
            float invRadius = mix(0.24, 0.10, clamp(effHeight / 5.5, 0.0, 1.0));
            float shadow = exp(-distSq * invRadius) * 0.68 * heightFade;
            ao *= (1.0 - shadow);
        }
    }

    vec3 color = (ambient + diffuse + headlightLight) * ao + spec + albedo * emissive;

    if (uFogDensity > 0.00001) {
        float dist = length(uViewPos - vWorldPos);
        float fogAmt = 1.0 - exp(-pow(dist * uFogDensity, 2.0));
        color = mix(color, uFogColor, clamp(fogAmt, 0.0, 0.92));
    }

    fragColor = vec4(clamp(color, 0.0, 3.0), 1.0);
}
""".trimStart()
    )

    val SKYBOX = ShaderSource(
        name = "SKYBOX",
        vertex = """
#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aTexCoord;
layout(location = 3) in vec4 aColor;
layout(location = 4) in vec2 aMatParam;

uniform mat4 uMvp;

out vec3 vDir;

void main() {
    vDir = aPos;
    vec4 clip = uMvp * vec4(aPos, 1.0);
    gl_Position = clip.xyww;
}
""".trimStart(),
        fragment = """
#version 300 es
precision highp float;

in vec3 vDir;

uniform vec3 uSkyZenith;
uniform vec3 uSkyHorizon;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform vec3 uAccentNeon;
uniform float uTime;
uniform float uIsShowroom;

out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(234.34, 435.345));
    p += dot(p, p + 34.23);
    return fract(p.x * p.y);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(hash21(i), hash21(i + vec2(1.0, 0.0)), f.x),
        mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), f.x),
        f.y
    );
}

float fbm(vec2 p) {
    float sum = 0.0;
    float amp = 0.5;
    for (int i = 0; i < 4; i++) {
        sum += amp * noise(p);
        p *= 2.05;
        amp *= 0.5;
    }
    return sum;
}

void main() {
    vec3 dir = normalize(vDir);
    float h = clamp(dir.y, -0.2, 1.0);
    float grad = pow(clamp(h, 0.0001, 1.0), 0.52);
    vec3 sky = mix(uSkyHorizon, uSkyZenith, grad);

    // Lower hemisphere blend below horizon
    if (h < 0.0) {
        sky = mix(uSkyHorizon, uSkyZenith * 0.25, clamp(-h * 4.0, 0.0, 1.0));
    }

    if (uIsShowroom > 0.5) {
        float band = exp(-abs(h - 0.05) * 9.0);
        sky += uAccentNeon * band * 0.28;
        fragColor = vec4(sky, 1.0);
        return;
    }

    // Sun / moon glow disc + Mie atmospheric scattering halo
    vec3 sun = normalize(uSunDir);
    float sunDot = max(dot(dir, sun), 0.0001);
    float disc = smoothstep(0.9985, 0.9996, sunDot);
    float mie = pow(sunDot, 10.0) * 0.35 + pow(sunDot, 96.0) * 0.65;
    sky += uSunColor * (disc * 2.2 + mie);

    // Animated layered procedural clouds in upper hemisphere
    if (dir.y > 0.02) {
        vec2 cloudUv = dir.xz / (dir.y + 0.22) * 1.45;
        float c1 = fbm(cloudUv + vec2(uTime * 0.015, uTime * 0.008));
        float c2 = fbm(cloudUv * 1.8 - vec2(uTime * 0.022, -uTime * 0.010));
        float cloudMask = smoothstep(0.48, 0.82, c1 * 0.65 + c2 * 0.35) * smoothstep(0.02, 0.22, dir.y);
        vec3 cloudLit = mix(uSkyHorizon * 0.85, uSunColor * 1.05, 0.42 + pow(sunDot, 4.0) * 0.55);
        sky = mix(sky, cloudLit, cloudMask * 0.55);
    }

    // Night stars when sky zenith is dark
    float zenithLuma = dot(uSkyZenith, vec3(0.299, 0.587, 0.114));
    if (zenithLuma < 0.18 && dir.y > 0.08) {
        vec2 starUv = floor(dir.xz / (dir.y + 0.35) * 140.0);
        float starRand = hash21(starUv);
        if (starRand > 0.988) {
            float twinkle = 0.6 + 0.4 * sin(uTime * 3.0 + starRand * 62.8);
            float nightFactor = 1.0 - smoothstep(0.04, 0.18, zenithLuma);
            sky += vec3(0.85, 0.92, 1.0) * twinkle * nightFactor * smoothstep(0.08, 0.35, dir.y);
        }
    }

    // Distant procedural city / mountain horizon glow band
    float az = atan(dir.z, dir.x);
    float skyline = step(0.45, fract(sin(floor(az * 28.0) * 91.7) * 43758.5)) * 0.065;
    float horizonBand = (1.0 - smoothstep(-0.02, skyline + 0.01, dir.y)) * smoothstep(-0.08, 0.01, dir.y);
    sky = mix(sky, mix(uSkyZenith * 0.45, uAccentNeon * 0.55, 0.35), horizonBand * 0.72);

    fragColor = vec4(clamp(sky, 0.0, 3.0), 1.0);
}
""".trimStart()
    )

    val SCENERY_LIT = ShaderSource(
        name = "SCENERY_LIT",
        vertex = """
#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aTexCoord;
layout(location = 3) in vec4 aColor;
layout(location = 4) in vec2 aMatParam;

uniform mat4 uMvp;
uniform mat4 uModel;

out vec3 vWorldPos;
out vec3 vNormal;
out vec2 vTexCoord;
out vec4 vColor;
out vec2 vMatParam;

void main() {
    vec4 wp = uModel * vec4(aPos, 1.0);
    vWorldPos = wp.xyz;
    vNormal = normalize(mat3(uModel) * aNormal);
    vTexCoord = aTexCoord;
    vColor = aColor;
    vMatParam = aMatParam;
    gl_Position = uMvp * vec4(aPos, 1.0);
}
""".trimStart(),
        fragment = """
#version 300 es
precision highp float;

in vec3 vWorldPos;
in vec3 vNormal;
in vec2 vTexCoord;
in vec4 vColor;
in vec2 vMatParam;

uniform vec3 uViewPos;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform vec3 uSkyZenith;
uniform vec3 uSkyHorizon;
uniform vec3 uAccentNeon;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform float uTime;

out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(127.1, 311.7));
    p += dot(p, p + 19.19);
    return fract(p.x * p.y);
}

void main() {
    vec3 N = normalize(vNormal);
    vec3 V = normalize(uViewPos - vWorldPos);
    vec3 L = normalize(uSunDir);
    vec3 H = normalize(V + L);

    vec3 albedo = vColor.rgb;
    float roughness = clamp(vMatParam.x, 0.05, 0.98);
    float emissive = vMatParam.y;

    // Procedural glowing building windows on vertical facades (tagged via color.a ~0.82)
    vec3 windowGlow = vec3(0.0);
    if (abs(vColor.a - 0.82) < 0.03 && abs(N.y) < 0.55) {
        vec2 cell = vec2((vWorldPos.x + vWorldPos.z) * 0.42, vWorldPos.y * 0.36);
        vec2 f = fract(cell);
        vec2 id = floor(cell);
        float frame = step(0.18, f.x) * step(f.x, 0.82) * step(0.22, f.y) * step(f.y, 0.78);
        float litSeed = hash21(id);
        if (litSeed > 0.38) {
            vec3 winCol = litSeed > 0.82 ? uAccentNeon : (litSeed > 0.62 ? vec3(0.85, 0.95, 1.0) : vec3(1.0, 0.82, 0.55));
            windowGlow = winCol * frame * (0.75 + 0.5 * litSeed);
        }
    }

    // Animated water / lava shimmer (tagged via color.a ~0.72)
    if (abs(vColor.a - 0.72) < 0.03) {
        float wave = sin(vWorldPos.x * 0.18 + uTime * 2.1) * cos(vWorldPos.z * 0.16 - uTime * 1.7);
        N = normalize(N + vec3(wave * 0.09, 0.0, -wave * 0.09));
        if (emissive > 0.4) {
            emissive *= (0.85 + 0.25 * wave);
        }
    }

    float NdotL = max(dot(N, L), 0.0);
    float NdotH = max(dot(N, H), 0.0001);
    vec3 hemi = mix(uSkyHorizon * 0.38, uSkyZenith * 0.52, N.y * 0.5 + 0.5);
    vec3 diffuse = albedo * (hemi + uSunColor * NdotL * 1.1);
    float spec = pow(NdotH, mix(72.0, 8.0, roughness)) * mix(0.85, 0.05, roughness);

    vec3 color = diffuse + uSunColor * spec + albedo * emissive + windowGlow;

    if (uFogDensity > 0.00001) {
        float dist = length(uViewPos - vWorldPos);
        float fogAmt = 1.0 - exp(-pow(dist * uFogDensity, 2.0));
        color = mix(color, uFogColor, clamp(fogAmt, 0.0, 0.94));
    }

    fragColor = vec4(clamp(color, 0.0, 3.0), 1.0);
}
""".trimStart()
    )

    val PARTICLE_ADDITIVE = ShaderSource(
        name = "PARTICLE_ADDITIVE",
        vertex = """
#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aTexCoord;
layout(location = 3) in vec4 aColor;
layout(location = 4) in vec2 aMatParam;

uniform mat4 uVp;
uniform mat4 uModel;
uniform vec4 uColorTint;

out vec2 vTexCoord;
out vec4 vColor;
out vec2 vMatParam;

void main() {
    vTexCoord = aTexCoord;
    vColor = aColor * uColorTint;
    vMatParam = aMatParam;
    gl_Position = uVp * uModel * vec4(aPos, 1.0);
}
""".trimStart(),
        fragment = """
#version 300 es
precision highp float;

in vec2 vTexCoord;
in vec4 vColor;
in vec2 vMatParam;

out vec4 fragColor;

void main() {
    float mode = vMatParam.x;
    float boost = max(vMatParam.y, 1.0);
    float alpha = vColor.a;
    vec3 rgb = vColor.rgb;

    if (mode < 0.5) {
        // Soft radial plasma glow / flame / ember / underglow halo
        vec2 c = vTexCoord - vec2(0.5);
        float r2 = dot(c, c) * 4.0;
        float core = exp(-r2 * 2.4);
        float halo = (1.0 - smoothstep(0.0, 1.0, r2)) * 0.65;
        float shape = clamp(core + halo, 0.0, 1.0);
        rgb = mix(rgb, vec3(1.0), core * 0.35) * boost;
        alpha *= shape;
    } else if (mode < 1.5) {
        // Soft wispy drift smoke puff
        vec2 c = vTexCoord - vec2(0.5);
        float r = length(c) * 2.0;
        float puff = 1.0 - smoothstep(0.12, 1.0, r);
        alpha *= puff * puff;
    } else if (mode < 2.5) {
        // Sharp spark or rain streak
        float edgeX = smoothstep(0.0, 0.45, vTexCoord.x) * (1.0 - smoothstep(0.55, 1.0, vTexCoord.x));
        float edgeY = smoothstep(0.0, 0.25, vTexCoord.y) * (1.0 - smoothstep(0.75, 1.0, vTexCoord.y));
        alpha *= edgeX * edgeY;
        rgb *= boost;
    } else if (mode < 3.5) {
        // Skidmark / taillight speed ribbon / sill strip (smooth transverse edge falloff)
        float edge = max(sin(clamp(vTexCoord.x, 0.0, 1.0) * 3.14159265), 0.0001);
        alpha *= pow(edge, 0.65);
        rgb *= boost;
    } else {
        // 3D exhaust nitro plasma cone (bright core at v=0, fades to tip v=1)
        float flameFade = pow(clamp(1.0 - vTexCoord.y, 0.0001, 1.0), 0.75);
        rgb *= boost;
        alpha *= flameFade;
    }

    if (alpha < 0.01) discard;
    fragColor = vec4(rgb, clamp(alpha, 0.0, 1.0));
}
""".trimStart()
    )

    val POST_FX = ShaderSource(
        name = "POST_FX",
        vertex = """
#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aTexCoord;
layout(location = 3) in vec4 aColor;
layout(location = 4) in vec2 aMatParam;

out vec2 vUv;

void main() {
    vUv = aTexCoord;
    gl_Position = vec4(aPos.xy, 0.0, 1.0);
}
""".trimStart(),
        fragment = """
#version 300 es
precision highp float;

in vec2 vUv;

uniform sampler2D uSceneTex;
uniform vec2 uTexelSize;
uniform float uSpeedBlur;
uniform float uShockwavePulse;
uniform float uTime;
uniform float uQualityLevel;

out vec4 fragColor;

vec3 acesFilmic(vec3 x) {
    float a = 2.51;
    float b = 0.03;
    float c = 2.43;
    float d = 0.59;
    float e = 0.14;
    return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
}

vec3 brightSample(vec2 uv) {
    vec3 s = texture(uSceneTex, clamp(uv, 0.001, 0.999)).rgb;
    float luma = dot(s, vec3(0.2126, 0.7152, 0.0722));
    float mask = smoothstep(0.68, 1.0, luma);
    return s * mask;
}

void main() {
    vec2 center = vec2(0.5);
    vec2 dir = vUv - center;
    float dist = length(dir);
    vec2 normDir = dist > 0.0001 ? dir / dist : vec2(0.0);

    // Shockwave radial wave distortion + chromatic aberration
    vec2 sampleUv = vUv;
    float shockCA = 0.0;
    if (uShockwavePulse > 0.01) {
        float wave = sin(dist * 26.0 - uTime * 16.0) * 0.006 * uShockwavePulse;
        sampleUv += normDir * wave * smoothstep(0.05, 0.6, dist);
        shockCA = uShockwavePulse * 0.014 * dist;
    }

    // 9-tap radial speed motion blur
    float edgeMask = smoothstep(0.14, 0.72, dist);
    float blurAmt = uSpeedBlur * 0.032 * edgeMask;
    vec3 color;
    if (blurAmt > 0.0005 || shockCA > 0.0002) {
        vec3 accum = vec3(0.0);
        float totalW = 0.0;
        for (int i = -4; i <= 4; i++) {
            float fi = float(i) / 4.0;
            float w = 1.0 - abs(fi) * 0.65;
            vec2 tapUv = clamp(sampleUv - dir * (fi * blurAmt), 0.001, 0.999);
            if (i == 0 && shockCA > 0.0002) {
                float r = texture(uSceneTex, clamp(tapUv + normDir * shockCA, 0.001, 0.999)).r;
                float g = texture(uSceneTex, tapUv).g;
                float b = texture(uSceneTex, clamp(tapUv - normDir * shockCA, 0.001, 0.999)).b;
                accum += vec3(r, g, b) * w;
            } else {
                accum += texture(uSceneTex, tapUv).rgb * w;
            }
            totalW += w;
        }
        color = accum / max(totalW, 0.001);
    } else {
        color = texture(uSceneTex, sampleUv).rgb;
    }

    // Bright-pass pseudo-bloom halo
    float bloomRadius = uQualityLevel > 1.5 ? 5.5 : 3.5;
    vec2 bStep = uTexelSize * bloomRadius;
    vec3 bloom = (
        brightSample(sampleUv + vec2(bStep.x, bStep.y)) +
        brightSample(sampleUv + vec2(-bStep.x, bStep.y)) +
        brightSample(sampleUv + vec2(bStep.x, -bStep.y)) +
        brightSample(sampleUv + vec2(-bStep.x, -bStep.y))
    ) * 0.25;
    if (uQualityLevel > 1.5) {
        vec2 bStep2 = bStep * 2.1;
        bloom += (
            brightSample(sampleUv + vec2(bStep2.x, 0.0)) +
            brightSample(sampleUv + vec2(-bStep2.x, 0.0)) +
            brightSample(sampleUv + vec2(0.0, bStep2.y)) +
            brightSample(sampleUv + vec2(0.0, -bStep2.y))
        ) * 0.16;
    }
    color += bloom * (0.42 + uShockwavePulse * 0.35);

    // ACES Filmic tone mapping in linear domain
    vec3 linearCol = pow(max(color, vec3(0.0001)), vec3(2.2));
    vec3 mapped = acesFilmic(linearCol * 1.42);
    color = pow(max(mapped, vec3(0.0001)), vec3(1.0 / 2.2));

    // Speed & shockwave vignette
    float vig = smoothstep(0.32, 0.95, dist);
    float vigStrength = 0.24 + uSpeedBlur * 0.32;
    color *= (1.0 - vig * vigStrength);
    if (uShockwavePulse > 0.01) {
        color += vec3(0.45, 0.08, 0.72) * vig * uShockwavePulse * 0.32;
    }

    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
""".trimStart()
    )

    val ALL_SHADERS: List<ShaderSource> = listOf(
        CAR_PBR,
        TRACK_PBR,
        SKYBOX,
        SCENERY_LIT,
        PARTICLE_ADDITIVE,
        POST_FX
    )

    /**
     * Compiles and links an OpenGL ES 3.0 shader program. Must be called on GL thread.
     */
    fun compileProgram(source: ShaderSource): Int {
        val vs = compileStage(GLES30.GL_VERTEX_SHADER, source.vertex)
        val fs = compileStage(GLES30.GL_FRAGMENT_SHADER, source.fragment)
        if (vs == 0 || fs == 0) {
            if (vs != 0) GLES30.glDeleteShader(vs)
            if (fs != 0) GLES30.glDeleteShader(fs)
            return 0
        }
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val status = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        if (status[0] == 0) {
            GLES30.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileStage(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        if (shader == 0) return 0
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            GLES30.glDeleteShader(shader)
            return 0
        }
        return shader
    }
}
