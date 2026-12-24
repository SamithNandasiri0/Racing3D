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
        public const string ProfilePath = "Assets/Settings/PostFX.asset";
        public const string DatabasePath = "Assets/Resources/NitroAssetDatabase.asset";

        [MenuItem("Nitro Apex/Build Main Scene & Apply Baseline")]
        public static void BuildMainSceneAndBaseline()
        {
            Directory.CreateDirectory("Assets/Scenes");
            Directory.CreateDirectory("Assets/Settings");
            Directory.CreateDirectory("Assets/Resources");

            // 1. Refresh newly unpacked .gltf/.bin/.jpg files, configure hardware Android ASTC compression,
            //    then force-reimport every .gltf so glTFast binds to the compressed external Texture2Ds.
            AssetDatabase.Refresh(ImportAssetOptions.ForceSynchronousImport);
            ConfigureTextureImporters();
            AssetDatabase.Refresh(ImportAssetOptions.ForceSynchronousImport);
            ForceReimportGltfs();

            // 2. Populate Resources/NitroAssetDatabase.asset with all 16 real car glTFs, 10 env glTFs, HDRIs & PBR sets
            BuildAssetDatabase();

            // 3. PlayerSettings: Play Store privacy, IL2CPP size optimization, R8 DEX minification, ARM64, Linear, Landscape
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
            PlayerSettings.Android.targetSdkVersion = (AndroidSdkVersions)36;
            PlayerSettings.SetScriptingBackend(UnityEditor.Build.NamedBuildTarget.Android, ScriptingImplementation.IL2CPP);
            PlayerSettings.Android.targetArchitectures = AndroidArchitecture.ARM64;
            PlayerSettings.SetIl2CppCodeGeneration(UnityEditor.Build.NamedBuildTarget.Android, UnityEditor.Build.Il2CppCodeGeneration.OptimizeSize);
            PlayerSettings.SetManagedStrippingLevel(UnityEditor.Build.NamedBuildTarget.Android, ManagedStrippingLevel.Medium);
            PlayerSettings.stripEngineCode = true;
            PlayerSettings.Android.minifyRelease = true;

            // 4. URP Assets: HDR, 4x MSAA, 4-cascade shadows
            var urpAsset = GraphicsSettings.currentRenderPipeline as UniversalRenderPipelineAsset;
            if (urpAsset != null)
            {
                urpAsset.supportsHDR = true;
                urpAsset.msaaSampleCount = 4;
                urpAsset.shadowDistance = 140f;
                urpAsset.shadowCascadeCount = 4;
                EditorUtility.SetDirty(urpAsset);
            }
            var mobileUrp = AssetDatabase.LoadAssetAtPath<UniversalRenderPipelineAsset>("Assets/Settings/Mobile_RPAsset.asset");
            if (mobileUrp != null)
            {
                mobileUrp.supportsHDR = true;
                mobileUrp.msaaSampleCount = 4;
                mobileUrp.shadowDistance = 110f;
                mobileUrp.shadowCascadeCount = 4;
                EditorUtility.SetDirty(mobileUrp);
            }

            // 5. Create fresh Main Scene
            Scene scene = EditorSceneManager.NewScene(NewSceneSetup.EmptyScene, NewSceneMode.Single);

            // Warm key directional light
            var lightGo = new GameObject("KeyLight");
            var dirLight = lightGo.AddComponent<Light>();
            dirLight.type = LightType.Directional;
            dirLight.color = NitroPalette.FromHex(0xFFF3E2);
            dirLight.intensity = 1.65f;
            dirLight.shadows = LightShadows.Soft;
            dirLight.shadowNormalBias = 0.35f;
            lightGo.transform.rotation = Quaternion.Euler(34f, 36f, 0f);

            // Subtle sky rim fill light
            var fillGo = new GameObject("RimFillLight");
            var fillLight = fillGo.AddComponent<Light>();
            fillLight.type = LightType.Directional;
            fillLight.color = NitroPalette.FromHex(0xA6C8FF);
            fillLight.intensity = 0.38f;
            fillLight.shadows = LightShadows.None;
            fillGo.transform.rotation = Quaternion.Euler(18f, -148f, 0f);

            // Default panoramic HDRI skybox from Poly Haven autoshop_01_2k
            var hdriShowroom = AssetDatabase.LoadAssetAtPath<Texture>("Assets/Textures/Sky/shop.exr");
            Shader panoShader = Shader.Find("Skybox/Panoramic");
            if (hdriShowroom != null && panoShader != null)
            {
                var skyMat = new Material(panoShader);
                skyMat.SetTexture("_MainTex", hdriShowroom);
                skyMat.SetFloat("_Exposure", 1.05f);
                skyMat.SetColor("_Tint", Color.white);
                AssetDatabase.CreateAsset(skyMat, "Assets/Settings/ShowSky.mat");
                RenderSettings.skybox = skyMat;
                RenderSettings.ambientMode = AmbientMode.Skybox;
                RenderSettings.ambientIntensity = 1.1f;
            }
            RenderSettings.fog = false;

            // Main Camera with URP Post-Processing & HDR enabled
            var camGo = new GameObject("Main Camera");
            camGo.tag = "MainCamera";
            var cam = camGo.AddComponent<Camera>();
            cam.clearFlags = CameraClearFlags.Skybox;
            cam.allowHDR = true;
            cam.nearClipPlane = 0.25f;
            cam.farClipPlane = 1400f;
            cam.fieldOfView = 44f;
            camGo.transform.position = new Vector3(-4.5f, 2.0f, 5.4f);
            camGo.transform.LookAt(new Vector3(0f, 0.65f, 0f));
            var camData = camGo.AddComponent<UniversalAdditionalCameraData>();
            camData.renderPostProcessing = true;
            camData.volumeLayerMask = ~0;
            camGo.AddComponent<AudioListener>();

            // Global URP Volume Profile (ACES, tasteful Bloom intensity=0.28 threshold=1.3)
            var profile = ScriptableObject.CreateInstance<VolumeProfile>();
            AssetDatabase.CreateAsset(profile, ProfilePath);
            var tone = profile.Add<Tonemapping>(true);
            tone.mode.Override(TonemappingMode.ACES);
            AssetDatabase.AddObjectToAsset(tone, profile);
            var bloom = profile.Add<Bloom>(true);
            bloom.intensity.Override(0.28f);
            bloom.threshold.Override(1.30f);
            bloom.scatter.Override(0.62f);
            AssetDatabase.AddObjectToAsset(bloom, profile);
            var vig = profile.Add<Vignette>(true);
            vig.intensity.Override(0.16f);
            AssetDatabase.AddObjectToAsset(vig, profile);
            var colAdj = profile.Add<ColorAdjustments>(true);
            colAdj.saturation.Override(6f);
            colAdj.contrast.Override(10f);
            AssetDatabase.AddObjectToAsset(colAdj, profile);
            var chromAb = profile.Add<ChromaticAberration>(true);
            chromAb.intensity.Override(0f);
            AssetDatabase.AddObjectToAsset(chromAb, profile);
            var lensDist = profile.Add<LensDistortion>(true);
            lensDist.intensity.Override(0f);
            lensDist.scale.Override(1f);
            AssetDatabase.AddObjectToAsset(lensDist, profile);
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
            Debug.Log("[NitroApex] Built Main.unity & NitroAssetDatabase.asset successfully.");
        }

        private static bool ApplyAndroidAstc(TextureImporter imp, int maxSize, TextureImporterFormat fmt)
        {
            bool dirty = false;
            if (imp.maxTextureSize != maxSize) { imp.maxTextureSize = maxSize; dirty = true; }
            if (imp.textureCompression != TextureImporterCompression.Compressed) { imp.textureCompression = TextureImporterCompression.Compressed; dirty = true; }
            var android = imp.GetPlatformTextureSettings("Android");
            if (!android.overridden || android.maxTextureSize != maxSize || android.format != fmt || android.compressionQuality != 50)
            {
                android.overridden = true;
                android.name = "Android";
                android.maxTextureSize = maxSize;
                android.format = fmt;
                android.compressionQuality = 50;
                imp.SetPlatformTextureSettings(android);
                dirty = true;
            }
            return dirty;
        }

        private static void ConfigureTextureImporters()
        {
            // Extracted Car textures (78 external JPG/PNGs total across Cars + Environment)
            if (Directory.Exists("Assets/Models/Cars"))
            {
                foreach (var file in Directory.GetFiles("Assets/Models/Cars", "*.*"))
                {
                    if (!file.EndsWith(".jpg") && !file.EndsWith(".png")) continue;
                    string path = file.Replace("\\", "/");
                    var imp = AssetImporter.GetAtPath(path) as TextureImporter;
                    if (imp == null) continue;
                    bool isOrm = path.EndsWith("_o.jpg");
                    bool isNorm = path.EndsWith("_n.jpg");
                    bool dirty = false;
                    // NitroRealCarPBR.shader decodes RGB OpenGL normals directly (rawN.rg * 2 - 1), so keep Default + linear!
                    if (imp.textureType != TextureImporterType.Default) { imp.textureType = TextureImporterType.Default; dirty = true; }
                    bool wantSrgb = !isOrm && !isNorm;
                    if (imp.sRGBTexture != wantSrgb) { imp.sRGBTexture = wantSrgb; dirty = true; }
                    if (imp.anisoLevel != 8) { imp.anisoLevel = 8; dirty = true; }
                    int carMax = isOrm || isNorm ? 512 : 1024;
                    var carFmt = isOrm ? TextureImporterFormat.ASTC_10x10 : TextureImporterFormat.ASTC_8x8;
                    dirty |= ApplyAndroidAstc(imp, carMax, carFmt);
                    if (dirty) imp.SaveAndReimport();
                }
            }

            // Extracted Environment textures (glTFast uses glTF-pbrMetallicRoughness, so flag *_n as NormalMap)
            if (Directory.Exists("Assets/Models/Env"))
            {
                foreach (var file in Directory.GetFiles("Assets/Models/Env", "*.*"))
                {
                    if (!file.EndsWith(".jpg") && !file.EndsWith(".png")) continue;
                    string path = file.Replace("\\", "/");
                    var imp = AssetImporter.GetAtPath(path) as TextureImporter;
                    if (imp == null) continue;
                    bool isOrm = path.EndsWith("_o.jpg");
                    bool isNorm = path.EndsWith("_n.jpg");
                    bool dirty = false;
                    var wantType = isNorm ? TextureImporterType.NormalMap : TextureImporterType.Default;
                    if (imp.textureType != wantType) { imp.textureType = wantType; dirty = true; }
                    if (!isNorm)
                    {
                        bool wantSrgb = !isOrm;
                        if (imp.sRGBTexture != wantSrgb) { imp.sRGBTexture = wantSrgb; dirty = true; }
                    }
                    if (imp.anisoLevel != 4) { imp.anisoLevel = 4; dirty = true; }
                    dirty |= ApplyAndroidAstc(imp, (isOrm || isNorm) ? 256 : 512, (isOrm || isNorm) ? TextureImporterFormat.ASTC_10x10 : TextureImporterFormat.ASTC_8x8);
                    if (dirty) imp.SaveAndReimport();
                }
            }

            // HDRIs: TextureShape = 2D equirectangular (Skybox/Panoramic expects 2D), ASTC HDR 8x8
            if (Directory.Exists("Assets/Textures/Sky"))
            {
                foreach (var file in Directory.GetFiles("Assets/Textures/Sky", "*.exr"))
                {
                    string path = file.Replace("\\", "/");
                    var imp = AssetImporter.GetAtPath(path) as TextureImporter;
                    if (imp == null) continue;
                    bool dirty = false;
                    if (imp.textureType != TextureImporterType.Default) { imp.textureType = TextureImporterType.Default; dirty = true; }
                    if (imp.textureShape != TextureImporterShape.Texture2D) { imp.textureShape = TextureImporterShape.Texture2D; dirty = true; }
                    if (imp.wrapMode != TextureWrapMode.Clamp) { imp.wrapMode = TextureWrapMode.Clamp; dirty = true; }
                    int skyMax = path.EndsWith("/shop.exr") ? 512 : 1024;
                    dirty |= ApplyAndroidAstc(imp, skyMax, TextureImporterFormat.ASTC_HDR_8x8);
                    if (dirty) imp.SaveAndReimport();
                }
            }

            // PBR textures: Normal maps flagged as NormalMap, Diffuse flagged as sRGB repeat ASTC 8x8
            if (Directory.Exists("Assets/Textures/PBR"))
            {
                foreach (var file in Directory.GetFiles("Assets/Textures/PBR", "*.jpg", SearchOption.AllDirectories))
                {
                    string path = file.Replace("\\", "/");
                    var imp = AssetImporter.GetAtPath(path) as TextureImporter;
                    if (imp == null) continue;
                    bool isNormal = path.EndsWith("/n.jpg");
                    bool dirty = false;
                    var wantType = isNormal ? TextureImporterType.NormalMap : TextureImporterType.Default;
                    if (imp.textureType != wantType) { imp.textureType = wantType; dirty = true; }
                    if (imp.wrapMode != TextureWrapMode.Repeat) { imp.wrapMode = TextureWrapMode.Repeat; dirty = true; }
                    if (imp.anisoLevel != 8) { imp.anisoLevel = 8; dirty = true; }
                    dirty |= ApplyAndroidAstc(imp, isNormal ? 512 : 1024, TextureImporterFormat.ASTC_8x8);
                    if (dirty) imp.SaveAndReimport();
                }
            }
        }

        private static void ForceReimportGltfs()
        {
            string[] dirs = { "Assets/Models/Cars", "Assets/Models/Env" };
            int count = 0;
            foreach (var d in dirs)
            {
                if (!Directory.Exists(d)) continue;
                foreach (var file in Directory.GetFiles(d, "*.gltf"))
                {
                    AssetDatabase.ImportAsset(file.Replace("\\", "/"), ImportAssetOptions.ForceUpdate);
                    count++;
                }
            }
            Debug.Log($"[NitroSceneBuilder] Force-reimported {count} .gltf assets with external ASTC textures.");
        }

        private static void PopulateModelsFromFolder(System.Collections.Generic.List<NamedGameObjectEntry> target, string folder, string label)
        {
            target.Clear();
            if (!Directory.Exists(folder)) return;
            var seen = new System.Collections.Generic.HashSet<string>();
            foreach (var pattern in new[] { "*.gltf", "*.glb" })
            {
                foreach (var file in Directory.GetFiles(folder, pattern))
                {
                    string path = file.Replace("\\", "/");
                    string slug = Path.GetFileNameWithoutExtension(path);
                    if (!seen.Add(slug)) continue;
                    var go = AssetDatabase.LoadAssetAtPath<GameObject>(path);
                    if (go != null)
                        target.Add(new NamedGameObjectEntry { key = slug, prefab = go });
                    else
                        Debug.LogWarning($"[NitroSceneBuilder] Failed to load {label} prefab: {path}");
                }
            }
        }

        private static void BuildAssetDatabase()
        {
            var db = AssetDatabase.LoadAssetAtPath<NitroAssetDatabase>(DatabasePath);
            if (db == null)
            {
                db = ScriptableObject.CreateInstance<NitroAssetDatabase>();
                AssetDatabase.CreateAsset(db, DatabasePath);
            }

            PopulateModelsFromFolder(db.carPrefabs, "Assets/Models/Cars", "car");
            PopulateModelsFromFolder(db.envPrefabs, "Assets/Models/Env", "env");

            db.pbrTextures.Clear();
            string[] pbrNames = { "asphalt", "floor", "grass", "rock" };
            foreach (var name in pbrNames)
            {
                var diff = AssetDatabase.LoadAssetAtPath<Texture2D>($"Assets/Textures/PBR/{name}/d.jpg");
                var norm = AssetDatabase.LoadAssetAtPath<Texture2D>($"Assets/Textures/PBR/{name}/n.jpg");
                db.pbrTextures.Add(new PbrTextureSet { key = name, diffuse = diff, normalGl = norm });
            }

            db.hdriShowroom = AssetDatabase.LoadAssetAtPath<Texture>("Assets/Textures/Sky/shop.exr");
            db.hdriDaySky = AssetDatabase.LoadAssetAtPath<Texture>("Assets/Textures/Sky/sky.exr");
            db.hdriSunset = null;
            db.realCarShader = Shader.Find("NitroApex/RealCarPBR");
            db.supercarShader = Shader.Find("Universal Render Pipeline/NitroSupercar");
            db.skyboxShader = Shader.Find("Skybox/Panoramic");

            EditorUtility.SetDirty(db);
            AssetDatabase.SaveAssets();
            Debug.Log($"[NitroSceneBuilder] NitroAssetDatabase populated: {db.carPrefabs.Count} cars, {db.envPrefabs.Count} env, {db.pbrTextures.Count} PBR sets.");
        }

        [MenuItem("Nitro Apex/Build Compressed Android APK")]
        public static void BuildCompressedAndroidApk()
        {
            const string outputPath = "Builds/Android/NitroApex3D_Unity.apk";
            Directory.CreateDirectory(Path.GetDirectoryName(outputPath));
            var opts = new BuildPlayerOptions
            {
                scenes = new[] { MainScenePath },
                locationPathName = outputPath,
                target = BuildTarget.Android,
                options = BuildOptions.CompressWithLz4HC
            };
            var report = BuildPipeline.BuildPlayer(opts);
            if (report.summary.result != UnityEditor.Build.Reporting.BuildResult.Succeeded)
            {
                Debug.LogError($"[NitroSceneBuilder] Compressed APK build FAILED: {report.summary.result} (errors={report.summary.totalErrors})");
                if (Application.isBatchMode) EditorApplication.Exit(1);
                return;
            }
            var fi = new FileInfo(outputPath);
            Debug.Log($"[NitroSceneBuilder] Compressed APK build SUCCEEDED: {fi.Length} bytes ({fi.Length / (1024.0 * 1024.0):F2} MB)");
            if (Application.isBatchMode) EditorApplication.Exit(0);
        }
    }
}
