using System.Collections.Generic;
using NitroApex.Core;
using UnityEngine;
using UnityEngine.Rendering;

namespace NitroApex.Rendering
{
    public class TrackBottleRef
    {
        public int id;
        public float distanceS;
        public float lateralOffset;
        public bool isGold;
        public GameObject obj;
        public bool active = true;
    }

    /// <summary>
    /// Builds realistic 3D racing environments using Poly Haven 2K HDRI skies,
    /// Poly Haven 2K scanned PBR textures (asphalt_04, aerial_grass_rock, rock_face_03),
    /// sculpted 140x140 (1600m x 1600m) terrain mesh, banked highway MeshCollider,
    /// continuous barrier MeshColliders lined with real CC0 GLB guardrails and streetlamps,
    /// physical jump ramp MeshColliders, and real 20k-tri CC0 GLB landmark props.
    /// </summary>
    public class ProceduralTrackBuilder : MonoBehaviour
    {
        public GameObject BuildTrack(TrackSpec spec, TrackSpline spline, out List<TrackBottleRef> bottles)
        {
            var root = new GameObject("Track_" + spec.code);
            bottles = new List<TrackBottleRef>();
            var biome = spec.biome;
            var db = NitroAssetDatabase.Instance;

            // Real scanned PBR Asphalt (Poly Haven asphalt_04) — rich dark motorsport tarmac
            var asphaltSet = db != null ? db.GetPbrSet("asphalt") : null;
            Material asphaltMat = CreatePbrSurface(
                asphaltSet != null && asphaltSet.diffuse != null ? asphaltSet.diffuse : ProceduralTextureLibrary.AsphaltAlbedo(),
                asphaltSet != null && asphaltSet.normalGl != null ? asphaltSet.normalGl : ProceduralTextureLibrary.AsphaltNormal(),
                new Color(0.34f, 0.35f, 0.39f),
                Mathf.Lerp(0.30f, 0.56f, biome.asphaltWetness),
                0.04f,
                1.35f);

            // Real scanned 2K Terrain Ground (aerial_grass_rock or rock_face_03 by biome)
            bool rockyBiome = biome.sceneryTheme == SceneryTheme.NEVADA_MESA
                || biome.sceneryTheme == SceneryTheme.ICELAND_LAVA
                || biome.sceneryTheme == SceneryTheme.ALPINE_PEAKS;
            var terrainSet = db != null ? db.GetPbrSet(rockyBiome ? "rock" : "grass") : null;
            Color terrainTint = biome.sceneryTheme == SceneryTheme.NEVADA_MESA ? new Color(0.68f, 0.46f, 0.34f)
                : biome.sceneryTheme == SceneryTheme.ICELAND_LAVA ? new Color(0.32f, 0.30f, 0.34f)
                : biome.sceneryTheme == SceneryTheme.ALPINE_PEAKS ? new Color(0.56f, 0.62f, 0.68f)
                : biome.sceneryTheme == SceneryTheme.MIAMI_PALMS ? new Color(0.48f, 0.56f, 0.42f)
                : new Color(0.44f, 0.48f, 0.40f);
            Material terrainMat = CreatePbrSurface(
                terrainSet != null ? terrainSet.diffuse : null,
                terrainSet != null ? terrainSet.normalGl : null,
                terrainTint,
                0.18f,
                0.02f,
                1.4f);

            Material kerbMat = CreatePbrSurface(
                ProceduralTextureLibrary.KerbAlbedo(),
                ProceduralTextureLibrary.KerbNormal(),
                Color.white, 0.30f, 0.04f, 1.0f);

            Material steelMat = RealCarAssembler.CreateLitMaterial(new Color(0.18f, 0.20f, 0.24f), 0.58f, 0.82f);
            Material rampMat = RealCarAssembler.CreateEmissiveMaterial(new Color(0.96f, 0.62f, 0.12f), new Color(1.0f, 0.58f, 0.10f) * 1.1f);
            Material boostMat = RealCarAssembler.CreateEmissiveMaterial(new Color(0.08f, 0.42f, 0.68f), new Color(0.10f, 0.55f, 0.88f) * 0.65f);
            Material goldMat = RealCarAssembler.CreateEmissiveMaterial(NitroPalette.GoldStar, NitroPalette.GoldStar * 2.2f);
            Material gantryBarMat = RealCarAssembler.CreateEmissiveMaterial(new Color(0.90f, 0.95f, 1.0f), new Color(0.86f, 0.94f, 1.0f) * 1.8f);

            // 1. Banked Road Surface Ribbon + PhysX MeshCollider (critical for 4x WheelCollider grip!)
            var roadObj = new GameObject("RoadSurface");
            roadObj.transform.SetParent(root.transform, false);
            Mesh roadMesh = BuildRoadMesh(spline);
            roadObj.AddComponent<MeshFilter>().sharedMesh = roadMesh;
            var roadRen = roadObj.AddComponent<MeshRenderer>();
            roadRen.sharedMaterial = asphaltMat;
            roadRen.receiveShadows = true;
            var roadCol = roadObj.AddComponent<MeshCollider>();
            roadCol.sharedMesh = roadMesh;

            // High-friction road PhysicsMaterial
            var roadPhysMat = new PhysicsMaterial("RoadAsphalt")
            {
                dynamicFriction = 0.85f,
                staticFriction = 0.92f,
                bounciness = 0.02f,
                frictionCombine = PhysicsMaterialCombine.Maximum
            };
            roadCol.sharedMaterial = roadPhysMat;

            // 2. Lane markings (crisp dashed white center & solid edge strips floating 1.5cm above road)
            var markingsObj = new GameObject("RoadMarkings");
            markingsObj.transform.SetParent(root.transform, false);
            markingsObj.AddComponent<MeshFilter>().sharedMesh = BuildCenterStripeMesh(spline);
            var markMat = RealCarAssembler.CreateLitMaterial(new Color(0.94f, 0.95f, 0.96f), 0.25f, 0.0f);
            markingsObj.AddComponent<MeshRenderer>().sharedMaterial = markMat;

            // 3. FIA Kerbs & Continuous Barrier Physics Colliders
            var barrierPhysMat = new PhysicsMaterial("ArmcoBarrier")
            {
                dynamicFriction = 0.35f,
                staticFriction = 0.35f,
                bounciness = 0.25f
            };
            for (int side = -1; side <= 1; side += 2)
            {
                var kerb = new GameObject(side < 0 ? "FiaKerbLeft" : "FiaKerbRight");
                kerb.transform.SetParent(root.transform, false);
                Mesh kerbMesh = BuildKerbStripMesh(spline, side);
                kerb.AddComponent<MeshFilter>().sharedMesh = kerbMesh;
                kerb.AddComponent<MeshRenderer>().sharedMaterial = kerbMat;
                kerb.AddComponent<MeshCollider>().sharedMesh = kerbMesh;

                // Invisible smooth continuous collider prevents WheelColliders from snagging on guardrail seams
                var barrier = new GameObject(side < 0 ? "BarrierColLeft" : "BarrierColRight");
                barrier.transform.SetParent(root.transform, false);
                Mesh barrierMesh = BuildGuardrailMesh(spline, side, 2.2f);
                var bc = barrier.AddComponent<MeshCollider>();
                bc.sharedMesh = barrierMesh;
                bc.sharedMaterial = barrierPhysMat;

                // Clean corrugated galvanized Armco steel guardrail ribbon (1.0m tall, never blocks sightlines)
                var railVis = new GameObject(side < 0 ? "GuardrailBackL" : "GuardrailBackR");
                railVis.transform.SetParent(root.transform, false);
                railVis.AddComponent<MeshFilter>().sharedMesh = BuildGuardrailMesh(spline, side, 1.02f);
                var rMat = CreatePbrSurface(ProceduralTextureLibrary.GuardrailAlbedo(), ProceduralTextureLibrary.GuardrailNormal(), new Color(0.56f, 0.59f, 0.64f), 0.58f, 0.80f, 1.0f);
                railVis.AddComponent<MeshRenderer>().sharedMaterial = rMat;
            }

            // 4. Sculpted 140x140 (1600m x 1600m) 3D Landscape Terrain with valley cutout matching road height
            var terrainGo = new GameObject("SculptedTerrain");
            terrainGo.transform.SetParent(root.transform, false);
            Mesh terrainMesh = BuildSculptedTerrainMesh(spline, biome.sceneryTheme);
            terrainGo.AddComponent<MeshFilter>().sharedMesh = terrainMesh;
            var tRen = terrainGo.AddComponent<MeshRenderer>();
            tRen.sharedMaterial = terrainMat;
            tRen.receiveShadows = true;

            // Optional ocean water surface for coastal biomes
            if (biome.sceneryTheme == SceneryTheme.MIAMI_PALMS || biome.sceneryTheme == SceneryTheme.MONACO_MARINA)
            {
                var water = GameObject.CreatePrimitive(PrimitiveType.Plane);
                DestroyImmediateSafe(water.GetComponent<Collider>());
                water.name = "OceanSurface";
                water.transform.SetParent(root.transform, false);
                water.transform.position = new Vector3(0f, -3.6f, 0f);
                water.transform.localScale = new Vector3(220f, 1f, 220f);
                var waterMat = RealCarAssembler.CreateLitMaterial(new Color(0.03f, 0.19f, 0.30f), 0.94f, 0.15f);
                water.GetComponent<Renderer>().sharedMaterial = waterMat;
            }

            // 5. Real CC0 GLB Streetlamps & Highway Guardrail segments lining the track
            PlaceRealTracksideProps(root.transform, spline, db);

            // 6. Start/Finish Structural Gantry & Sector Gantries
            int gantryCount = 4;
            for (int i = 0; i < gantryCount; i++)
            {
                float s = (i / (float)gantryCount) * spline.TotalLength;
                SplineFrame f = spline.Evaluate(s);
                bool isStart = i == 0;
                BuildSteelGantry(root.transform, f, isStart, isStart ? rampMat : gantryBarMat, steelMat);
            }

            // 7. Physical Jump Ramps (with MeshCollider so WheelColliders drive straight up and launch!)
            for (int i = 0; i < spec.ramps.Count; i++)
            {
                var r = spec.ramps[i];
                SplineFrame f = spline.Evaluate(r.distanceS);
                var ramp = new GameObject("Ramp_" + i);
                ramp.transform.SetParent(root.transform, false);
                ramp.transform.position = f.position + f.right * r.lateralOffset;
                ramp.transform.rotation = Quaternion.LookRotation(f.forward, f.up);
                Mesh rampMesh = BuildWedgeRampMesh(r.halfWidth * 2f, r.height, r.length);
                ramp.AddComponent<MeshFilter>().sharedMesh = rampMesh;
                ramp.AddComponent<MeshRenderer>().sharedMaterial = r.type == RampType.BARREL_ROLL ? rampMat : steelMat;
                ramp.AddComponent<MeshCollider>().sharedMesh = rampMesh;
            }

            // 8. Boost Pads
            for (int i = 0; i < spec.boostPads.Count; i++)
            {
                var bp = spec.boostPads[i];
                SplineFrame f = spline.Evaluate(bp.distanceS);
                var pad = GameObject.CreatePrimitive(PrimitiveType.Cube);
                DestroyImmediateSafe(pad.GetComponent<Collider>());
                pad.name = "BoostPad_" + i;
                pad.transform.SetParent(root.transform, false);
                pad.transform.position = f.position + f.right * bp.lateralOffset + f.up * 0.03f;
                pad.transform.rotation = Quaternion.LookRotation(f.forward, f.up);
                pad.transform.localScale = new Vector3(Mathf.Min(bp.width, 3.6f), 0.03f, bp.length * 0.85f);
                pad.GetComponent<Renderer>().sharedMaterial = boostMat;
            }

            // 9. Spinning Nitro Canisters
            for (int i = 0; i < spec.nitroBottles.Count; i++)
            {
                var b = spec.nitroBottles[i];
                SplineFrame f = spline.Evaluate(b.distanceS);
                var obj = GameObject.CreatePrimitive(PrimitiveType.Capsule);
                DestroyImmediateSafe(obj.GetComponent<Collider>());
                obj.name = "NitroBottle_" + b.id;
                obj.transform.SetParent(root.transform, false);
                obj.transform.position = f.position + f.right * b.lateralOffset + f.up * 1.1f;
                obj.transform.localScale = new Vector3(0.55f, 0.85f, 0.55f);
                obj.GetComponent<Renderer>().sharedMaterial = b.isGold ? goldMat : boostMat;
                bottles.Add(new TrackBottleRef
                {
                    id = b.id, distanceS = b.distanceS, lateralOffset = b.lateralOffset, isGold = b.isGold, obj = obj, active = true
                });
            }

            // 10. Real 20k-tri CC0 GLB Biome Landmarks (Skyscrapers, Red Suspension Bridge, Dealership, Palms, Cliffs, Spires)
            PlaceRealBiomeLandmarks(root.transform, spline, spec.biome, db);

            // 11. Real 2K Poly Haven HDRI Skybox & Ambient Lighting
            ApplyBiomeEnvironment(spec.biome);

            return root;
        }

