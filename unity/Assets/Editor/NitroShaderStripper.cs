using System.Collections.Generic;
using UnityEditor.Build;
using UnityEditor.Rendering;
using UnityEngine;
using UnityEngine.Rendering;

namespace NitroApex.EditorTools
{
    /// <summary>
    /// Strips unused URP shader keyword variants (Baked GI, Decals, SSAO, Debug, LOD crossfade, DOTS)
    /// during Android player builds to shrink data.unity3d and reduce runtime memory/compile time.
    /// </summary>
    public class NitroShaderStripper : IPreprocessShaders
    {
        public int callbackOrder => 10;

        private static readonly string[] UnusedKeywords =
        {
            "LIGHTMAP_ON",
            "DIRLIGHTMAP_COMBINED",
            "DYNAMICLIGHTMAP_ON",
            "LIGHTMAP_SHADOW_MIXING",
            "SHADOWS_SHADOWMASK",
            "_DBUFFER_MRT1",
            "_DBUFFER_MRT2",
            "_DBUFFER_MRT3",
            "_SCREEN_SPACE_OCCLUSION",
            "DEBUG_DISPLAY",
            "LOD_FADE_CROSSFADE",
            "DOTS_INSTANCING_ON"
        };

        private readonly ShaderKeyword[] _strippedKeywords;

        public NitroShaderStripper()
        {
            _strippedKeywords = new ShaderKeyword[UnusedKeywords.Length];
            for (int i = 0; i < UnusedKeywords.Length; i++)
                _strippedKeywords[i] = new ShaderKeyword(UnusedKeywords[i]);
        }

        public void OnProcessShader(Shader shader, ShaderSnippetData snippet, IList<ShaderCompilerData> data)
        {
            for (int i = data.Count - 1; i >= 0; i--)
            {
                var kwSet = data[i].shaderKeywordSet;
                for (int k = 0; k < _strippedKeywords.Length; k++)
                {
                    if (kwSet.IsEnabled(_strippedKeywords[k]))
                    {
                        data.RemoveAt(i);
                        break;
                    }
                }
            }
        }
    }
}
