using System.IO;
using NitroApex.Core;
using UnityEditor;
using UnityEditor.SceneManagement;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.InputSystem.UI;
using UnityEngine.Rendering;
using UnityEngine.Rendering.Universal;
using UnityEngine.SceneManagement;

namespace NitroApex.EditorTools
{
    public static class NitroSceneBuilder
    {
        public const string MainScenePath = "Assets/Scenes/Main.unity";
        public const string ProfilePath = "Assets/Settings/NitroPostProcessProfile.asset";

        [MenuItem("Nitro Apex/Build Main Scene & Apply Baseline")]
        public static void BuildMainSceneAndBaseline()
        {
            Directory.CreateDirectory("Assets/Scenes");
            Directory.CreateDirectory("Assets/Settings");

            // 1. PlayerSettings: Play Store privacy, IL2CPP, ARM64, Linear, Landscape
            PlayerSettings.companyName = "NitroApex";
            PlayerSettings.productName = "Nitro Apex 3D";
            PlayerSettings.SetApplicationIdentifier(UnityEditor.Build.NamedBuildTarget.Android, "com.nitroapex.racing3d.unity");
            PlayerSettings.colorSpace = ColorSpace.Linear;
            PlayerSettings.defaultInterfaceOrientation = UIOrientation.LandscapeLeft;
            PlayerSettings.allowedAutorotateToPortrait = false;
            PlayerSettings.allowedAutorotateToPortraitUpsideDown = false;
            PlayerSettings.allowedAutorotateToLandscapeLeft = true;
            PlayerSettings.allowedAutorotateToLandscapeRight = true;
            PlayerSettings.Android.minSdkVersion = AndroidSdkVersions.AndroidApiLevel26;
            PlayerSettings.Android.targetSdkVersion = (AndroidSdkVersions)35;
            PlayerSettings.SetScriptingBackend(UnityEditor.Build.NamedBuildTarget.Android, ScriptingImplementation.IL2CPP);
            PlayerSettings.Android.targetArchitectures = AndroidArchitecture.ARM64;

            // 2. Ensure URP Assets have HDR, MSAA & high-res shadows enabled for photorealism
            var urpAsset = GraphicsSettings.currentRenderPipeline as UniversalRenderPipelineAsset;
            if (urpAsset != null)
            {
                urpAsset.supportsHDR = true;
                urpAsset.msaaSampleCount = 4;
                urpAsset.shadowDistance = 120f;
                urpAsset.shadowCascadeCount = 4;
                EditorUtility.SetDirty(urpAsset);
            }
            var mobileUrp = AssetDatabase.LoadAssetAtPath<UniversalRenderPipelineAsset>("Assets/Settings/Mobile_RPAsset.asset");
            if (mobileUrp != null)
            {
                mobileUrp.supportsHDR = true;
                mobileUrp.msaaSampleCount = 2;
                mobileUrp.shadowDistance = 95f;
                EditorUtility.SetDirty(mobileUrp);
            }

            // 3. Create fresh Main Scene
            Scene scene = EditorSceneManager.NewScene(NewSceneSetup.EmptyScene, NewSceneMode.Single);

            // Warm key directional light (golden/studio balance)
            var lightGo = new GameObject("KeyLight");
            var dirLight = lightGo.AddComponent<Light>();
            dirLight.type = LightType.Directional;
            dirLight.color = NitroPalette.FromHex(0xFFF3E2);
            dirLight.intensity = 1.60f;
            dirLight.shadows = LightShadows.Soft;
            dirLight.shadowNormalBias = 0.35f;
            lightGo.transform.rotation = Quaternion.Euler(34f, 36f, 0f);

            // Cool subtle sky rim fill light (no shadow cost)
            var fillGo = new GameObject("RimFillLight");
            var fillLight = fillGo.AddComponent<Light>();
            fillLight.type = LightType.Directional;
            fillLight.color = NitroPalette.FromHex(0xA6C8FF);
            fillLight.intensity = 0.42f;
            fillLight.shadows = LightShadows.None;
            fillGo.transform.rotation = Quaternion.Euler(18f, -148f, 0f);

            // Custom Skybox + Trilight Ambient + Fog
            Shader skyShader = Shader.Find("NitroApex/Skybox");
            if (skyShader != null)
            {
                var skyMat = new Material(skyShader);
                skyMat.SetColor("_ZenithColor", NitroPalette.SkyZenith);
                skyMat.SetColor("_HorizonColor", NitroPalette.SkyHorizon);
                skyMat.SetColor("_GroundColor", NitroPalette.DeepShadow);
                skyMat.SetColor("_SunColor", NitroPalette.HeroCyan);
                skyMat.SetVector("_SunDirection", new Vector3(-0.4f, 0.35f, 0.85f).normalized);
                AssetDatabase.CreateAsset(skyMat, "Assets/Settings/NitroSkyboxMat.mat");
                RenderSettings.skybox = skyMat;
            }
            RenderSettings.ambientMode = AmbientMode.Trilight;
            RenderSettings.ambientSkyColor = NitroPalette.CoolSkyAmbient;
            RenderSettings.ambientEquatorColor = NitroPalette.EquatorAmbient;
            RenderSettings.ambientGroundColor = NitroPalette.GroundDarkAmbient;
            RenderSettings.fog = true;
            RenderSettings.fogMode = FogMode.ExponentialSquared;
            RenderSettings.fogColor = NitroPalette.FogTint;
            RenderSettings.fogDensity = 0.002f;

            // Main Camera with URP Post-Processing & HDR enabled
            var camGo = new GameObject("Main Camera");
            camGo.tag = "MainCamera";
            var cam = camGo.AddComponent<Camera>();
            cam.clearFlags = CameraClearFlags.Skybox;
            cam.allowHDR = true;
            cam.nearClipPlane = 0.25f;
            cam.farClipPlane = 650f;
            cam.fieldOfView = 52f;
            camGo.transform.position = new Vector3(-4.5f, 2.2f, 5.4f);
            camGo.transform.LookAt(new Vector3(0f, 0.7f, 0f));
            var camData = camGo.AddComponent<UniversalAdditionalCameraData>();
            camData.renderPostProcessing = true;
            camData.volumeLayerMask = ~0;
            camGo.AddComponent<AudioListener>();

            // Global URP Volume Profile (ACES, Physical Bloom, Subtle Vignette, Contrast)
            var profile = ScriptableObject.CreateInstance<VolumeProfile>();
            AssetDatabase.CreateAsset(profile, ProfilePath);
            var tone = profile.Add<Tonemapping>(true);
            tone.mode.Override(TonemappingMode.ACES);
            AssetDatabase.AddObjectToAsset(tone, profile);
            var bloom = profile.Add<Bloom>(true);
            bloom.intensity.Override(0.35f);
            bloom.threshold.Override(1.25f);
            bloom.scatter.Override(0.65f);
            AssetDatabase.AddObjectToAsset(bloom, profile);
            var vig = profile.Add<Vignette>(true);
            vig.intensity.Override(0.18f);
            AssetDatabase.AddObjectToAsset(vig, profile);
            var colAdj = profile.Add<ColorAdjustments>(true);
            colAdj.saturation.Override(8f);
            colAdj.contrast.Override(12f);
            AssetDatabase.AddObjectToAsset(colAdj, profile);
            EditorUtility.SetDirty(profile);

            var volGo = new GameObject("GlobalVolume");
            var vol = volGo.AddComponent<Volume>();
            vol.isGlobal = true;
            vol.sharedProfile = profile;

            // EventSystem with InputSystemUIInputModule
            var esGo = new GameObject("EventSystem");
            esGo.AddComponent<EventSystem>();
            esGo.AddComponent<InputSystemUIInputModule>();

            // GameBootstrap root
            var bootGo = new GameObject("NitroApexBootstrap");
            var boot = bootGo.AddComponent<GameBootstrap>();
            boot.mainCamera = cam;

            EditorSceneManager.SaveScene(scene, MainScenePath);
            EditorBuildSettings.scenes = new[] { new EditorBuildSettingsScene(MainScenePath, true) };
            AssetDatabase.SaveAssets();
            AssetDatabase.Refresh();
            Debug.Log("[NitroApex] Built Main.unity & applied URP visual baseline.");
        }
    }
}
