using System;
using UnityEditor;
using UnityEditor.PackageManager;
using UnityEditor.PackageManager.Requests;
using UnityEngine;

namespace NitroApex.Editor.ProjectBootstrap
{
    public static class PackageInstaller
    {
        private static AddAndRemoveRequest _request;
        private static double _startTime;

        private static readonly string[] PackagesToAdd =
        {
            "com.unity.cloud.gltfast@6.6.0",
            "com.unity.ads@4.22.0"
        };

        private static readonly string[] PackagesToRemove =
        {
            "com.unity.cinemachine",
            "com.unity.collab-proxy",
            "com.unity.modules.xr",
            "com.unity.modules.video",
            "com.unity.modules.terrain",
            "com.unity.modules.terrainphysics",
            "com.unity.modules.cloth",
            "com.unity.modules.physics2d",
            "com.unity.modules.physicscore2d",
            "com.unity.modules.tilemap",
            "com.unity.modules.spritemask",
            "com.unity.modules.director",
            "com.unity.modules.timelinefoundation",
            "com.unity.modules.ai",
            "com.unity.modules.umbra",
            "com.unity.modules.wind",
            "com.unity.modules.tetgen",
            "com.unity.modules.vectorgraphics",
            "com.unity.modules.localizationruntime",
            "com.unity.modules.adaptiveperformance",
            "com.unity.modules.unityanalytics",
            "com.unity.modules.unitywebrequestwww",
            "com.unity.modules.unitywebrequestassetbundle",
            "com.unity.modules.unitywebrequestaudio"
        };

        public static void Install()
        {
            Debug.Log("[PackageInstaller] Adding: " + string.Join(", ", PackagesToAdd));
            _startTime = EditorApplication.timeSinceStartup;
            _request = Client.AddAndRemove(PackagesToAdd, Array.Empty<string>());
            EditorApplication.update += Poll;
        }

        public static void PruneUnused()
        {
            Debug.Log("[PackageInstaller] Pruning unused packages & modules: " + string.Join(", ", PackagesToRemove));
            _startTime = EditorApplication.timeSinceStartup;
            _request = Client.AddAndRemove(Array.Empty<string>(), PackagesToRemove);
            EditorApplication.update += Poll;
        }

        private static void Poll()
        {
            if (_request == null)
            {
                EditorApplication.update -= Poll;
                EditorApplication.Exit(1);
                return;
            }

            if (EditorApplication.timeSinceStartup - _startTime > 300.0)
            {
                Debug.LogError("[PackageInstaller] Timed out after 300s.");
                EditorApplication.update -= Poll;
                EditorApplication.Exit(2);
                return;
            }

            if (!_request.IsCompleted)
                return;

            EditorApplication.update -= Poll;
            if (_request.Status == StatusCode.Success)
            {
                int count = 0;
                if (_request.Result != null) { foreach (var _ in _request.Result) count++; }
                Debug.Log("[PackageInstaller] SUCCESS! Resolved package count: " + count);
                EditorApplication.Exit(0);
            }
            else
            {
                Debug.LogError($"[PackageInstaller] FAILED ({_request.Error?.errorCode}): {_request.Error?.message}");
                EditorApplication.Exit(3);
            }
        }
    }
}