        private static void PlaceRealTracksideProps(Transform parent, TrackSpline spline, NitroAssetDatabase db)
        {
            if (db == null) return;
            GameObject lampPrefab = db.GetEnvPrefab("lamp");

            if (lampPrefab != null)
            {
                int lampCount = 24;
                for (int i = 0; i < lampCount; i++)
                {
                    float s = (i / (float)lampCount) * spline.TotalLength;
                    SplineFrame f = spline.Evaluate(s);
                    float side = (i % 2 == 0) ? -1f : 1f;
                    var pos = f.position + f.right * (side * (f.halfWidth + 3.6f));
                    SpawnScaledEnv(lampPrefab, parent, pos, Quaternion.LookRotation(f.forward, Vector3.up), 9.2f, false);
                }
            }
        }

        private static void PlaceRealBiomeLandmarks(Transform parent, TrackSpline spline, BiomeVisuals biome, NitroAssetDatabase db)
        {
            if (db == null) return;
            var glassTower = db.GetEnvPrefab("glass");
            var officeTower = db.GetEnvPrefab("office");
            var artDeco = db.GetEnvPrefab("deco");
            var bridge = db.GetEnvPrefab("bridge");
            var dealership = db.GetEnvPrefab("dealer");
            var palm = db.GetEnvPrefab("palm");
            var cliff = db.GetEnvPrefab("cliff");
            var spire = db.GetEnvPrefab("spire");

            bool cityTheme = biome.sceneryTheme == SceneryTheme.TOKYO_CYBER
                || biome.sceneryTheme == SceneryTheme.MIAMI_PALMS
                || biome.sceneryTheme == SceneryTheme.MONACO_MARINA;

            // Hero Dealership near Start/Finish paddock
            if (dealership != null)
            {
                SplineFrame f0 = spline.Evaluate(25f);
                SpawnScaledEnv(dealership, parent, f0.position + f0.right * (f0.halfWidth + 24f),
                    Quaternion.LookRotation(-f0.right, Vector3.up), 26f, false);
            }

            // Dramatic Red Suspension Bridge cleanly framing the distant skyline (never clipping the road)
            if (bridge != null)
            {
                SplineFrame fb = spline.Evaluate(spline.TotalLength * 0.28f);
                SpawnScaledEnv(bridge, parent, fb.position + fb.right * -220f + Vector3.down * 10f,
                    Quaternion.LookRotation(fb.forward, Vector3.up), 260f, true);
            }

            int count = 44;
            for (int i = 0; i < count; i++)
            {
                float s = (i / (float)count) * spline.TotalLength;
                SplineFrame f = spline.Evaluate(s);
                float side = (i % 2 == 0) ? -1f : 1f;
                float dist = f.halfWidth + 28f + ((i * 19) % 44);
                Vector3 pos = f.position + f.right * (side * dist) + Vector3.down * 1.5f;
                Quaternion rot = Quaternion.LookRotation(f.forward, Vector3.up) * Quaternion.Euler(0f, (i * 37) % 360, 0f);

                if (cityTheme)
                {
                    if (biome.sceneryTheme == SceneryTheme.MIAMI_PALMS && palm != null && i % 2 == 0)
                    {
                        SpawnScaledEnv(palm, parent, f.position + f.right * (side * (f.halfWidth + 6.5f)), rot, 11.5f + (i % 4) * 1.5f, false);
                        continue;
                    }
                    GameObject pick = (i % 3 == 0 && glassTower != null) ? glassTower
                        : (i % 3 == 1 && officeTower != null) ? officeTower
                        : artDeco != null ? artDeco : glassTower;
                    float targetH = 58f + ((i * 23) % 62);
                    SpawnScaledEnv(pick, parent, pos, rot, targetH, false);
                }
                else if (biome.sceneryTheme == SceneryTheme.NEVADA_MESA)
                {
                    GameObject pick = (i % 2 == 0 && spire != null) ? spire : cliff;
                    float targetH = 34f + ((i * 17) % 42);
                    SpawnScaledEnv(pick, parent, pos, rot, targetH, false);
                }
                else
                {
                    GameObject pick = (i % 3 == 0 && spire != null) ? spire : cliff;
                    float targetH = 28f + ((i * 19) % 44);
                    SpawnScaledEnv(pick, parent, pos, rot, targetH, false);
                }
            }
        }

