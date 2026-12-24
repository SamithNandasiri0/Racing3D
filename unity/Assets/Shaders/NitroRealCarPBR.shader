Shader "NitroApex/RealCarPBR"
{
    Properties
    {
        _BaseMap ("Base Map (Diffuse)", 2D) = "white" {}
        _MetallicGlossMap ("ORM Map (R=AO, G=Roughness, B=Metallic)", 2D) = "white" {}
        _BumpMap ("Normal Map (OpenGL)", 2D) = "bump" {}
        _BumpScale ("Normal Scale", Range(0, 2)) = 1.0
        _BaseColor ("Base Color", Color) = (1, 1, 1, 1)
        _PaintTint ("Paint Tint", Color) = (1, 1, 1, 1)
        _PaintTintStrength ("Paint Tint Strength", Range(0, 1)) = 0.0
        _MetallicScale ("Metallic Scale", Range(0, 1.5)) = 1.0
        _RoughnessScale ("Roughness Scale", Range(0.1, 2.0)) = 0.85
        _Clearcoat ("Clearcoat Strength", Range(0, 1)) = 0.82
        _ClearcoatSmoothness ("Clearcoat Smoothness", Range(0.5, 1)) = 0.94
        _EnvReflectionStrength ("HDRI Reflection Boost", Range(0, 2.5)) = 1.25
        _FresnelPower ("Fresnel Power", Range(1, 8)) = 4.2
        _FinishType ("Finish 0=Metallic 1=Chrome 2=Chameleon", Float) = 0
        _FlakeIntensity ("Metallic Flake Sparkle", Range(0, 1)) = 0.35
        _GroundAO ("Ground Rocker AO", Range(0, 1)) = 0.18
        _EmissionColor ("Emission Color", Color) = (0, 0, 0, 0)
    }

    SubShader
    {
        Tags { "RenderType"="Opaque" "RenderPipeline"="UniversalPipeline" "Queue"="Geometry" }
        LOD 300

        Pass
        {
            Name "ForwardLit"
            Tags { "LightMode"="UniversalForward" }
            Cull Back
            ZWrite On

            HLSLPROGRAM
            #pragma vertex vert
            #pragma fragment frag
            #pragma multi_compile _ _MAIN_LIGHT_SHADOWS _MAIN_LIGHT_SHADOWS_CASCADE _MAIN_LIGHT_SHADOWS_SCREEN
            #pragma multi_compile _ _SHADOWS_SOFT _SHADOWS_SOFT_LOW _SHADOWS_SOFT_MEDIUM _SHADOWS_SOFT_HIGH
            #pragma multi_compile _ _ADDITIONAL_LIGHTS_VERTEX _ADDITIONAL_LIGHTS
            #pragma multi_compile_fog
            #pragma target 3.0

            #include "Packages/com.unity.render-pipelines.universal/ShaderLibrary/Core.hlsl"
            #include "Packages/com.unity.render-pipelines.universal/ShaderLibrary/Lighting.hlsl"

            TEXTURE2D(_BaseMap);
            SAMPLER(sampler_BaseMap);
            TEXTURE2D(_MetallicGlossMap);
            SAMPLER(sampler_MetallicGlossMap);
            TEXTURE2D(_BumpMap);
            SAMPLER(sampler_BumpMap);

            CBUFFER_START(UnityPerMaterial)
                float4 _BaseMap_ST;
                half4 _BaseColor;
                half4 _PaintTint;
                half _PaintTintStrength;
                half _BumpScale;
                half _MetallicScale;
                half _RoughnessScale;
                half _Clearcoat;
                half _ClearcoatSmoothness;
                half _EnvReflectionStrength;
                half _FresnelPower;
                half _FinishType;
                half _FlakeIntensity;
                half _GroundAO;
                half4 _EmissionColor;
            CBUFFER_END

            struct Attributes
            {
                float4 positionOS : POSITION;
                float3 normalOS : NORMAL;
                float4 tangentOS : TANGENT;
                float2 uv : TEXCOORD0;
            };

            struct Varyings
            {
                float4 positionCS : SV_POSITION;
                float3 positionWS : TEXCOORD0;
                float3 normalWS : TEXCOORD1;
                float4 tangentWS : TEXCOORD2;
                float2 uv : TEXCOORD3;
                float fogCoord : TEXCOORD4;
            };

            Varyings vert(Attributes IN)
            {
                Varyings OUT;
                VertexPositionInputs posInputs = GetVertexPositionInputs(IN.positionOS.xyz);
                VertexNormalInputs normInputs = GetVertexNormalInputs(IN.normalOS, IN.tangentOS);
                OUT.positionCS = posInputs.positionCS;
                OUT.positionWS = posInputs.positionWS;
                OUT.normalWS = normInputs.normalWS;
                OUT.tangentWS = float4(normInputs.tangentWS, IN.tangentOS.w);
                OUT.uv = TRANSFORM_TEX(IN.uv, _BaseMap);
                OUT.fogCoord = ComputeFogFactor(posInputs.positionCS.z);
                return OUT;
            }

            half PaintBodyMask(half3 baseRgb, half roughness)
            {
                half lum = dot(baseRgb, half3(0.299h, 0.587h, 0.114h));
                half maxC = max(baseRgb.r, max(baseRgb.g, baseRgb.b));
                half minC = min(baseRgb.r, min(baseRgb.g, baseRgb.b));
                half sat = (maxC - minC) / max(maxC, 0.001h);
                // Keep very dark tires, window seals, grilles, vents, and bright chrome untouched
                half bodyMask = smoothstep(0.06h, 0.24h, lum) * (1.0h - smoothstep(0.86h, 0.99h, lum));
                half glossMask = smoothstep(0.88h, 0.30h, roughness);
                return saturate(bodyMask * max(glossMask, smoothstep(0.18h, 0.55h, sat)));
            }

            half3 BlendPaintHueSelective(half3 baseRgb, half3 tintRgb, half strength, half roughness, out half mask)
            {
                mask = PaintBodyMask(baseRgb, roughness);
                if (strength <= 0.001h) return baseRgb;
                half lum = dot(baseRgb, half3(0.299h, 0.587h, 0.114h));
                half3 tinted = tintRgb * lerp(lum * 1.15h, max(lum, 0.12h) * 1.25h, 0.35h);
                return lerp(baseRgb, tinted, saturate(mask * strength));
            }

            half FlakeHash(float3 p)
            {
                return frac(sin(dot(p, float3(12.9898, 78.233, 37.719))) * 43758.5453);
            }

            half4 frag(Varyings IN) : SV_Target
            {
                half4 baseSample = SAMPLE_TEXTURE2D(_BaseMap, sampler_BaseMap, IN.uv) * _BaseColor;
                half3 orm = SAMPLE_TEXTURE2D(_MetallicGlossMap, sampler_MetallicGlossMap, IN.uv).rgb;
                half ao = saturate(lerp(1.0h, orm.r, 0.85h));
                half roughness = saturate(orm.g * _RoughnessScale);
                half metallic = saturate(orm.b * _MetallicScale);

                half bodyMask;
                half3 albedo = BlendPaintHueSelective(baseSample.rgb, _PaintTint.rgb, _PaintTintStrength, roughness, bodyMask);

                // glTFast embedded JPEG normal maps store RGB OpenGL normals directly (A=1.0), NOT Unity DXT5nm (AG)
                half4 rawN = SAMPLE_TEXTURE2D(_BumpMap, sampler_BumpMap, IN.uv);
                half2 nXY = (rawN.rg * 2.0h - 1.0h) * _BumpScale;
                half nZ = sqrt(saturate(1.0h - dot(nXY, nXY)));
                half3 normalTS = half3(nXY, nZ);
                half3 nWS = normalize(IN.normalWS);
                half tLen = length(IN.tangentWS.xyz);
                half3 tWS = tLen > 0.001h ? (IN.tangentWS.xyz / tLen) : half3(1.0h, 0.0h, 0.0h);
                tWS = normalize(tWS - nWS * dot(nWS, tWS));
                half3 bWS = cross(nWS, tWS) * IN.tangentWS.w;
                half3x3 tbn = half3x3(tWS, bWS, nWS);
                half3 normalWS = tLen > 0.001h ? normalize(mul(normalTS, tbn)) : nWS;

                half3 viewDirWS = normalize(GetWorldSpaceViewDir(IN.positionWS));
                half ndotv = saturate(dot(normalWS, viewDirWS));

                // Exotic automotive paint finishes (0=Metallic Flake, 1=Liquid Chrome/24K Gold, 2=Chameleon Iridescent)
                int finish = (int)round(_FinishType);
                half flakeGlint = 0.0h;
                if (bodyMask > 0.01h)
                {
                    if (finish == 2)
                    {
                        half3 targetPaint = _PaintTintStrength > 0.01h ? _PaintTint.rgb : albedo;
                        float phase = saturate(1.0 - ndotv) * 3.14159;
                        half3 spectrum = 0.5h + 0.5h * cos(phase + half3(0.0h, 2.094h, 4.188h));
                        half3 irid = lerp(targetPaint, spectrum * 0.95h + 0.08h, 0.72h);
                        half shift = saturate(pow(1.0h - ndotv, 1.35h));
                        albedo = lerp(albedo, irid, shift * bodyMask * 0.92h);
                        roughness = lerp(roughness, min(roughness, 0.14h), bodyMask);
                        metallic = lerp(metallic, max(metallic, 0.72h), bodyMask);
                    }
                    else if (finish == 1)
                    {
                        metallic = lerp(metallic, 0.95h, bodyMask);
                        roughness = lerp(roughness, 0.08h, bodyMask);
                    }
                    else
                    {
                        roughness = lerp(roughness, max(0.14h, roughness * 0.55h), bodyMask);
                        half flk = FlakeHash(floor(IN.positionWS * 190.0));
                        flakeGlint = smoothstep(0.84h, 1.0h, flk) * _FlakeIntensity * bodyMask * (0.25h + 0.75h * ndotv);
                    }
                }

                // Elevation-safe gentle ground rocker AO (preserves clear silhouette on dark roads)
                float3 objOriginWS = float3(UNITY_MATRIX_M._m03, UNITY_MATRIX_M._m13, UNITY_MATRIX_M._m23);
                float3 objUpWS = normalize(float3(UNITY_MATRIX_M._m01, UNITY_MATRIX_M._m11, UNITY_MATRIX_M._m21) + float3(0, 1e-5, 0));
                float localHeight = dot(IN.positionWS - objOriginWS, objUpWS);
                half groundAO = lerp(1.0h - _GroundAO, 1.0h, (half)smoothstep(0.01, 0.28, localHeight));
                half safeAO = max(ao, 0.48h);
                half combinedAO = safeAO * groundAO;

                half smoothness = saturate(1.0h - roughness);

                InputData inputData = (InputData)0;
                inputData.positionWS = IN.positionWS;
                inputData.normalWS = normalWS;
                inputData.viewDirectionWS = viewDirWS;
                inputData.shadowCoord = TransformWorldToShadowCoord(IN.positionWS);
                inputData.fogCoord = IN.fogCoord;
                inputData.bakedGI = max(SampleSH(normalWS), half3(0.09h, 0.10h, 0.12h)) * max(groundAO, 0.76h);
                inputData.normalizedScreenSpaceUV = GetNormalizedScreenSpaceUV(IN.positionCS);

                SurfaceData surfaceData = (SurfaceData)0;
                surfaceData.albedo = albedo;
                surfaceData.metallic = metallic;
                surfaceData.specular = half3(0.04h, 0.04h, 0.04h);
                surfaceData.smoothness = smoothness;
                surfaceData.normalTS = normalTS;
                surfaceData.emission = _EmissionColor.rgb;
                surfaceData.occlusion = combinedAO;
                surfaceData.alpha = 1.0h;

                half4 lit = UniversalFragmentPBR(inputData, surfaceData);

                // Dual-lobe crisp automotive clearcoat Fresnel reflection from HDRI + Track ReflectionProbe
                half fresnel = pow(1.0h - ndotv, _FresnelPower);
                half coatMask = _Clearcoat * smoothstep(0.08h, 0.35h, smoothness);
                half3 reflDir = reflect(-viewDirWS, normalWS);
                half horizonOcc = saturate(1.0h + dot(reflDir, normalWS));
                horizonOcc = lerp(0.35h, 1.0h, horizonOcc * horizonOcc);
                half coatRough = 0.055h;
                half3 envSpec = GlossyEnvironmentReflection(reflDir, IN.positionWS, coatRough, combinedAO * horizonOcc);
                lit.rgb += envSpec * ((0.18h + fresnel * 0.82h) * coatMask * _EnvReflectionStrength * 0.56h);

                // Crisp clearcoat sun highlight + subtle metallic micro-flake sparkle
                Light mainLight = GetMainLight(inputData.shadowCoord);
                half3 halfVec = normalize(mainLight.direction + viewDirWS);
                half ndoth = saturate(dot(normalWS, halfVec));
                half atten = mainLight.shadowAttenuation * mainLight.distanceAttenuation;
                half coatSpec = pow(ndoth, 220.0h) * atten;
                half broadFlake = pow(ndoth, 28.0h) * atten * flakeGlint * 0.45h;
                lit.rgb += mainLight.color * (coatSpec * coatMask * 0.44h + broadFlake * albedo);

                lit.rgb = MixFog(lit.rgb, IN.fogCoord);
                return half4(lit.rgb, 1.0h);
            }
            ENDHLSL
        }

        Pass
        {
            Name "ShadowCaster"
            Tags { "LightMode"="ShadowCaster" }
            ZWrite On
            ZTest LEqual
            ColorMask 0
            Cull Back

            HLSLPROGRAM
            #pragma vertex ShadowPassVertex
            #pragma fragment ShadowPassFragment
            #include "Packages/com.unity.render-pipelines.universal/Shaders/LitInput.hlsl"
            #include "Packages/com.unity.render-pipelines.universal/Shaders/ShadowCasterPass.hlsl"
            ENDHLSL
        }

        Pass
        {
            Name "DepthOnly"
            Tags { "LightMode"="DepthOnly" }
            ZWrite On
            ColorMask R
            Cull Back

            HLSLPROGRAM
            #pragma vertex DepthOnlyVertex
            #pragma fragment DepthOnlyFragment
            #include "Packages/com.unity.render-pipelines.universal/Shaders/LitInput.hlsl"
            #include "Packages/com.unity.render-pipelines.universal/Shaders/DepthOnlyPass.hlsl"
            ENDHLSL
        }
    }
    FallBack "Universal Render Pipeline/Lit"
}
