Shader "NitroApex/Skybox"
{
    Properties
    {
        _ZenithColor ("Zenith Color", Color) = (0.016, 0.027, 0.094, 1.0)
        _HorizonColor ("Horizon Color", Color) = (0.098, 0.071, 0.231, 1.0)
        _GroundColor ("Ground Color", Color) = (0.035, 0.047, 0.098, 1.0)
        _SunColor ("Sun Glow Color", Color) = (0.478, 0.906, 1.0, 1.0)
        _SunDirection ("Sun Direction", Vector) = (-0.4, 0.28, 0.87, 0.0)
        _HorizonGlow ("Horizon Band Glow", Range(0.0, 2.0)) = 0.65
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
                    ? lerp(_HorizonColor.rgb, _ZenithColor.rgb, pow(saturate(h), 0.55))
                    : lerp(_HorizonColor.rgb, _GroundColor.rgb, pow(saturate(-h), 0.45));

                float horizonBand = exp(-abs(h) * 10.0) * _HorizonGlow;
                sky += _SunColor.rgb * horizonBand * 0.22;

                float3 sunDir = normalize(_SunDirection.xyz);
                float sunDot = saturate(dot(d, sunDir));
                sky += _SunColor.rgb * pow(sunDot, 16.0) * 0.55;
                sky += _SunColor.rgb * pow(sunDot, 220.0) * 2.2;

                return half4(sky, 1.0);
            }
            ENDHLSL
        }
    }
    FallBack Off
}