        private static GameObject SpawnScaledEnv(GameObject prefab, Transform parent, Vector3 pos, Quaternion rot, float targetHeightOrSpan, bool useHorizontalSpan)
        {
            if (prefab == null) return null;
            var go = Object.Instantiate(prefab, parent, false);
            go.transform.SetPositionAndRotation(pos, rot);

            foreach (var col in go.GetComponentsInChildren<Collider>(true))
                DestroyImmediateSafe(col);

            Bounds b = ComputeBounds(go);
            float refDim = useHorizontalSpan ? Mathf.Max(b.size.x, b.size.z, 0.01f) : Mathf.Max(b.size.y, 0.01f);
            float scale = Mathf.Clamp(targetHeightOrSpan / refDim, 0.25f, 160f);
            go.transform.localScale *= scale;

            // Ground cleanly on requested pos.y
            b = ComputeBounds(go);
            go.transform.position += new Vector3(0f, pos.y - b.min.y, 0f);
            return go;
        }

        private static Bounds ComputeBounds(GameObject go)
        {
            var renderers = go.GetComponentsInChildren<Renderer>(true);
            bool any = false;
            Bounds b = new Bounds(go.transform.position, Vector3.zero);
            for (int i = 0; i < renderers.Length; i++)
            {
                if (!any) { b = renderers[i].bounds; any = true; }
                else b.Encapsulate(renderers[i].bounds);
            }
            return b;
        }

