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

            half3 BlendPaintHueSelective(half3 baseRgb, half3 tintRgb, half strength, half roughness)
            {
                if (strength <= 0.001h) return baseRgb;
                half lum = dot(baseRgb, half3(0.299h, 0.587h, 0.114h));
                half maxC = max(baseRgb.r, max(baseRgb.g, baseRgb.b));
                half minC = min(baseRgb.r, min(baseRgb.g, baseRgb.b));
                half sat = (maxC - minC) / max(maxC, 0.001h);

                // Keep very dark tires, window seals, grilles, vents, and bright chrome untouched
                half bodyMask = smoothstep(0.06h, 0.24h, lum) * (1.0h - smoothstep(0.86h, 0.99h, lum));
                // Favor glossy painted panels over rough matte rubber/plastics
                half glossMask = smoothstep(0.88h, 0.30h, roughness);
                half mask = bodyMask * max(glossMask, smoothstep(0.18h, 0.55h, sat));

                half3 tinted = tintRgb * lerp(lum * 1.15h, max(lum, 0.12h) * 1.25h, 0.35h);
                return lerp(baseRgb, tinted, saturate(mask * strength));
            }

            half4 frag(Varyings IN) : SV_Target
            {
                half4 baseSample = SAMPLE_TEXTURE2D(_BaseMap, sampler_BaseMap, IN.uv) * _BaseColor;
                half3 orm = SAMPLE_TEXTURE2D(_MetallicGlossMap, sampler_MetallicGlossMap, IN.uv).rgb;
                half ao = saturate(lerp(1.0h, orm.r, 0.85h));
                half roughness = saturate(orm.g * _RoughnessScale);
                half metallic = saturate(orm.b * _MetallicScale);

                half3 albedo = BlendPaintHueSelective(baseSample.rgb, _PaintTint.rgb, _PaintTintStrength, roughness);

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
                half smoothness = saturate(1.0h - roughness);

                InputData inputData = (InputData)0;
                inputData.positionWS = IN.positionWS;
                inputData.normalWS = normalWS;
                inputData.viewDirectionWS = viewDirWS;
                inputData.shadowCoord = TransformWorldToShadowCoord(IN.positionWS);
                inputData.fogCoord = IN.fogCoord;
                inputData.bakedGI = SampleSH(normalWS);
                inputData.normalizedScreenSpaceUV = GetNormalizedScreenSpaceUV(IN.positionCS);

                SurfaceData surfaceData = (SurfaceData)0;
                surfaceData.albedo = albedo;
                surfaceData.metallic = metallic;
                surfaceData.specular = half3(0.04h, 0.04h, 0.04h);
                surfaceData.smoothness = smoothness;
                surfaceData.normalTS = normalTS;
                surfaceData.emission = _EmissionColor.rgb;
                surfaceData.occlusion = ao;
                surfaceData.alpha = 1.0h;

                half4 lit = UniversalFragmentPBR(inputData, surfaceData);

                // Automotive clearcoat Fresnel reflection from 2K HDRI
                half ndotv = saturate(dot(normalWS, viewDirWS));
                half fresnel = pow(1.0h - ndotv, _FresnelPower);
                half coatMask = _Clearcoat * smoothstep(0.08h, 0.35h, smoothness);
                half3 reflDir = reflect(-viewDirWS, normalWS);
                half3 envSpec = GlossyEnvironmentReflection(reflDir, IN.positionWS, 1.0h - _ClearcoatSmoothness, ao);
                lit.rgb += envSpec * (fresnel * coatMask * _EnvReflectionStrength * 0.42h);

                // Subtle clearcoat sun highlight
                Light mainLight = GetMainLight(inputData.shadowCoord);
                half3 halfVec = normalize(mainLight.direction + viewDirWS);
                half ndoth = saturate(dot(normalWS, halfVec));
                half coatSpec = pow(ndoth, 180.0h) * mainLight.shadowAttenuation * mainLight.distanceAttenuation;
                lit.rgb += mainLight.color * coatSpec * coatMask * 0.36h;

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
