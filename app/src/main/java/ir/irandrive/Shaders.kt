package ir.irandrive

import android.opengl.GLES30

object Shaders {

    fun compileProgram(vertSrc: String, fragSrc: String, label: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc, "$label.vert")
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc, "$label.frag")
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val status = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(prog)
            GLES30.glDeleteProgram(prog)
            GLES30.glDeleteShader(vs)
            GLES30.glDeleteShader(fs)
            throw IllegalStateException("Shader link failed ($label): $log")
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return prog
    }

    private fun compileShader(type: Int, src: String, label: String): Int {
        val sh = GLES30.glCreateShader(type)
        GLES30.glShaderSource(sh, src)
        GLES30.glCompileShader(sh)
        val status = IntArray(1)
        GLES30.glGetShaderiv(sh, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(sh)
            GLES30.glDeleteShader(sh)
            throw IllegalStateException("Shader compile failed ($label): $log")
        }
        return sh
    }

    // -------------------------------------------------------------------------
    // Shadow Depth Pass Shader (light-space depth only)
    // Vertex layout: location 0 = pos (vec3)
    // -------------------------------------------------------------------------
    const val SHADOW_VERT = """#version 300 es
layout(location = 0) in vec3 aPos;
uniform mat4 uLightMVP;
void main() {
    gl_Position = uLightMVP * vec4(aPos, 1.0);
}
"""

    const val SHADOW_FRAG = """#version 300 es
precision mediump float;
void main() {
    // Depth buffer written automatically
}
"""

    // -------------------------------------------------------------------------
    // Main PBR + Lighting + Shadows + Fog + Headlights + Streetlights Shader
    // Vertex layout:
    //   location 0 = aPos (vec3)
    //   location 1 = aNormal (vec3)
    //   location 2 = aUv (vec2)
    //   location 3 = aColor (vec3)
    // -------------------------------------------------------------------------
    const val PBR_VERT = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aUv;
layout(location = 3) in vec3 aColor;

uniform mat4 uMVP;
uniform mat4 uModel;
uniform mat3 uNormalMat;
uniform mat4 uLightSpace;

out vec3 vWorldPos;
out vec3 vNormal;
out vec2 vUv;
out vec3 vColor;
out vec4 vLightPos;

void main() {
    vec4 wp = uModel * vec4(aPos, 1.0);
    vWorldPos = wp.xyz;
    vNormal = normalize(uNormalMat * aNormal);
    vUv = aUv;
    vColor = aColor;
    vLightPos = uLightSpace * wp;
    gl_Position = uMVP * vec4(aPos, 1.0);
}
"""

    const val PBR_FRAG = """#version 300 es
precision highp float;

in vec3 vWorldPos;
in vec3 vNormal;
in vec2 vUv;
in vec3 vColor;
in vec4 vLightPos;

uniform sampler2D uAlbedoTex;
uniform sampler2D uNormalTex;
uniform sampler2D uRoughMetalTex;
uniform sampler2D uShadowMap;
uniform sampler2D uPlanarReflTex;

uniform int uUseAlbedoTex;
uniform int uUseNormalMap;
uniform int uUsePbrTex;
uniform int uUsePbrLighting;
uniform int uUseShadows;
uniform int uPcfSamples;
uniform int uUseReflections;
uniform int uUsePlanarRefl;
uniform vec2 uViewportSize;
uniform int uUseToneMapping;
uniform int uUseFog;

uniform vec3 uBaseColor;
uniform float uMetallic;
uniform float uRoughness;
uniform float uClearCoat;
uniform float uClearCoatRoughness;
uniform vec3 uEmissive;
uniform float uAlpha;
uniform float uRoadWetness;
uniform int uIsRoad;
uniform int uIsTerrain;
uniform int uIsRock;
uniform int uIsWater;
uniform float uTime;

uniform vec3 uCameraPos;
uniform vec3 uCarPos;
uniform float uCarHeading;
uniform vec2 uCarHalfSize;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform float uSunIntensity;
uniform vec3 uAmbientSky;
uniform vec3 uAmbientGround;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform float uExposure;
uniform float uShadowTexelSize;

// Car headlights (2 spotlights)
uniform int uHeadlightsOn;
uniform vec3 uHeadlightPosL;
uniform vec3 uHeadlightPosR;
uniform vec3 uHeadlightDir;

// Nearest streetlights (up to 4 point lights for mobile efficiency)
uniform int uStreetLightCount;
uniform vec3 uStreetLightPos[4];
uniform vec3 uStreetLightColor;

out vec4 fragColor;

const float PI = 3.14159265359;
// World-space procedural noise (eliminates flat colors and UV tiling repetition)
float pHash(vec2 p) {
    p = fract(p * vec2(127.1, 311.7));
    p += dot(p, p + 34.23);
    return fract(p.x * p.y);
}

float pNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(pHash(i + vec2(0.0, 0.0)), pHash(i + vec2(1.0, 0.0)), u.x),
        mix(pHash(i + vec2(0.0, 1.0)), pHash(i + vec2(1.0, 1.0)), u.x),
        u.y
    );
}

float pFbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 3; i++) {
        v += a * pNoise(p);
        p = p * 2.07 + vec2(13.1, 7.7);
        a *= 0.5;
    }
    return v;
}


// Derivative-based tangent frame (works on both procedural and GLB meshes without precomputed tangents)
vec3 perturbNormal(vec3 N, vec3 worldPos, vec2 uv, float strength) {
    vec3 mapN = texture(uNormalTex, uv).xyz * 2.0 - 1.0;
    mapN.xy *= strength;
    vec3 dp1 = dFdx(worldPos);
    vec3 dp2 = dFdy(worldPos);
    vec2 duv1 = dFdx(uv);
    vec2 duv2 = dFdy(uv);
    vec3 dp2perp = cross(dp2, N);
    vec3 dp1perp = cross(N, dp1);
    vec3 T = dp2perp * duv1.x + dp1perp * duv2.x;
    vec3 B = dp2perp * duv1.y + dp1perp * duv2.y;
    float maxLen = max(dot(T, T), dot(B, B));
    if (maxLen < 1e-8) return N;
    float invMax = inversesqrt(maxLen);
    mat3 TBN = mat3(T * invMax, B * invMax, N);
    return normalize(TBN * mapN);
}

float distributionGGX(vec3 N, vec3 H, float roughness) {
    float a = roughness * roughness;
    float a2 = a * a;
    float NdotH = max(dot(N, H), 0.0);
    float denom = (NdotH * NdotH * (a2 - 1.0) + 1.0);
    return a2 / max(PI * denom * denom, 0.0001);
}

float geometrySchlickGGX(float NdotV, float roughness) {
    float r = roughness + 1.0;
    float k = (r * r) / 8.0;
    return NdotV / max(NdotV * (1.0 - k) + k, 0.0001);
}

float geometrySmith(vec3 N, vec3 V, vec3 L, float roughness) {
    float NdotV = max(dot(N, V), 0.0);
    float NdotL = max(dot(N, L), 0.0);
    return geometrySchlickGGX(NdotV, roughness) * geometrySchlickGGX(NdotL, roughness);
}

vec3 fresnelSchlick(float cosTheta, vec3 F0) {
    return F0 + (1.0 - F0) * pow(clamp(1.0 - cosTheta, 0.0, 1.0), 5.0);
}

float calcShadow(vec4 lightPos, vec3 N, vec3 L) {
    if (uUseShadows == 0) return 0.0;
    vec3 proj = lightPos.xyz / max(lightPos.w, 0.0001);
    proj = proj * 0.5 + 0.5;
    if (proj.z > 1.0 || proj.x < 0.0 || proj.x > 1.0 || proj.y < 0.0 || proj.y > 1.0) return 0.0;
    // Slight grazing-angle bias tuned for low sunset directional light
    float bias = max(0.0038 * (1.0 - dot(N, L)), 0.0010);
    // Wider soft penumbra when sun is low on the horizon
    float lowSunSoft = mix(2.2, 1.15, clamp(L.y * 2.2, 0.0, 1.0));
    if (uPcfSamples <= 1) {
        // 4-tap soft cross filter even on MEDIUM profile
        float r = uShadowTexelSize * lowSunSoft * 0.9;
        float s = 0.0;
        s += (proj.z - bias > texture(uShadowMap, proj.xy + vec2(-r, -r)).r) ? 1.0 : 0.0;
        s += (proj.z - bias > texture(uShadowMap, proj.xy + vec2( r, -r)).r) ? 1.0 : 0.0;
        s += (proj.z - bias > texture(uShadowMap, proj.xy + vec2(-r,  r)).r) ? 1.0 : 0.0;
        s += (proj.z - bias > texture(uShadowMap, proj.xy + vec2( r,  r)).r) ? 1.0 : 0.0;
        return (s * 0.25) * 0.68;
    }
    // Rotated 9-tap PCF for smooth, banding-free soft directional shadows
    float ang = pHash(gl_FragCoord.xy) * 6.2831853;
    float ca = cos(ang);
    float sa = sin(ang);
    mat2 rot = mat2(ca, -sa, sa, ca);
    float shadow = 0.0;
    for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
            vec2 off = rot * (vec2(float(x), float(y)) * uShadowTexelSize * lowSunSoft);
            float d = texture(uShadowMap, proj.xy + off).r;
            shadow += (proj.z - bias > d) ? 1.0 : 0.0;
        }
    }
    return (shadow / 9.0) * 0.72;
}