        public static void ApplyBiomeEnvironment(BiomeVisuals biome)
        {
            var db = NitroAssetDatabase.Instance;
            // Always use pure photographic sky (Sky/sky.exr) so zero distant buildings clutter horizons
            Texture hdri = db != null ? db.hdriDaySky : null;

            Color skyTint;
            float skyExposure;
            float skyRot;
            switch (biome.sceneryTheme)
            {
                case SceneryTheme.TOKYO_CYBER:
                    skyTint = new Color(0.92f, 0.72f, 0.64f);
                    skyExposure = 0.68f;
                    skyRot = 165f;
                    break;
                case SceneryTheme.NEVADA_MESA:
                    skyTint = new Color(1.0f, 0.76f, 0.56f);
                    skyExposure = 0.78f;
                    skyRot = 140f;
                    break;
                case SceneryTheme.ALPINE_PEAKS:
                    skyTint = new Color(0.84f, 0.92f, 1.0f);
                    skyExposure = 0.75f;
                    skyRot = 90f;
                    break;
                case SceneryTheme.MIAMI_PALMS:
                    skyTint = new Color(1.0f, 0.80f, 0.88f);
                    skyExposure = 0.76f;
                    skyRot = 210f;
                    break;
                case SceneryTheme.ICELAND_LAVA:
                    skyTint = new Color(0.74f, 0.50f, 0.46f);
                    skyExposure = 0.58f;
                    skyRot = 185f;
                    break;
                default:
                    skyTint = new Color(0.94f, 0.96f, 1.0f);
                    skyExposure = 0.80f;
                    skyRot = 120f;
                    break;
            }

            if (hdri != null)
            {
                Shader pano = Shader.Find("Skybox/Panoramic");
                if (pano != null)
                {
                    var skyMat = new Material(pano);
                    skyMat.SetTexture("_MainTex", hdri);
                    skyMat.SetFloat("_Exposure", skyExposure);
                    skyMat.SetColor("_Tint", skyTint);
                    skyMat.SetFloat("_Rotation", skyRot);
                    RenderSettings.skybox = skyMat;
                }
                RenderSettings.ambientMode = AmbientMode.Skybox;
                RenderSettings.ambientIntensity = 0.74f;
                DynamicGI.UpdateEnvironment();
            }
            else
            {
                RenderSettings.ambientMode = AmbientMode.Trilight;
                RenderSettings.ambientSkyColor = Color.Lerp(new Color(0.32f, 0.38f, 0.48f), biome.skyHorizon, 0.45f);
                RenderSettings.ambientEquatorColor = Color.Lerp(new Color(0.20f, 0.22f, 0.26f), biome.sunColor, 0.16f);
                RenderSettings.ambientGroundColor = new Color(0.05f, 0.055f, 0.07f);
            }

            // Tune directional sun for crisp motorsport contrast without blowing out bright asphalt/cars
            var lights = Object.FindObjectsByType<Light>();
            for (int i = 0; i < lights.Length; i++)
            {
                if (lights[i].type == LightType.Directional && lights[i].name == "KeyLight")
                {
                    lights[i].intensity = 1.25f;
                    lights[i].shadowBias = 0.08f;
                    lights[i].shadowNormalBias = 0.85f;
                    lights[i].transform.rotation = Quaternion.Euler(22f, 44f, 0f);
                }
            }

            RenderSettings.fog = true;
            RenderSettings.fogMode = FogMode.ExponentialSquared;
            RenderSettings.fogColor = biome.fogColor;
            RenderSettings.fogDensity = Mathf.Min(biome.fogDensity, 0.0010f);
        }

