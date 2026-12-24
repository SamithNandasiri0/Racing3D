using System;
using System.Collections.Generic;
using UnityEngine;

namespace NitroApex.Core
{
    [Serializable]
    public class NamedGameObjectEntry
    {
        public string key;
        public GameObject prefab;
    }

    [Serializable]
    public class PbrTextureSet
    {
        public string key;
        public Texture2D diffuse;
        public Texture2D normalGl;
    }

    /// <summary>
    /// Central asset registry loaded at runtime from Resources/NitroAssetDatabase.
    /// Holds imported real CC0 GLB prefabs, Poly Haven 2K HDRIs, and scanned 2K PBR texture sets.
    /// </summary>
    [CreateAssetMenu(fileName = "NitroAssetDatabase", menuName = "Nitro Apex/Asset Database")]
    public class NitroAssetDatabase : ScriptableObject
    {
        public const string ResourcePath = "NitroAssetDatabase";

        public List<NamedGameObjectEntry> carPrefabs = new List<NamedGameObjectEntry>();
        public List<NamedGameObjectEntry> envPrefabs = new List<NamedGameObjectEntry>();
        public List<PbrTextureSet> pbrTextures = new List<PbrTextureSet>();

        public Texture hdriShowroom;
        public Texture hdriDaySky;
        public Texture hdriSunset;

        public Shader realCarShader;
        public Shader supercarShader;
        public Shader skyboxShader;

        private static NitroAssetDatabase _cached;

        public static NitroAssetDatabase Instance
        {
            get
            {
                if (_cached == null)
                    _cached = Resources.Load<NitroAssetDatabase>(ResourcePath);
                return _cached;
            }
        }

        public static void ClearCache() => _cached = null;

        public GameObject GetCarPrefab(string slug)
        {
            if (string.IsNullOrEmpty(slug) || carPrefabs == null) return null;
            for (int i = 0; i < carPrefabs.Count; i++)
                if (carPrefabs[i] != null && carPrefabs[i].key == slug) return carPrefabs[i].prefab;
            return null;
        }

        public GameObject GetEnvPrefab(string slug)
        {
            if (string.IsNullOrEmpty(slug) || envPrefabs == null) return null;
            for (int i = 0; i < envPrefabs.Count; i++)
                if (envPrefabs[i] != null && envPrefabs[i].key == slug) return envPrefabs[i].prefab;
            return null;
        }

        public PbrTextureSet GetPbrSet(string key)
        {
            if (string.IsNullOrEmpty(key) || pbrTextures == null) return null;
            for (int i = 0; i < pbrTextures.Count; i++)
                if (pbrTextures[i] != null && pbrTextures[i].key == key) return pbrTextures[i];
            return null;
        }
    }
}