vec3 calcSpotlight(vec3 lightPos, vec3 lightDir, vec3 worldPos, vec3 N, vec3 albedo) {
    vec3 toLight = lightPos - worldPos;
    float dist = length(toLight);
    if (dist > 65.0) return vec3(0.0);
    vec3 L = toLight / max(dist, 0.001);
    float theta = dot(-L, lightDir);
    float innerCut = 0.90;
    float outerCut = 0.72;
    float spot = clamp((theta - outerCut) / (innerCut - outerCut), 0.0, 1.0);
    float atten = 1.0 / (1.0 + 0.015 * dist + 0.0035 * dist * dist);
    float diff = max(dot(N, L), 0.0);
    return vec3(1.0, 0.96, 0.84) * albedo * diff * spot * atten * 7.5;
}

vec3 acesToneMap(vec3 x) {
    float a = 2.51;
    float b = 0.03;
    float c = 2.43;
    float d = 0.59;
    float e = 0.14;
    return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
}

void main() {
    vec2 uv = vUv;
    vec3 N = normalize(vNormal);
    vec3 V = normalize(uCameraPos - vWorldPos);

    if (uIsWater == 1) {
        uv += vec2(uTime * 0.02, uTime * 0.035);
    }

    vec3 albedo = uBaseColor * vColor;
    float alpha = uAlpha;
    if (uUseAlbedoTex == 1) {
        vec4 texel = texture(uAlbedoTex, uv);
        albedo *= texel.rgb;
        alpha *= texel.a;
    }

    float roughness = clamp(uRoughness, 0.06, 1.0);
    float metallic = clamp(uMetallic, 0.0, 1.0);
    if (uUsePbrTex == 1) {
        vec4 mr = texture(uRoughMetalTex, uv);
        roughness = clamp(roughness * mr.g, 0.06, 1.0);
        metallic = clamp(metallic * mr.b, 0.0, 1.0);
    }

    if (uUseNormalMap == 1) {
        float strength = (uIsRock == 1) ? 1.45 : ((uIsWater == 1) ? 0.55 : ((uIsRoad == 1) ? 0.45 : 0.70));
        N = perturbNormal(N, vWorldPos, uv, strength);
    }

    // World-space procedural detail for asphalt (aggregate grain, patches, micro-cracks)
    if (uIsRoad == 1) {
        float nMacro = pFbm(vWorldPos.xz * 0.14);
        float nPatch = pFbm(vWorldPos.xz * 0.55 + vec2(4.2, 9.1));
        float nGrain = pNoise(vWorldPos.xz * 9.5);
        float nFine  = pHash(floor(vWorldPos.xz * 26.0));
        // Hairline crack ridges
        float crackWave = abs(pFbm(vWorldPos.xz * 0.85 + vec2(1.7, 3.3)) - 0.5);
        float crack = smoothstep(0.028, 0.004, crackWave) * smoothstep(0.45, 0.72, nMacro);
        // Subtle worn asphalt color variation + aggregate sparkle
        float varCol = (nMacro - 0.5) * 0.22 + (nPatch - 0.5) * 0.16 + (nGrain - 0.5) * 0.18 + (nFine - 0.5) * 0.10;
        albedo *= clamp(1.0 + varCol - crack * 0.38, 0.52, 1.32);
        // Vary roughness between smooth worn tar patches and rough mineral aggregate
        roughness = clamp(roughness + (nGrain - 0.5) * 0.22 - (nMacro - 0.5) * 0.18 + crack * 0.14, 0.18, 0.98);
        // Subtle normal tilt so grazing sun catches asphalt bumps
        N = normalize(N + vec3((nGrain - 0.5) * 0.14, 0.0, (nFine - 0.5) * 0.14));
    }

    // World-space procedural detail for terrain / dirt / sand / grass (breaks flat colors)
    if (uIsTerrain == 1) {
        float tMacro = pFbm(vWorldPos.xz * 0.045);
        float tMid   = pFbm(vWorldPos.xz * 0.28 + vec2(11.3, 5.7));
        float tPeb   = pNoise(vWorldPos.xz * 3.8);
        float tGrit  = pHash(floor(vWorldPos.xz * 12.0));
        // Darker moist/soil patches & lighter sun-baked dust streaks
        vec3 soilTint = mix(vec3(0.76, 0.70, 0.62), vec3(1.18, 1.12, 0.98), tMacro);
        float detail = 0.84 + tMid * 0.24 + (tPeb - 0.5) * 0.22 + (tGrit - 0.5) * 0.10;
        albedo *= soilTint * clamp(detail, 0.62, 1.34);
        roughness = clamp(roughness + (tPeb - 0.5) * 0.18 + (tMid - 0.5) * 0.10, 0.55, 1.0);
        // Subtle bump normal from dirt/pebbles
        N = normalize(N + vec3((tPeb - 0.5) * 0.22, 0.0, (tMid - 0.5) * 0.22));
    }

    // Rock strata, deep fracture cracks, and crevice shading
    if (uIsRock == 1) {
        vec2 ruvA = vWorldPos.xz * 0.08 + vWorldPos.y * 0.14;
        vec2 ruvB = vec2(vWorldPos.x * 0.12 - vWorldPos.z * 0.09, vWorldPos.y * 0.22);
        float rFbm = pFbm(ruvA);
        float rRidge1 = abs(pFbm(ruvA * 1.65 + vec2(rFbm * 0.4, 2.1)) - 0.5);
        float rRidge2 = abs(pFbm(ruvB * 1.9 + vec2(5.3, rFbm * 0.35)) - 0.5);
        float crack = max(
            smoothstep(0.045, 0.006, rRidge1),
            smoothstep(0.036, 0.005, rRidge2) * 0.8
        );
        float strata = sin(vWorldPos.y * 0.85 + rFbm * 4.5) * 0.5 + 0.5;
        float ao = mix(1.0, 0.36, crack);
        albedo *= mix(0.84, 1.12, strata) * ao;
        roughness = clamp(roughness + crack * 0.20 - (strata - 0.5) * 0.12, 0.48, 0.99);
        if (uUseNormalMap == 1) {
            // Extra world-space crack bevel tilt for dramatic relief on large cliffs
            vec3 crackTilt = vec3(
                (pNoise(ruvA * 4.0) - 0.5) * 0.38,
                (strata - 0.5) * 0.28,
                (pNoise(ruvB * 4.0) - 0.5) * 0.38
            );
            N = normalize(N + crackTilt * (0.45 + crack * 0.85));
        }
    }

    // Split wet mirror puddles from dry matte asphalt using the roughness map
    float wetPatch = 0.0;
    if (uIsRoad == 1 && uRoadWetness > 0.02) {
        float mapPuddle = (uUsePbrTex == 1) ? texture(uRoughMetalTex, uv).r : 0.0;
        float worldBreak = pFbm(vWorldPos.xz * 0.09 + vec2(3.7, 8.2));
        float combined = clamp(mix(worldBreak, mapPuddle, (uUsePbrTex == 1) ? 0.72 : 0.0), 0.0, 1.0);
        // Sharp threshold shifts puddle coverage with uRoadWetness while keeping dry patches matte
        float thresh = mix(0.88, 0.36, uRoadWetness);
        wetPatch = smoothstep(thresh - 0.08, thresh + 0.07, combined);
        float dampRim = smoothstep(thresh - 0.20, thresh - 0.02, combined) * uRoadWetness;

        // Dry asphalt stays bright & rough; damp rim darkens slightly; puddle drops to mirror-smooth
        albedo *= mix(1.0, 0.76, dampRim * 0.65);
        albedo *= mix(1.0, 0.42, wetPatch);
        roughness = mix(roughness, 0.42, dampRim * 0.55);
        roughness = mix(roughness, 0.055, wetPatch);

        // Flatten normal inside standing water puddles so sky/sun reflections stay crisp
        N = normalize(mix(N, vec3(0.0, 1.0, 0.0), wetPatch * 0.92));
    }

    vec3 L = normalize(uSunDir);
    float NdotL = max(dot(N, L), 0.0);
    float shadow = calcShadow(vLightPos, N, L);

    // Analytical contact ambient occlusion: under the car, along curbs, and in wall/ground corners
    float contactAO = 1.0;

    // 1) Soft rounded-box shadow/AO directly under the car chassis & tires
    if (vWorldPos.y < 1.2 && (uIsRoad == 1 || uIsTerrain == 1)) {
        vec2 rel = vWorldPos.xz - uCarPos.xz;
        float ch = cos(uCarHeading);
        float sh = sin(uCarHeading);
        // Car forward = (sh, ch), right = (ch, -sh)
        vec2 local = vec2(dot(rel, vec2(ch, -sh)), dot(rel, vec2(sh, ch)));
        vec2 halfSz = max(uCarHalfSize, vec2(0.8, 1.8));
        vec2 q = abs(local) - halfSz * 0.88;
        float sdf = length(max(q, vec2(0.0))) + min(max(q.x, q.y), 0.0);
        float carShadow = 1.0 - smoothstep(-0.18, 0.82, sdf);
        // Deepest directly beneath the underbody
        float underCore = 1.0 - smoothstep(-0.35, 0.25, sdf);
        contactAO *= mix(1.0, 0.22, clamp(carShadow * 0.72 + underCore * 0.28, 0.0, 1.0));
    }

    // 2) Road-edge / curb / guardrail corner AO where asphalt meets shoulders
    if (uIsRoad == 1) {
        float edgeDist = abs(abs(vWorldPos.x) - 7.0);
        float curbAO = smoothstep(0.0, 1.15, edgeDist);
        contactAO *= mix(0.62, 1.0, curbAO);
    }

    // 3) Ground-junction & corner AO at base of buildings, walls, minarets, trunks, and cliffs
    if (uIsRoad == 0 && uIsTerrain == 0 && uIsWater == 0) {
        float groundBaseAO = smoothstep(0.0, 2.4, max(vWorldPos.y, 0.0));
        float verticalFactor = 1.0 - clamp(abs(N.y), 0.0, 1.0);
        contactAO *= mix(1.0, mix(0.54, 1.0, groundBaseAO), verticalFactor);
        // Screen-space crease approximation in sharp architectural/rock corners
        vec3 dNx = dFdx(N);
        vec3 dNy = dFdy(N);
        float crease = clamp((length(dNx) + length(dNy)) * 0.85, 0.0, 1.0);
        contactAO *= mix(1.0, 0.72, crease);
    }

    // Hemisphere ambient lighting modulated by contact AO
    float hemi = N.y * 0.5 + 0.5;
    vec3 ambient = mix(uAmbientGround, uAmbientSky, hemi) * albedo * contactAO;

    vec3 color;
    if (uUsePbrLighting == 1) {
        vec3 H = normalize(V + L);
        vec3 F0 = mix(vec3(0.04), albedo, metallic);
        float NDF = distributionGGX(N, H, roughness);
        float G = geometrySmith(N, V, L, roughness);
        vec3 F = fresnelSchlick(max(dot(H, V), 0.0), F0);
        vec3 spec = (NDF * G * F) / max(4.0 * max(dot(N, V), 0.0) * NdotL + 0.001, 0.001);
        vec3 kD = (vec3(1.0) - F) * (1.0 - metallic);
        vec3 direct = (kD * albedo / PI + spec) * uSunColor * uSunIntensity * NdotL * (1.0 - shadow);

        // Dual-lobe automotive Clear Coat layer (KHR_materials_clearcoat style)
        float cc = clamp(uClearCoat, 0.0, 1.0);
        float ccRough = clamp(uClearCoatRoughness, 0.03, 0.45);
        vec3 ccDirect = vec3(0.0);
        float ccFresnel = 0.0;
        if (cc > 0.01) {
            float ccNDF = distributionGGX(N, H, ccRough);
            float ccG = geometrySmith(N, V, L, ccRough);
            vec3 ccF = fresnelSchlick(max(dot(H, V), 0.0), vec3(0.04));
            ccFresnel = fresnelSchlick(max(dot(N, V), 0.0), vec3(0.04)).r * cc;
            vec3 ccSpec = (ccNDF * ccG * ccF) / max(4.0 * max(dot(N, V), 0.0) * NdotL + 0.001, 0.001);
            // Attenuate base coat slightly beneath the glossy lacquer
            direct *= (1.0 - ccFresnel * 0.38);
            ccDirect = ccSpec * cc * uSunColor * uSunIntensity * NdotL * (1.0 - shadow) * 1.35;
        }

        // Analytical sky/sun reflection approximation (fast on mobile GPUs)
        vec3 refl = vec3(0.0);
        if (uUseReflections == 1) {
            vec3 R = reflect(-V, N);
            float skyT = clamp(R.y * 0.5 + 0.5, 0.0, 1.0);
            vec3 envCol = mix(uAmbientGround * 0.6, uAmbientSky * 1.35, skyT);
            float sunGlint = pow(max(dot(R, L), 0.0), mix(128.0, 8.0, roughness)) * (1.0 - shadow);
            vec3 baseEnv = envCol + uSunColor * sunGlint * uSunIntensity * 0.45;
            vec3 Fr = fresnelSchlick(max(dot(N, V), 0.0), F0);
            float reflStrength = (1.0 - roughness * roughness) * (uIsWater == 1 ? 0.95 : (uIsRoad == 1 ? mix(0.18, 0.98, wetPatch) : 0.55));
            refl = baseEnv * Fr * reflStrength;

            // Real planar reflection mirrored across y = 0 for wet road puddles
            if (uIsRoad == 1 && uUsePlanarRefl == 1 && wetPatch > 0.02) {
                vec2 suv = gl_FragCoord.xy / max(uViewportSize, vec2(1.0));
                float ripX = (pNoise(vWorldPos.xz * 7.5 + vec2(uTime * 0.4, 0.0)) - 0.5) * 0.008;
                float ripY = (pNoise(vWorldPos.xz * 8.2 - vec2(0.0, uTime * 0.35)) - 0.5) * 0.006;
                vec2 reflUv = clamp(vec2(suv.x + ripX, 1.0 - suv.y + ripY), vec2(0.002), vec2(0.998));
                vec3 planarCol = texture(uPlanarReflTex, reflUv).rgb;
                float pFresnel = clamp(fresnelSchlick(max(dot(N, V), 0.0), vec3(0.04)).r * 2.4 + 0.18, 0.0, 0.95);
                refl = mix(refl, planarCol * 1.15, wetPatch * pFresnel);
            }
            if (cc > 0.01) {
                float ccSunGlint = pow(max(dot(R, L), 0.0), mix(280.0, 48.0, ccRough)) * (1.0 - shadow);
                vec3 ccEnv = envCol * 1.25 + uSunColor * ccSunGlint * uSunIntensity * 0.85;
                refl += ccEnv * ccFresnel * (1.0 - ccRough * 0.5);
            }
        }
        color = ambient + (direct + ccDirect) * mix(0.45, 1.0, contactAO) + refl * mix(0.25, 1.0, contactAO);
    } else {
        // Fast LOW-tier Blinn-Phong fallback
        vec3 H = normalize(V + L);
        float spec = pow(max(dot(N, H), 0.0), mix(48.0, 4.0, roughness)) * (1.0 - roughness) * 0.45;
        vec3 direct = (albedo * NdotL + vec3(spec)) * uSunColor * uSunIntensity * 0.45 * (1.0 - shadow);
        color = ambient + direct * mix(0.55, 1.0, contactAO);
    }

    // Headlight illumination on road & props
    if (uHeadlightsOn == 1) {
        vec3 hDir = normalize(uHeadlightDir);
        color += calcSpotlight(uHeadlightPosL, hDir, vWorldPos, N, albedo);
        color += calcSpotlight(uHeadlightPosR, hDir, vWorldPos, N, albedo);
    }

    // Streetlight point illumination
    if (uStreetLightCount > 0) {
        for (int i = 0; i < 4; i++) {
            if (i >= uStreetLightCount) break;
            vec3 toS = uStreetLightPos[i] - vWorldPos;
            float d = length(toS);
            if (d < 42.0) {
                vec3 sL = toS / max(d, 0.001);
                float att = 1.0 / (1.0 + 0.04 * d + 0.009 * d * d);
                float diff = max(dot(N, sL), 0.0);
                color += uStreetLightColor * albedo * diff * att * 4.0;
            }
        }
    }

    color += uEmissive;

    if (uUseToneMapping == 1) {
        color = acesToneMap(color * uExposure);
        color = pow(max(color, vec3(0.0)), vec3(1.0 / 2.2));
    } else {
        color = clamp(color * uExposure * 0.85, 0.0, 1.0);
        color = sqrt(max(color, vec3(0.0)));
    }

    if (uUseFog == 1) {
        vec3 viewVec = vWorldPos - uCameraPos;
        float dist = length(viewVec);
        vec3 viewDir = viewVec / max(dist, 0.001);
        vec3 sunDirN = normalize(uSunDir);

        // Swirling altitude-banded volumetric fog hugging valleys & mountain flanks
        float fogDrift = pFbm(vWorldPos.xz * 0.011 + vec2(uTime * 0.022, -uTime * 0.014));
        float valleyBand = exp(-max(vWorldPos.y - 2.0, 0.0) * 0.028);
        float rockMist = (uIsRock == 1) ? smoothstep(25.0, 180.0, dist) * (0.45 + fogDrift * 0.55) * valleyBand * 0.55 : 0.0;

        float baseFog = 1.0 - exp(-uFogDensity * dist);
        float heightFade = clamp(mix(1.0, 0.22, clamp(vWorldPos.y / 120.0, 0.0, 1.0)) * (0.78 + fogDrift * 0.42), 0.15, 1.25);
        float fogAmt = clamp(baseFog * heightFade + rockMist, 0.0, 1.0);

        // Mie forward scattering & crepuscular sun rays cutting through mountain mist
        float sunAlign = max(dot(viewDir, sunDirN), 0.0);
        float mieGlow = pow(sunAlign, 5.0) * 0.65 + pow(sunAlign, 24.0) * 0.55;
        vec2 rayCoord = vec2(atan(viewDir.z + 1e-5, viewDir.x + 1e-5) * 6.0, viewDir.y * 12.0 + uTime * 0.04);
        float shafts = pFbm(rayCoord * 1.45);
        float godRays = smoothstep(0.32, 0.88, shafts) * pow(sunAlign, 3.2) * smoothstep(35.0, 260.0, dist);

        vec3 volFogColor = mix(uFogColor, uSunColor * 1.18, clamp(mieGlow, 0.0, 0.78));
        color = mix(color, volFogColor, fogAmt);
        // Additive golden volumetric light shafts across distant mountains
        color += uSunColor * godRays * (0.38 + fogAmt * 0.42) * clamp(uSunIntensity * 0.42, 0.0, 1.0);
    }

    fragColor = vec4(color, alpha);
}
"""

    // -------------------------------------------------------------------------
    // Procedural Sky Dome Shader (gradient + sun/moon disk + clouds + stars)
    // -------------------------------------------------------------------------
    const val SKY_VERT = """#version 300 es