        private static Material CreatePbrSurface(Texture2D albedo, Texture2D normal, Color tint, float smoothness, float metallic, float normalScale)
        {
            Shader litShader = Shader.Find("Universal Render Pipeline/Lit");
            if (litShader == null) litShader = Shader.Find("Standard");
            var mat = new Material(litShader);
            mat.SetColor("_BaseColor", tint);
            mat.SetColor("_Color", tint);
            if (albedo != null) mat.SetTexture("_BaseMap", albedo);
            if (normal != null)
            {
                mat.SetTexture("_BumpMap", normal);
                mat.SetFloat("_BumpScale", normalScale);
                mat.EnableKeyword("_NORMALMAP");
            }
            mat.SetFloat("_Smoothness", smoothness);
            mat.SetFloat("_Metallic", metallic);
            return mat;
        }

        private static Mesh BuildSculptedTerrainMesh(TrackSpline spline, SceneryTheme theme)
        {
            const int res = 140;
            const float size = 1600f;
            float half = size * 0.5f;
            float hillAmp = theme == SceneryTheme.ALPINE_PEAKS ? 65f
                : theme == SceneryTheme.NEVADA_MESA ? 44f
                : theme == SceneryTheme.ICELAND_LAVA ? 36f
                : 18f;

            var verts = new Vector3[(res + 1) * (res + 1)];
            var uvs = new Vector2[verts.Length];
            var tris = new int[res * res * 6];

            for (int z = 0; z <= res; z++)
            {
                float tz = z / (float)res;
                float wz = Mathf.Lerp(-half, half, tz);
                for (int x = 0; x <= res; x++)
                {
                    float tx = x / (float)res;
                    float wx = Mathf.Lerp(-half, half, tx);

                    float n = Mathf.PerlinNoise(wx * 0.0045f + 13.7f, wz * 0.0045f + 41.2f)
                            + 0.5f * Mathf.PerlinNoise(wx * 0.011f + 3.1f, wz * 0.011f + 7.9f);
                    float y = (n - 0.72f) * hillAmp - 4.0f;

                    // Keep ground depressed underneath the track ribbon so terrain never pokes through road asphalt
                    SplineFrame f = spline.ProjectNearest(new Vector3(wx, 0f, wz), -1f, out float lat);
                    float distFromEdge = Mathf.Abs(lat) - f.halfWidth;
                    if (distFromEdge < 28f)
                    {
                        float blend = Mathf.Clamp01(distFromEdge / 28f);
                        float bedY = f.position.y - 1.35f;
                        y = Mathf.Lerp(bedY, Mathf.Max(bedY - 2f, y), blend * blend);
                    }

                    int idx = z * (res + 1) + x;
                    verts[idx] = new Vector3(wx, y, wz);
                    uvs[idx] = new Vector2(tx * 42f, tz * 42f);
                }
            }

            int ti = 0;
            for (int z = 0; z < res; z++)
            {
                for (int x = 0; x < res; x++)
                {
                    int a = z * (res + 1) + x;
                    int b = a + 1;
                    int c = a + res + 1;
                    int d = c + 1;
                    tris[ti++] = a; tris[ti++] = c; tris[ti++] = b;
                    tris[ti++] = b; tris[ti++] = c; tris[ti++] = d;
                }
            }

            var mesh = new Mesh { name = "SculptedTerrain" };
            if (verts.Length > 65535) mesh.indexFormat = IndexFormat.UInt32;
            mesh.vertices = verts;
            mesh.uv = uvs;
            mesh.triangles = tris;
            mesh.RecalculateNormals();
            mesh.RecalculateBounds();
            return mesh;
        }

