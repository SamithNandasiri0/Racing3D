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

        public static void Install()
        {
            Debug.Log("[PackageInstaller] Starting AddAndRemove for: " + string.Join(", ", PackagesToAdd));
            _startTime = EditorApplication.timeSinceStartup;
            _request = Client.AddAndRemove(PackagesToAdd, Array.Empty<string>());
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
                Debug.Log("[PackageInstaller] SUCCESS! Installed packages:");
                foreach (var pkg in _request.Result)
                {
                    if (pkg.name == "com.unity.cloud.gltfast" || pkg.name == "com.unity.ads")
                    {
                        Debug.Log($"  - {pkg.name}@{pkg.version} ({pkg.resolvedPath})");
                    }
                }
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
