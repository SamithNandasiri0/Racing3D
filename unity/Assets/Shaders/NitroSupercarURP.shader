Shader "Universal Render Pipeline/NitroSupercar"
{
    Properties
    {
        _PaintColor ("Paint Color", Color) = (0.78, 0.82, 0.86, 1.0)
        _AccentColor ("Accent / Optional Rim", Color) = (0.22, 0.74, 0.97, 1.0)
        _FinishType ("Finish Type (0=Metallic,1=Chrome/Glass/Gold,2=Chameleon)", Float) = 0
        _Smoothness ("Clearcoat Smoothness", Range(0.1, 1.0)) = 0.92
        _Metallic ("Metallic", Range(0.0, 1.0)) = 0.78
        _EmissionColor ("Emission Color", Color) = (0, 0, 0, 1)
        _RimPower ("Fresnel Rim Power", Range(1.0, 8.0)) = 4.2
        _RimIntensity ("Subtle Accent Rim Intensity", Range(0.0, 2.0)) = 0.08
        _FlakeStrength ("Metallic Micro-Flake Strength", Range(0.0, 0.25)) = 0.07
    }

    SubShader
    {
        Tags
        {
            "RenderType" = "Opaque"
            "RenderPipeline" = "UniversalPipeline"
            "Queue" = "Geometry"
        }

        Pass
        {
            Name "ForwardLit"
            Tags { "LightMode" = "UniversalForward" }

            HLSLPROGRAM
            #pragma vertex vert
            #pragma fragment frag
            #pragma multi_compile _ _MAIN_LIGHT_SHADOWS _MAIN_LIGHT_SHADOWS_CASCADE
            #pragma multi_compile _ _ADDITIONAL_LIGHTS_VERTEX _ADDITIONAL_LIGHTS
            #pragma multi_compile _ _SHADOWS_SOFT
            #pragma multi_compile_fog

            #include "Packages/com.unity.render-pipelines.universal/ShaderLibrary/Core.hlsl"
            #include "Packages/com.unity.render-pipelines.universal/ShaderLibrary/Lighting.hlsl"

            CBUFFER_START(UnityPerMaterial)
                float4 _PaintColor;
                float4 _AccentColor;
                float _FinishType;
                float _Smoothness;
                float _Metallic;
                float4 _EmissionColor;
                float _RimPower;
                float _RimIntensity;
                float _FlakeStrength;
            CBUFFER_END

            struct Attributes
            {
                float4 positionOS : POSITION;
                float3 normalOS : NORMAL;
            };

            struct Varyings
            {
                float4 positionHCS : SV_POSITION;
                float3 worldPos : TEXCOORD0;
                float3 worldNormal : TEXCOORD1;
                float3 objPos : TEXCOORD2;
                float fogFactor : TEXCOORD3;
            };

            Varyings vert(Attributes IN)
            {
                Varyings OUT;
                VertexPositionInputs posInputs = GetVertexPositionInputs(IN.positionOS.xyz);
                VertexNormalInputs normInputs = GetVertexNormalInputs(IN.normalOS);
                OUT.positionHCS = posInputs.positionCS;
                OUT.worldPos = posInputs.positionWS;
                OUT.worldNormal = normalize(normInputs.normalWS);
                OUT.objPos = IN.positionOS.xyz;
                OUT.fogFactor = ComputeFogFactor(posInputs.positionCS.z);
                return OUT;
            }

            float FlakeHash(float3 p)
            {
                p = frac(p * 0.3183099 + float3(0.1, 0.2, 0.3));
                p *= 17.0;
                return frac(p.x * p.y * p.z * (p.x + p.y + p.z));
            }

            float3 ChameleonShift(float3 baseCol, float ndotv)
            {
                float phase = saturate(1.0 - ndotv) * 4.71239;
                float3 shift = 0.5 + 0.5 * cos(phase + float3(0.0, 2.094, 4.188));
                return lerp(baseCol, shift * 0.92, saturate(pow(1.0 - ndotv, 1.45)));
            }

            half4 frag(Varyings IN) : SV_Target
            {
                float3 N = normalize(IN.worldNormal);
                float3 V = normalize(GetCameraPositionWS() - IN.worldPos);
                float ndotv = saturate(dot(N, V));

                float3 albedo = _PaintColor.rgb;
                float metallic = _Metallic;
                float smooth = _Smoothness;
                float coatWeight = 0.90;

                if (_FinishType > 1.5)
                {
                    albedo = ChameleonShift(albedo, ndotv);
                    metallic = max(metallic, 0.88);
                    smooth = max(smooth, 0.95);
                    coatWeight = 1.0;
                }
                else if (_FinishType > 0.5)
                {
                    // Mirror chrome / automotive obsidian glass / forged gold
                    albedo = lerp(albedo, albedo * 1.15, pow(1.0 - ndotv, 3.0) * 0.45);
                    metallic = max(metallic, 0.92);
                    smooth = max(smooth, 0.97);
                    coatWeight = 1.0;
                }

                // Subtle automotive metallic micro-flake sparkle
                float flake = FlakeHash(floor(IN.objPos * 260.0)) * 2.0 - 1.0;
                float flakeMask = metallic * _FlakeStrength * (1.0 - smoothstep(0.65, 1.0, abs(dot(N, V))));
                float3 Nflake = normalize(N + float3(flake, -flake * 0.6, flake * 0.8) * flakeMask);

                // Ground-facing + elevation-safe rocker panel ambient occlusion (works on tracks below y=0)
                float3 objOriginWS = float3(UNITY_MATRIX_M._m03, UNITY_MATRIX_M._m13, UNITY_MATRIX_M._m23);
                float3 objUpWS = normalize(float3(UNITY_MATRIX_M._m01, UNITY_MATRIX_M._m11, UNITY_MATRIX_M._m21) + float3(0, 1e-5, 0));
                float localHeight = dot(IN.worldPos - objOriginWS, objUpWS);
                float heightAO = lerp(0.78, 1.0, smoothstep(0.02, 0.32, localHeight));
                float groundAO = lerp(0.62, 1.0, smoothstep(-0.35, 0.38, N.y)) * heightAO;

                float4 shadowCoord = TransformWorldToShadowCoord(IN.worldPos);
                Light mainLight = GetMainLight(shadowCoord);
                float3 L = normalize(mainLight.direction);
                float3 H = normalize(L + V);
                float ndotl = saturate(dot(N, L));
                float shadow = mainLight.shadowAttenuation * mainLight.distanceAttenuation;

                // Trilight environment diffuse
                float upFactor = N.y * 0.5 + 0.5;
                float3 ambient = lerp(unity_AmbientGround.rgb, unity_AmbientSky.rgb, upFactor);
                ambient = lerp(ambient, unity_AmbientEquator.rgb, 1.0 - abs(N.y)) * groundAO;

                float3 diffColor = albedo * (1.0 - metallic * 0.72);
                float3 diffuse = diffColor * (ambient * 0.75 + mainLight.color * ndotl * shadow * 1.05);

                // Additional local studio / street lights
                #ifdef _ADDITIONAL_LIGHTS
                uint addCount = GetAdditionalLightsCount();
                for (uint i = 0u; i < addCount; ++i)
                {
                    Light al = GetAdditionalLight(i, IN.worldPos);
                    float aNdotL = saturate(dot(N, normalize(al.direction)));
                    float3 aH = normalize(normalize(al.direction) + V);
                    float aAtten = al.distanceAttenuation * al.shadowAttenuation;
                    float aSpec = pow(saturate(dot(N, aH)), exp2(7.0 + smooth * 4.5)) * aNdotL * aAtten;
                    diffuse += diffColor * al.color * (aNdotL * aAtten * 0.75);
                    diffuse += al.color * aSpec * coatWeight * 0.55;
                }
                #endif

                // Dual-lobe automotive specular (broad metallic basecoat + razor clearcoat highlight)
                float basePow = exp2(4.5 + smooth * 4.2);
                float coatPow = exp2(8.5 + smooth * 3.8);
                float specBase = pow(saturate(dot(Nflake, H)), basePow) * ndotl * shadow;
                float specCoat = pow(saturate(dot(N, H)), coatPow) * ndotl * shadow;
                float3 specTint = lerp(float3(1.0, 1.0, 1.0), albedo, metallic * 0.78);
                float3 specular = mainLight.color * (specTint * specBase * 0.65 + specCoat * 1.35 * coatWeight);

                // Real URP ReflectionProbe / Skybox environment reflections with horizon specular occlusion
                float3 R = reflect(-V, N);
                float envRough = saturate(1.0 - smooth);
                float horizonOcc = saturate(1.0 + dot(R, N));
                horizonOcc *= horizonOcc;
                float3 envBase = GlossyEnvironmentReflection(R, IN.worldPos, envRough * 0.55 + 0.05, groundAO * horizonOcc);
                float3 envCoat = GlossyEnvironmentReflection(R, IN.worldPos, envRough * 0.14 + 0.015, groundAO * horizonOcc);

                // Physical Schlick Fresnel (clearcoat F0 = 0.04, metallic base F0 tinted)
                float fresnelCoat = 0.04 + 0.96 * pow(1.0 - ndotv, 5.0);
                float fresnelBase = lerp(0.04, 1.0, metallic) + (1.0 - lerp(0.04, 1.0, metallic)) * pow(1.0 - ndotv, 4.0);
                float3 envRefl = envBase * specTint * fresnelBase * (0.45 + 0.55 * metallic)
                               + envCoat * fresnelCoat * coatWeight * 1.15;

                // Subtle optional accent rim (kept restrained so paint looks photorealistic)
                float rimFres = pow(1.0 - ndotv, _RimPower);
                float3 rim = _AccentColor.rgb * rimFres * _RimIntensity;

                float3 color = diffuse + specular + envRefl + rim + _EmissionColor.rgb;
                color = MixFog(color, IN.fogFactor);
                return half4(color, 1.0);
            }
            ENDHLSL
        }

        UsePass "Universal Render Pipeline/Lit/ShadowCaster"
        UsePass "Universal Render Pipeline/Lit/DepthOnly"
    }
    FallBack "Universal Render Pipeline/Lit"
}