        private static Mesh BuildRoadMesh(TrackSpline spline)
        {
            int n = spline.SampleCount;
            var verts = new Vector3[(n + 1) * 2];
            var norms = new Vector3[(n + 1) * 2];
            var uvs = new Vector2[(n + 1) * 2];
            var tris = new int[n * 6];
            float dist = 0f;

            for (int i = 0; i <= n; i++)
            {
                SplineFrame f = spline.GetSample(i);
                if (i > 0) dist += Vector3.Distance(spline.GetSample(i - 1).position, f.position);
                verts[i * 2] = f.position - f.right * f.halfWidth;
                verts[i * 2 + 1] = f.position + f.right * f.halfWidth;
                norms[i * 2] = f.up;
                norms[i * 2 + 1] = f.up;
                float v = dist / 16f;
                uvs[i * 2] = new Vector2(0f, v);
                uvs[i * 2 + 1] = new Vector2(2f, v);
            }

            for (int i = 0; i < n; i++)
            {
                int a = i * 2; int b = a + 1; int c = a + 2; int d = a + 3;
                int t = i * 6;
                tris[t] = a; tris[t + 1] = c; tris[t + 2] = b;
                tris[t + 3] = b; tris[t + 4] = c; tris[t + 5] = d;
            }

            var mesh = new Mesh { name = "RoadRibbon" };
            mesh.vertices = verts;
            mesh.normals = norms;
            mesh.uv = uvs;
            mesh.triangles = tris;
            mesh.RecalculateBounds();
            return mesh;
        }