layout(location = 0) in vec3 aPos;
uniform mat4 uViewNoTrans;
uniform mat4 uProj;
out vec3 vDir;
void main() {
    vDir = aPos;
    vec4 p = uProj * uViewNoTrans * vec4(aPos, 1.0);
    gl_Position = p.xyww;
}
"""

    const val SKY_FRAG = """#version 300 es
precision highp float;
in vec3 vDir;

uniform vec3 uSkyTop;
uniform vec3 uSkyHorizon;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform float uCloudCoverage;
uniform float uStarVisibility;
uniform float uTime;

out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise2(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * noise2(p);
        p *= 2.03;
        a *= 0.5;
    }
    return v;
}

void main() {
    vec3 d = normalize(vDir);
    float h = clamp(d.y, 0.0, 1.0);
    vec3 col = mix(uSkyHorizon, uSkyTop, pow(h, 0.55));

    // Sun / moon glow, disk, and crepuscular horizon rays behind mountains
    vec3 sunN = normalize(uSunDir);
    float sunDot = max(dot(d, sunN), 0.0);
    col += uSunColor * pow(sunDot, 22.0) * 0.38;
    col += uSunColor * smoothstep(0.9982, 0.9994, sunDot) * 2.2;
    if (d.y > 0.0 && d.y < 0.68 && sunDot > 0.25) {
        float ang = atan(d.z - sunN.z + 1e-5, d.x - sunN.x + 1e-5);
        float fan = fbm(vec2(ang * 4.5, d.y * 2.2 - uTime * 0.015));
        float rays = smoothstep(0.38, 0.86, fan) * pow(sunDot, 4.0) * (1.0 - smoothstep(0.08, 0.66, d.y));
        col += uSunColor * rays * 0.42;
    }

    // Animated clouds above horizon
    if (d.y > 0.02 && uCloudCoverage > 0.05) {
        vec2 cuv = d.xz / (d.y + 0.22) * 1.6 + vec2(uTime * 0.012, uTime * 0.005);
        float cl = fbm(cuv);
        float mask = smoothstep(1.0 - uCloudCoverage * 0.78, 1.0 - uCloudCoverage * 0.12, cl);
        vec3 cloudCol = mix(uSkyHorizon * 0.85, vec3(0.96, 0.95, 0.93), clamp(sunDot * 0.6 + 0.4, 0.0, 1.0));
        col = mix(col, cloudCol, mask * smoothstep(0.02, 0.22, d.y) * 0.82);
    }

    // Night stars
    if (uStarVisibility > 0.01 && d.y > 0.05) {
        vec2 suv = floor((d.xz / (d.y + 0.15)) * 180.0);
        float st = hash21(suv);
        float twinkle = 0.75 + 0.25 * sin(uTime * 3.0 + st * 90.0);
        if (st > 0.994) {
            col += vec3(0.85, 0.90, 1.0) * twinkle * uStarVisibility * smoothstep(0.05, 0.35, d.y);
        }
    }

    fragColor = vec4(col, 1.0);
}
"""

    // -------------------------------------------------------------------------
    // Particle Shader (rain streaks, dust, tire smoke, exhaust)
    // Vertex layout: location 0 = pos (vec3), location 1 = color (vec4), location 2 = size (float)
    // -------------------------------------------------------------------------
    const val PARTICLE_VERT = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec4 aColor;
layout(location = 2) in float aSize;

uniform mat4 uMVP;
out vec4 vColor;

void main() {
    vec4 clip = uMVP * vec4(aPos, 1.0);
    gl_Position = clip;
    gl_PointSize = clamp(aSize / max(clip.w, 1.0), 1.5, 42.0);
    vColor = aColor;
}
"""

    const val PARTICLE_FRAG = """#version 300 es
precision mediump float;
in vec4 vColor;
out vec4 fragColor;

void main() {
    vec2 c = gl_PointCoord - vec2(0.5);
    float d = dot(c, c);
    if (d > 0.25) discard;
    float soft = smoothstep(0.25, 0.02, d);
    fragColor = vec4(vColor.rgb, vColor.a * soft);
}
"""

    // -------------------------------------------------------------------------
    // Tire Marks / Skid Decal Shader
    // -------------------------------------------------------------------------
    const val DECAL_VERT = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in float aAlpha;
