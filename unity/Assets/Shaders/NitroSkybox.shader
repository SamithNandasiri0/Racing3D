Shader "NitroApex/Skybox"
{
    Properties
    {
        _ZenithColor ("Zenith Color", Color) = (0.04, 0.08, 0.18, 1.0)
        _HorizonColor ("Horizon Color", Color) = (0.36, 0.24, 0.22, 1.0)
        _GroundColor ("Ground Color", Color) = (0.03, 0.035, 0.05, 1.0)
        _SunColor ("Sun Glow Color", Color) = (1.0, 0.80, 0.56, 1.0)
        _SunDirection ("Sun Direction", Vector) = (-0.45, 0.22, 0.86, 0.0)
        _HorizonGlow ("Horizon Band Glow", Range(0.0, 2.0)) = 0.85
    }

    SubShader
    {
        Tags { "Queue" = "Background" "RenderType" = "Background" "PreviewType" = "Skybox" }
        Cull Off
        ZWrite Off

        Pass
        {
            HLSLPROGRAM
            #pragma vertex vert
            #pragma fragment frag
            #include "Packages/com.unity.render-pipelines.universal/ShaderLibrary/Core.hlsl"

            CBUFFER_START(UnityPerMaterial)
                float4 _ZenithColor;
                float4 _HorizonColor;
                float4 _GroundColor;
                float4 _SunColor;
                float4 _SunDirection;
                float _HorizonGlow;
            CBUFFER_END

            struct Attributes
            {
                float4 positionOS : POSITION;
            };

            struct Varyings
            {
                float4 positionHCS : SV_POSITION;
                float3 dir : TEXCOORD0;
            };

            float Hash21(float2 p)
            {
                p = frac(p * float2(123.34, 456.21));
                p += dot(p, p + 45.32);
                return frac(p.x * p.y);
            }

            float Noise2D(float2 p)
            {
                float2 i = floor(p);
                float2 f = frac(p);
                f = f * f * (3.0 - 2.0 * f);
                float a = Hash21(i);
                float b = Hash21(i + float2(1.0, 0.0));
                float c = Hash21(i + float2(0.0, 1.0));
                float d = Hash21(i + float2(1.0, 1.0));
                return lerp(lerp(a, b, f.x), lerp(c, d, f.x), f.y);
            }

            float Fbm(float2 p)
            {
                float sum = 0.0;
                float amp = 0.5;
                for (int i = 0; i < 4; i++)
                {
                    sum += Noise2D(p) * amp;
                    p = p * 2.06 + float2(7.3, 13.1);
                    amp *= 0.5;
                }
                return sum;
            }

            Varyings vert(Attributes IN)
            {
                Varyings OUT;
                OUT.positionHCS = TransformObjectToHClip(IN.positionOS.xyz);
                OUT.dir = IN.positionOS.xyz;
                return OUT;
            }

            half4 frag(Varyings IN) : SV_Target
            {
                float3 d = normalize(IN.dir);
                float h = d.y;
                float3 sky = h >= 0.0
                    ? lerp(_HorizonColor.rgb, _ZenithColor.rgb, pow(saturate(h), 0.52))
                    : lerp(_HorizonColor.rgb, _GroundColor.rgb, pow(saturate(-h), 0.42));

                float3 sunDir = normalize(_SunDirection.xyz);
                float sunDot = saturate(dot(d, sunDir));

                // Rayleigh / Mie horizon atmospheric haze
                float horizonBand = exp(-abs(h) * 8.5) * _HorizonGlow;
                sky += lerp(_HorizonColor.rgb, _SunColor.rgb, sunDot * 0.65) * horizonBand * 0.35;

                // Crisp atmospheric sun halo & disc
                sky += _SunColor.rgb * pow(sunDot, 12.0) * 0.42;
                sky += _SunColor.rgb * pow(sunDot, 420.0) * 3.2;

                // Realistic layered atmospheric clouds above horizon
                if (h > 0.015)
                {
                    float2 cloudUV = d.xz / (h + 0.16) * 1.45;
                    float c = Fbm(cloudUV + float2(1.4, -0.7));
                    float cloudMask = smoothstep(0.47, 0.78, c) * smoothstep(0.015, 0.16, h) * smoothstep(0.95, 0.45, h);
                    float3 cloudBase = lerp(_ZenithColor.rgb * 1.25 + float3(0.06, 0.07, 0.10), _HorizonColor.rgb * 1.15, 0.55);
                    float3 cloudLit = cloudBase + _SunColor.rgb * pow(sunDot, 4.0) * 0.72;
                    sky = lerp(sky, cloudLit, cloudMask * 0.58);
                }

                // Subtle stars only when zenith is dark night/dusk
                float zenithLum = dot(_ZenithColor.rgb, float3(0.299, 0.587, 0.114));
                if (h > 0.10 && zenithLum < 0.12)
                {
                    float2 sUV = floor(d.xz / max(0.2, h) * 160.0);
                    float star = step(0.9965, Hash21(sUV)) * smoothstep(0.10, 0.40, h) * (1.0 - zenithLum * 7.5);
                    sky += float3(0.85, 0.90, 1.0) * star * 0.55;
                }

                return half4(sky, 1.0);
            }
            ENDHLSL
        }
    }
    FallBack Off
}