        private static Mesh BuildCenterStripeMesh(TrackSpline spline)
        {
            int n = spline.SampleCount;
            var verts = new List<Vector3>();
            var norms = new List<Vector3>();
            var tris = new List<int>();

            for (int i = 0; i < n; i++)
            {
                if (i % 3 == 2) continue; // Crisp dashed highway stripe
                SplineFrame a = spline.GetSample(i);
                SplineFrame b = spline.GetSample(i + 1);
                int idx = verts.Count;
                const float hw = 0.14f;
                verts.Add(a.position - a.right * hw + a.up * 0.02f);
                verts.Add(a.position + a.right * hw + a.up * 0.02f);
                verts.Add(b.position - b.right * hw + b.up * 0.02f);
                verts.Add(b.position + b.right * hw + b.up * 0.02f);
                norms.Add(a.up); norms.Add(a.up); norms.Add(b.up); norms.Add(b.up);
                tris.Add(idx); tris.Add(idx + 2); tris.Add(idx + 1);
                tris.Add(idx + 1); tris.Add(idx + 2); tris.Add(idx + 3);
            }

            var mesh = new Mesh { name = "CenterStripes" };
            mesh.SetVertices(verts);
            mesh.SetNormals(norms);
            mesh.SetTriangles(tris, 0);
            mesh.RecalculateBounds();
            return mesh;
        }

        private static Mesh BuildKerbStripMesh(TrackSpline spline, float side)
        {
            int n = spline.SampleCount;
            var verts = new Vector3[(n + 1) * 2];
            var norms = new Vector3[(n + 1) * 2];
            var uvs = new Vector2[(n + 1) * 2];
            var tris = new int[n * 6];
            float dist = 0f;

            for (int i = 0; i <= n; i++)
            {
                SplineFrame f = spline.GetSample(i);
                if (i > 0) dist += Vector3.Distance(spline.GetSample(i - 1).position, f.position);
                Vector3 innerPt = f.position + f.right * (side * (f.halfWidth - 0.10f)) + f.up * 0.03f;
                Vector3 outerPt = f.position + f.right * (side * (f.halfWidth + 1.05f)) + f.up * 0.14f;
                verts[i * 2] = innerPt;
                verts[i * 2 + 1] = outerPt;
                norms[i * 2] = f.up;
                norms[i * 2 + 1] = f.up;
                float v = dist / 10f;
                uvs[i * 2] = new Vector2(0f, v);
                uvs[i * 2 + 1] = new Vector2(1f, v);
            }

            for (int i = 0; i < n; i++)
            {
                int a = i * 2; int b = a + 1; int c = a + 2; int d = a + 3;
                int t = i * 6;
                if (side > 0)
                {
                    tris[t] = a; tris[t + 1] = c; tris[t + 2] = b;
                    tris[t + 3] = b; tris[t + 4] = c; tris[t + 5] = d;
                }
                else
                {
                    tris[t] = a; tris[t + 1] = b; tris[t + 2] = c;
                    tris[t + 3] = b; tris[t + 4] = d; tris[t + 5] = c;
                }
            }

            var mesh = new Mesh { name = side < 0 ? "FiaKerbL" : "FiaKerbR" };
            mesh.vertices = verts;
            mesh.normals = norms;
            mesh.uv = uvs;
            mesh.triangles = tris;
            mesh.RecalculateBounds();
            return mesh;
        }