uniform mat4 uMVP;
out float vAlpha;
void main() {
    gl_Position = uMVP * vec4(aPos, 1.0);
    vAlpha = aAlpha;
}
"""

    const val DECAL_FRAG = """#version 300 es
precision mediump float;
in float vAlpha;
out vec4 fragColor;
void main() {
    fragColor = vec4(0.05, 0.05, 0.06, vAlpha * 0.62);
}
"""

    // -------------------------------------------------------------------------
    // Fullscreen Camera Motion Blur Post-Process (car drawn sharp afterwards)
    // -------------------------------------------------------------------------
    const val MOTION_BLUR_VERT = """#version 300 es
layout(location = 0) in vec2 aPos;
out vec2 vUv;
void main() {
    vUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    const val MOTION_BLUR_FRAG = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform sampler2D uSceneTex;
uniform vec2 uBlurCenter;
uniform float uBlurStrength;
uniform int uBlurSamples;
uniform float uBloomStrength;
uniform int uFinalToneMap;
uniform float uFinalExposure;
out vec4 fragColor;

vec3 acesFilmic(vec3 x) {
    // Narkowicz ACES filmic curve for natural highlight roll-off and rich shadow contrast
    const float a = 2.51;
    const float b = 0.03;
    const float c = 2.43;
    const float d = 0.59;
    const float e = 0.14;
    return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
}

vec3 brightPass(vec3 c) {
    float lum = dot(c, vec3(0.2126, 0.7152, 0.0722));
    float k = smoothstep(0.68, 1.02, lum);
    return c * k;
}

void main() {
    vec3 base;
    if (uBlurStrength <= 0.005 || uBlurSamples <= 1) {
        base = texture(uSceneTex, vUv).rgb;
    } else {
        vec2 dir = vUv - uBlurCenter;
        float edgeMask = smoothstep(0.06, 0.65, length(dir));
        vec2 stepVec = dir * (uBlurStrength * edgeMask * 0.055) / float(uBlurSamples);
        vec3 acc = vec3(0.0);
        float total = 0.0;
        for (int i = 0; i < 8; i++) {
            if (i >= uBlurSamples) break;
            float t = float(i);
            float w = 1.0 - (t / float(uBlurSamples)) * 0.55;
            vec2 suv = clamp(vUv - stepVec * t, vec2(0.001), vec2(0.999));
            acc += texture(uSceneTex, suv).rgb * w;
            total += w;
        }
        base = acc / max(total, 0.001);
    }

    // Fast mobile 9-tap soft bloom halo around emissive flames, headlights, brake lights & sun
    if (uBloomStrength > 0.01) {
        vec3 bloom = vec3(0.0);
        vec2 r1 = vec2(0.006, 0.010);
        vec2 r2 = vec2(0.015, 0.025);
        bloom += brightPass(texture(uSceneTex, vUv).rgb) * 0.22;
        bloom += brightPass(texture(uSceneTex, clamp(vUv + vec2( r1.x, 0.0), 0.001, 0.999)).rgb) * 0.12;
        bloom += brightPass(texture(uSceneTex, clamp(vUv + vec2(-r1.x, 0.0), 0.001, 0.999)).rgb) * 0.12;
        bloom += brightPass(texture(uSceneTex, clamp(vUv + vec2(0.0,  r1.y), 0.001, 0.999)).rgb) * 0.12;
        bloom += brightPass(texture(uSceneTex, clamp(vUv + vec2(0.0, -r1.y), 0.001, 0.999)).rgb) * 0.12;
        bloom += brightPass(texture(uSceneTex, clamp(vUv + vec2( r2.x,  r2.y), 0.001, 0.999)).rgb) * 0.075;
        bloom += brightPass(texture(uSceneTex, clamp(vUv + vec2(-r2.x,  r2.y), 0.001, 0.999)).rgb) * 0.075;
        bloom += brightPass(texture(uSceneTex, clamp(vUv + vec2( r2.x, -r2.y), 0.001, 0.999)).rgb) * 0.075;
        bloom += brightPass(texture(uSceneTex, clamp(vUv + vec2(-r2.x, -r2.y), 0.001, 0.999)).rgb) * 0.075;
        base += bloom * uBloomStrength;
    }

    if (uFinalToneMap == 1) {
        // Convert back toward linear, apply final ACES filmic curve after bloom, balance saturation & encode sRGB
        vec3 lin = pow(max(base, vec3(0.0)), vec3(2.2)) * uFinalExposure;
        vec3 mapped = acesFilmic(lin);
        float luma = dot(mapped, vec3(0.2126, 0.7152, 0.0722));
        mapped = clamp(mix(vec3(luma), mapped, 1.08), 0.0, 1.0);
        base = pow(max(mapped, vec3(0.0)), vec3(1.0 / 2.2));
    }

    fragColor = vec4(clamp(base, 0.0, 1.0), 1.0);
}
"""
}
