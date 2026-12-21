Shader "Universal Render Pipeline/NitroSupercar"
{
    Properties
    {
        _PaintColor ("Paint Color", Color) = (0.0, 0.898, 1.0, 1.0)
        _AccentColor ("Accent / Fresnel Rim", Color) = (0.0, 0.94, 1.0, 1.0)
        _FinishType ("Finish Type (0=Metal,1=Chrome/Gold,2=Chameleon)", Float) = 0
        _Smoothness ("Clearcoat Smoothness", Range(0.1, 1.0)) = 0.88
        _Metallic ("Metallic", Range(0.0, 1.0)) = 0.72
        _EmissionColor ("Emission Color", Color) = (0, 0, 0, 1)
        _RimPower ("Fresnel Rim Power", Range(1.0, 8.0)) = 3.2
        _RimIntensity ("Fresnel Rim Intensity", Range(0.0, 2.0)) = 0.55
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
                float fogFactor : TEXCOORD2;
            };

            Varyings vert(Attributes IN)
            {
                Varyings OUT;
                VertexPositionInputs posInputs = GetVertexPositionInputs(IN.positionOS.xyz);
                VertexNormalInputs normInputs = GetVertexNormalInputs(IN.normalOS);
                OUT.positionHCS = posInputs.positionCS;
                OUT.worldPos = posInputs.positionWS;
                OUT.worldNormal = normalize(normInputs.normalWS);
                OUT.fogFactor = ComputeFogFactor(posInputs.positionCS.z);
                return OUT;
            }

            float3 ChameleonShift(float3 baseCol, float ndotv)
            {
                float phase = saturate(1.0 - ndotv) * 4.71239; // 1.5 * PI
                float3 shift = 0.5 + 0.5 * cos(phase + float3(0.0, 2.094, 4.188));
                return lerp(baseCol, shift * 1.15, saturate(pow(1.0 - ndotv, 1.35)));
            }

            half4 frag(Varyings IN) : SV_Target
            {
                float3 N = normalize(IN.worldNormal);
                float3 V = normalize(GetCameraPositionWS() - IN.worldPos);
                float ndotv = saturate(dot(N, V));
                float fresnel = pow(1.0 - ndotv, _RimPower);

                float3 albedo = _PaintColor.rgb;
                float metallic = _Metallic;
                float smooth = _Smoothness;
                float rimBoost = _RimIntensity;

                if (_FinishType > 1.5)
                {
                    // Iridescent Chameleon wrap
                    albedo = ChameleonShift(albedo, ndotv);
                    metallic = max(metallic, 0.86);
                    smooth = max(smooth, 0.94);
                    rimBoost = max(rimBoost, 0.95);
                }
                else if (_FinishType > 0.5)
                {
                    // Liquid Gold / Chrome mirror finish
                    albedo = lerp(albedo, albedo * 1.25 + float3(0.18, 0.16, 0.12), fresnel * 0.65);
                    metallic = 0.96;
                    smooth = 0.97;
                    rimBoost = max(rimBoost, 0.85);
                }

                float4 shadowCoord = TransformWorldToShadowCoord(IN.worldPos);
                Light mainLight = GetMainLight(shadowCoord);
                float3 L = normalize(mainLight.direction);
                float3 H = normalize(L + V);

                float ndotl = saturate(dot(N, L));
                float shadow = mainLight.shadowAttenuation * mainLight.distanceAttenuation;

                // Cool/warm trilight ambient hemisphere
                float upFactor = N.y * 0.5 + 0.5;
                float3 ambient = lerp(unity_AmbientGround.rgb, unity_AmbientSky.rgb, upFactor);
                ambient = lerp(ambient, unity_AmbientEquator.rgb, 1.0 - abs(N.y));

                // Diffuse
                float3 diffColor = albedo * (1.0 - metallic * 0.65);
                float3 diffuse = diffColor * (ambient * 0.85 + mainLight.color * ndotl * shadow);

                // Dual-lobe specular (broad metallic base + tight clearcoat highlight)
                float specPowerBase = exp2(5.0 + smooth * 4.5);
                float specPowerCoat = exp2(8.0 + smooth * 4.0);
                float specBase = pow(saturate(dot(N, H)), specPowerBase) * ndotl * shadow;
                float specCoat = pow(saturate(dot(N, H)), specPowerCoat) * ndotl * shadow;
                float3 specTint = lerp(float3(1.0, 1.0, 1.0), albedo, metallic * 0.72);
                float3 specular = mainLight.color * (specTint * specBase * 0.85 + specCoat * 1.25);

                // Procedural studio/horizon fake reflection strip (crisp supercar curves)
                float3 R = reflect(-V, N);
                float skyMask = smoothstep(-0.15, 0.65, R.y);
                float stripMask = smoothstep(0.08, 0.24, R.y) * smoothstep(0.46, 0.24, R.y);
                float3 envRefl = lerp(unity_AmbientGround.rgb * 0.9, unity_AmbientSky.rgb * 1.6 + float3(0.18, 0.24, 0.36), skyMask);
                envRefl += float3(0.75, 0.90, 1.0) * stripMask * smooth * 0.85;
                float envStrength = lerp(0.16, 0.85, fresnel) * lerp(0.35, 1.0, metallic);

                float3 rim = _AccentColor.rgb * fresnel * rimBoost;
                float3 color = diffuse + specular + envRefl * specTint * envStrength + rim + _EmissionColor.rgb;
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