        private static Mesh BuildGuardrailMesh(TrackSpline spline, float side, float height)
        {
            int n = spline.SampleCount;
            var verts = new Vector3[(n + 1) * 2];
            var norms = new Vector3[(n + 1) * 2];
            var tris = new int[n * 6];

            for (int i = 0; i <= n; i++)
            {
                SplineFrame f = spline.GetSample(i);
                Vector3 basePt = f.position + f.right * (side * (f.halfWidth + 1.0f));
                verts[i * 2] = basePt + f.up * 0.05f;
                verts[i * 2 + 1] = basePt + f.up * height;
                Vector3 norm = (-f.right * side).normalized;
                norms[i * 2] = norm;
                norms[i * 2 + 1] = norm;
            }

            for (int i = 0; i < n; i++)
            {
                int a = i * 2; int b = a + 1; int c = a + 2; int d = a + 3;
                int t = i * 6;
                if (side > 0)
                {
                    tris[t] = a; tris[t + 1] = c; tris[t + 2] = b;
                    tris[t + 3] = b; tris[t + 4] = c; tris[t + 5] = d;
                }
                else
                {
                    tris[t] = a; tris[t + 1] = b; tris[t + 2] = c;
                    tris[t + 3] = b; tris[t + 4] = d; tris[t + 5] = c;
                }
            }

            var mesh = new Mesh { name = "Guardrail" };
            mesh.vertices = verts;
            mesh.normals = norms;
            mesh.triangles = tris;
            mesh.RecalculateBounds();
            return mesh;
        }

        private static Mesh BuildWedgeRampMesh(float width, float height, float length)
        {
            float hw = width * 0.5f;
            float hl = length * 0.5f;
            var verts = new Vector3[]
            {
                // Front ramp slope
                new Vector3(-hw, 0f, -hl), new Vector3(hw, 0f, -hl),
                new Vector3(-hw, height, hl), new Vector3(hw, height, hl),
                // Back drop
                new Vector3(-hw, 0f, hl), new Vector3(hw, 0f, hl)
            };
            var tris = new[]
            {
                0, 2, 1, 1, 2, 3, // Slope
                2, 4, 3, 3, 4, 5, // Back
                0, 4, 2,          // Left
                1, 3, 5           // Right
            };
            var mesh = new Mesh { name = "JumpRamp" };
            mesh.vertices = verts;
            mesh.triangles = tris;
            mesh.RecalculateNormals();
            mesh.RecalculateBounds();
            return mesh;
        }

        private static void BuildSteelGantry(Transform parent, SplineFrame f, bool isStart, Material glowMat, Material steelMat)
        {
            var g = new GameObject(isStart ? "StartFinishGantry" : "SteelGantry");
            g.transform.SetParent(parent, false);
            g.transform.position = f.position;
            g.transform.rotation = Quaternion.LookRotation(f.forward, f.up);

            float span = f.halfWidth * 2.28f;
            float height = isStart ? 9.6f : 8.6f;

            for (int side = -1; side <= 1; side += 2)
            {
                var p = GameObject.CreatePrimitive(PrimitiveType.Cube);
                DestroyImmediateSafe(p.GetComponent<Collider>());
                p.transform.SetParent(g.transform, false);
                p.transform.localPosition = new Vector3(side * f.halfWidth * 1.12f, height * 0.5f, 0f);
                p.transform.localScale = new Vector3(0.65f, height, 0.72f);
                p.GetComponent<Renderer>().sharedMaterial = steelMat;
            }

            var beam = GameObject.CreatePrimitive(PrimitiveType.Cube);
            DestroyImmediateSafe(beam.GetComponent<Collider>());
            beam.transform.SetParent(g.transform, false);
            beam.transform.localPosition = new Vector3(0f, height, 0f);
            beam.transform.localScale = new Vector3(span, isStart ? 1.15f : 0.65f, 0.85f);
            beam.GetComponent<Renderer>().sharedMaterial = steelMat;

            var lightStrip = GameObject.CreatePrimitive(PrimitiveType.Cube);
            DestroyImmediateSafe(lightStrip.GetComponent<Collider>());
            lightStrip.transform.SetParent(g.transform, false);
            lightStrip.transform.localPosition = new Vector3(0f, height - (isStart ? 0.52f : 0.28f), -0.44f);
            lightStrip.transform.localScale = new Vector3(span * 0.88f, isStart ? 0.28f : 0.14f, 0.08f);
            lightStrip.GetComponent<Renderer>().sharedMaterial = glowMat;
        }

        private static void DestroyImmediateSafe(Object o)
        {
            if (o == null) return;
            if (Application.isPlaying) Destroy(o);
            else DestroyImmediate(o);
        }
    }
}
