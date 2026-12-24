using System.Collections.Generic;
using NitroApex.Core;
using UnityEngine;

namespace NitroApex.Rendering
{
    /// <summary>
    /// Assembles realistic ~20,000-triangle CC0 PBR .glb supercars from NitroAssetDatabase,
    /// normalizes scale & orientation (+Z nose forward, tires grounded at y=0), transfers glTF
    /// textures into NitroApex/RealCarPBR for clearcoat HDRI reflections and hue-selective paint
    /// tinting, and attaches dynamic lighting, exhaust nitro cones, drift smoke, and contact shadow.
    /// </summary>
    public static class RealCarAssembler
    {
        public static SupercarRigRefs BuildSupercar(SupercarId id, CarCustomization custom, Transform parent, bool isShowcase = false)
        {
            var spec = SupercarCatalog.Get(id);
            var db = NitroAssetDatabase.Instance;

            var root = new GameObject("RealCar_" + spec.shortCode);
            if (parent != null) root.transform.SetParent(parent, false);

            var rig = root.AddComponent<SupercarRigRefs>();
            rig.carId = id;
            rig.glbSlug = spec.glbSlug;
            rig.wheelRadius = spec.visual.wheelRadius;
            rig.bodyLength = spec.visual.bodyLength;
            rig.bodyWidth = spec.visual.bodyWidth;
            rig.bodyHeight = spec.visual.bodyHeight;

            var chassisPivot = new GameObject("ChassisPivot").transform;
            chassisPivot.SetParent(root.transform, false);
            rig.chassisPivot = chassisPivot;

            var modelRoot = new GameObject("ModelRoot").transform;
            modelRoot.SetParent(chassisPivot, false);
            rig.modelRoot = modelRoot;

            GameObject prefab = db != null ? db.GetCarPrefab(spec.glbSlug) : null;
            if (prefab != null)
            {
                GameObject inst = Object.Instantiate(prefab, modelRoot, false);
                inst.name = spec.glbSlug;
                rig.hasRealGlb = true;

                // Strip any collider bundled with the imported GLB so our PhysX rig owns collisions
                foreach (var col in inst.GetComponentsInChildren<Collider>(true))
                    DestroySafe(col);

                // Normalize scale so longest horizontal dimension matches real-world spec.visual.bodyLength
                Bounds rawBounds = ComputeRendererBounds(inst);
                float rawLen = Mathf.Max(rawBounds.size.x, rawBounds.size.z, 0.01f);
                float targetLen = Mathf.Clamp(spec.visual.bodyLength, 4.1f, 5.1f);
                float scale = targetLen / rawLen;
                inst.transform.localScale = Vector3.one * scale;

                // If the model is oriented along X instead of Z, rotate 90° Y first
                rawBounds = ComputeRendererBounds(inst);
                if (rawBounds.size.x > rawBounds.size.z * 1.15f)
                {
                    inst.transform.localRotation = Quaternion.Euler(0f, 90f, 0f);
                    rawBounds = ComputeRendererBounds(inst);
                }

                // Auto-check nose orientation: low splitter/hood should face +Z, high wing/rear deck at -Z
                if (ShouldFlip180ForForwardZ(inst, rawBounds))
                {
                    inst.transform.localRotation = Quaternion.Euler(0f, 180f, 0f) * inst.transform.localRotation;
                    rawBounds = ComputeRendererBounds(inst);
                }

                // Center XZ around origin and seat lowest point (tire contact patch) precisely at y = 0
                Vector3 center = rawBounds.center;
                Vector3 offset = new Vector3(-center.x, -rawBounds.min.y, -center.z);
                inst.transform.localPosition += offset;

                Bounds finalBounds = ComputeRendererBounds(inst);
                rig.localBounds = finalBounds;
                rig.bodyLength = finalBounds.size.z;
                rig.bodyWidth = finalBounds.size.x;
                rig.bodyHeight = finalBounds.size.y;

                // Upgrade glTFast PBR materials: multi-part untextured Blender cars get dedicated URP metallic/glass/carbon/alloy/LED slots;
                // single-mesh textured glTF cars keep NitroApex/RealCarPBR preserving diffuse/ORM/normal maps.
                Shader carShader = db != null && db.realCarShader != null ? db.realCarShader : Shader.Find("NitroApex/RealCarPBR");
                UpgradeGlbMaterials(inst, rig, carShader, custom, spec);

                // Group separated multi-part wheel meshes (_Wheel_FL_, _FR_, _RL_, _RR_) under wheel pivots for real PhysX spinning & steering
                SetupSeparatedWheelPivots(inst, chassisPivot, rig);
            }
            else
            {
                Debug.LogWarning($"[RealCarAssembler] Missing GLB prefab for '{spec.glbSlug}' ({spec.id}). Run NitroApex/Build Main Scene to populate NitroAssetDatabase.");
                var fallback = GameObject.CreatePrimitive(PrimitiveType.Cube);
                DestroySafe(fallback.GetComponent<Collider>());
                fallback.transform.SetParent(modelRoot, false);
                fallback.transform.localPosition = new Vector3(0f, spec.visual.bodyHeight * 0.5f, 0f);
                fallback.transform.localScale = new Vector3(spec.visual.bodyWidth, spec.visual.bodyHeight * 0.6f, spec.visual.bodyLength);
                var fm = CreateLitMaterial(NitroPalette.FromArgb(custom != null ? custom.paintArgb : spec.defaultPaintArgb), 0.85f, 0.35f);
                fallback.GetComponent<Renderer>().sharedMaterial = fm;
                rig.bodyMaterial = fm;
                rig.carPbrMaterials.Add(fm);
                rig.localBounds = new Bounds(new Vector3(0f, spec.visual.bodyHeight * 0.5f, 0f), new Vector3(spec.visual.bodyWidth, spec.visual.bodyHeight, spec.visual.bodyLength));
            }

            // Soft grounded contact shadow beneath tires
            BuildContactShadow(chassisPivot, rig);

            // Real 3D customizer hardware: rear aero diffusers (D1..D4) & 3D wheel rim accent rings (W1..W4)
            BuildRearDiffuser(chassisPivot, rig);
            BuildWheelAccentRings(chassisPivot, rig);

            // Dynamic automotive lighting (headlights, beam cones, taillights, brake glow, soft underglow)
            BuildLightingAndFx(chassisPivot, rig, spec, custom, isShowcase);

            // Ensure visual customization applied
            ApplyCustomization(rig, custom);

            return rig;
        }

        private static bool ShouldFlip180ForForwardZ(GameObject inst, Bounds bounds)
        {
            var mfs = inst.GetComponentsInChildren<MeshFilter>(true);
            float frontMaxY = float.MinValue;
            float rearMaxY = float.MinValue;
            float zSpan = Mathf.Max(bounds.size.z, 0.01f);
            float posThresh = bounds.center.z + zSpan * 0.28f;
            float negThresh = bounds.center.z - zSpan * 0.28f;
            int posCount = 0;
            int negCount = 0;

            for (int i = 0; i < mfs.Length; i++)
            {
                Mesh mesh = mfs[i].sharedMesh;
                if (mesh == null) continue;
                var verts = mesh.vertices;
                Transform t = mfs[i].transform;
                int step = Mathf.Max(1, verts.Length / 1500);
                for (int v = 0; v < verts.Length; v += step)
                {
                    Vector3 wp = t.TransformPoint(verts[v]);
                    if (wp.z > posThresh)
                    {
                        posCount++;
                        if (wp.y > frontMaxY) frontMaxY = wp.y;
                    }
                    else if (wp.z < negThresh)
                    {
                        negCount++;
                        if (wp.y > rearMaxY) rearMaxY = wp.y;
                    }
                }
            }

            if (posCount < 8 || negCount < 8) return false;
            // If +Z end is significantly taller than -Z end, the tall rear deck/wing is backwards -> flip 180°
            return frontMaxY > rearMaxY + bounds.size.y * 0.14f;
        }

        private static Bounds ComputeRendererBounds(GameObject go)
        {
            var renderers = go.GetComponentsInChildren<Renderer>(true);
            bool hasAny = false;
            Bounds b = new Bounds(go.transform.position, Vector3.zero);
            for (int i = 0; i < renderers.Length; i++)
            {
                if (!renderers[i].enabled) continue;
                if (!hasAny)
                {
                    b = renderers[i].bounds;
                    hasAny = true;
                }
                else
                {
                    b.Encapsulate(renderers[i].bounds);
                }
            }
            return b;
        }

        private static void SetupSeparatedWheelPivots(GameObject inst, Transform chassisPivot, SupercarRigRefs rig)
        {
            string[] tokens = { "_wheel_fl_", "_wheel_fr_", "_wheel_rl_", "_wheel_rr_" };
            string[] pivotNames = { "WheelPivot_FL", "WheelPivot_FR", "WheelPivot_RL", "WheelPivot_RR" };
            var allTransforms = inst.GetComponentsInChildren<Transform>(true);
            int foundCorners = 0;

            for (int c = 0; c < 4; c++)
            {
                string tok = tokens[c];
                var matches = new List<Transform>();
                Bounds cornerBounds = default;
                bool hasBounds = false;

                for (int i = 0; i < allTransforms.Length; i++)
                {
                    var t = allTransforms[i];
                    if (t == null || string.IsNullOrEmpty(t.name)) continue;
                    string lower = t.name.ToLowerInvariant();
                    if (!lower.Contains(tok)) continue;
                    var mr = t.GetComponent<Renderer>();
                    if (mr == null) continue;
                    matches.Add(t);
                    if (!hasBounds) { cornerBounds = mr.bounds; hasBounds = true; }
                    else cornerBounds.Encapsulate(mr.bounds);
                }

                if (matches.Count == 0 || !hasBounds) continue;

                var pivotGo = new GameObject(pivotNames[c]);
                pivotGo.transform.SetParent(chassisPivot, false);
                pivotGo.transform.position = cornerBounds.center;
                pivotGo.transform.rotation = chassisPivot.rotation;

                for (int i = 0; i < matches.Count; i++)
                    matches[i].SetParent(pivotGo.transform, true);

                rig.wheelMeshes[c] = pivotGo.transform;
                if (c == 0)
                    rig.wheelRadius = Mathf.Clamp(cornerBounds.extents.y, 0.28f, 0.56f);
                foundCorners++;
            }

            rig.hasSeparatedWheels = foundCorners == 4;
        }

        private static void UpgradeGlbMaterials(GameObject inst, SupercarRigRefs rig, Shader carShader, CarCustomization custom, SupercarSpec spec)
        {
            Shader urpLit = Shader.Find("Universal Render Pipeline/Lit");
            if (urpLit == null) urpLit = Shader.Find("Standard");
            Color paintCol = NitroPalette.FromArgb(custom != null ? custom.paintArgb : spec.defaultPaintArgb);
            Color headCol = custom != null ? CosmeticCatalog.HeadlightColor(custom.lightKitStyle) : Color.white;
            var matCache = new Dictionary<Material, Material>();

            var renderers = inst.GetComponentsInChildren<Renderer>(true);
            for (int r = 0; r < renderers.Length; r++)
            {
                var ren = renderers[r];
                var mats = ren.sharedMaterials;
                var upgraded = new Material[mats.Length];
                for (int m = 0; m < mats.Length; m++)
                {
                    var src = mats[m];
                    if (src == null) continue;

                    if (matCache.TryGetValue(src, out Material cached))
                    {
                        upgraded[m] = cached;
                        continue;
                    }

                    Texture baseMap = TryGetTex(src, "baseColorTexture", "_BaseMap", "_MainTex");
                    Texture ormMap = TryGetTex(src, "metallicRoughnessTexture", "_MetallicGlossMap", "_OcclusionMap");
                    Texture normalMap = TryGetTex(src, "normalTexture", "_BumpMap");

                    Material dst;
                    if (baseMap != null && carShader != null)
                    {
                        // Textured single-mesh glTF car -> NitroApex/RealCarPBR
                        dst = new Material(carShader) { name = src.name + "_RealCarPBR" };
                        dst.SetTexture("_BaseMap", baseMap);
                        if (ormMap != null) dst.SetTexture("_MetallicGlossMap", ormMap);
                        if (normalMap != null)
                        {
                            dst.SetTexture("_BumpMap", normalMap);
                            dst.SetFloat("_BumpScale", 1.0f);
                        }
                        dst.SetColor("_BaseColor", Color.white);
                        dst.SetFloat("_MetallicScale", 1.0f);
                        dst.SetFloat("_RoughnessScale", 0.78f);
                        dst.SetFloat("_Clearcoat", 0.90f);
                        dst.SetFloat("_ClearcoatSmoothness", 0.95f);
                        dst.SetFloat("_EnvReflectionStrength", 1.05f);
                        rig.carPbrMaterials.Add(dst);
                        if (rig.bodyMaterial == null) rig.bodyMaterial = dst;
                    }
                    else
                    {
                        // Hand-modeled multi-part Blender car -> dedicated realistic URP PBR + NitroSupercar clearcoat slots
                        string nm = (src.name ?? "").ToLowerInvariant();
                        Shader supercarShader = NitroAssetDatabase.Instance != null && NitroAssetDatabase.Instance.supercarShader != null
                            ? NitroAssetDatabase.Instance.supercarShader
                            : Shader.Find("Universal Render Pipeline/NitroSupercar");

                        if (nm.Contains("paint") && supercarShader != null)
                        {
                            dst = new Material(supercarShader) { name = src.name + "_NitroSupercar" };
                            dst.SetColor("_PaintColor", paintCol);
                            dst.SetColor("_AccentColor", NitroPalette.NeonCyan);
                            dst.SetFloat("_FinishType", CosmeticCatalog.FinishTypeForArgb(custom != null ? custom.paintArgb : spec.defaultPaintArgb));
                            dst.SetFloat("_Metallic", 0.78f);
                            dst.SetFloat("_Smoothness", 0.94f);
                            dst.SetFloat("_RimIntensity", 0.10f);
                            dst.SetFloat("_FlakeStrength", 0.08f);
                            rig.paintSlotMaterials.Add(dst);
                            if (rig.bodyMaterial == null) rig.bodyMaterial = dst;
                        }
                        else
                        {
                            dst = new Material(urpLit) { name = src.name + "_MultiPBR" };

                            if (nm.Contains("paint"))
                            {
                                dst.SetColor("_BaseColor", paintCol);
                                dst.SetFloat("_Metallic", 0.72f);
                                dst.SetFloat("_Smoothness", 0.93f);
                                rig.paintSlotMaterials.Add(dst);
                                if (rig.bodyMaterial == null) rig.bodyMaterial = dst;
                            }
                            else if (nm.Contains("glass"))
                            {
                                dst.SetColor("_BaseColor", new Color(0.03f, 0.04f, 0.06f, 1f));
                                dst.SetFloat("_Metallic", 0.16f);
                                dst.SetFloat("_Smoothness", 0.98f);
                            }
                            else if (nm.Contains("carbon"))
                            {
                                dst.SetColor("_BaseColor", new Color(0.24f, 0.25f, 0.28f));
                                dst.SetTexture("_BaseMap", ProceduralTextureLibrary.CarbonAlbedo());
                                dst.SetTexture("_BumpMap", ProceduralTextureLibrary.CarbonNormal());
                                dst.EnableKeyword("_NORMALMAP");
                                dst.SetFloat("_BumpScale", 0.65f);
                                dst.SetTextureScale("_BaseMap", new Vector2(6f, 6f));
                                dst.SetTextureScale("_BumpMap", new Vector2(6f, 6f));
                                dst.SetFloat("_Metallic", 0.22f);
                                dst.SetFloat("_Smoothness", 0.50f);
                            }
                            else if (nm.Contains("light_white") || nm.Contains("headlight"))
                            {
                                dst.SetColor("_BaseColor", Color.white);
                                dst.SetFloat("_Smoothness", 0.90f);
                                dst.EnableKeyword("_EMISSION");
                                dst.SetColor("_EmissionColor", headCol * 4.2f);
                                rig.headlightMaterial = dst;
                            }
                            else if (nm.Contains("light_red") || nm.Contains("taillight"))
                            {
                                dst.SetColor("_BaseColor", NitroPalette.RaceRed);
                                dst.SetFloat("_Smoothness", 0.85f);
                                dst.EnableKeyword("_EMISSION");
                                dst.SetColor("_EmissionColor", NitroPalette.RaceRed * 3.0f);
                                rig.taillightMaterial = dst;
                            }
                            else if (nm.Contains("tyre") || nm.Contains("tire") || nm.Contains("tread"))
                            {
                                dst.SetColor("_BaseColor", new Color(0.055f, 0.058f, 0.064f));
                                dst.SetFloat("_Metallic", 0.0f);
                                dst.SetFloat("_Smoothness", 0.14f);
                            }
                            else if (nm.Contains("brake"))
                            {
                                dst.SetColor("_BaseColor", new Color(0.72f, 0.74f, 0.78f));
                                dst.SetTexture("_BaseMap", ProceduralTextureLibrary.BrakeRotorAlbedo());
                                dst.SetFloat("_Metallic", 0.85f);
                                dst.SetFloat("_Smoothness", 0.68f);
                                dst.EnableKeyword("_EMISSION");
                                dst.SetColor("_EmissionColor", Color.black);
                                if (rig.brakeMaterial == null) rig.brakeMaterial = dst;
                            }
                            else if (nm.Contains("metal") || nm.Contains("rim") || nm.Contains("spokes") || nm.Contains("hub")
                                  || nm.Contains("disc") || nm.Contains("cover") || nm.Contains("lip") || nm.Contains("ring")
                                  || nm.Contains("nut") || nm.Contains("cap"))
                            {
                                dst.SetColor("_BaseColor", new Color(0.58f, 0.62f, 0.68f));
                                dst.SetFloat("_Metallic", 0.88f);
                                dst.SetFloat("_Smoothness", 0.84f);
                                if (rig.wheelRimMaterial == null) rig.wheelRimMaterial = dst;
                            }
                            else
                            {
                                // Trim, intake, void, dark aero
                                dst.SetColor("_BaseColor", new Color(0.05f, 0.055f, 0.065f));
                                dst.SetTexture("_BumpMap", ProceduralTextureLibrary.CarbonNormal());
                                dst.EnableKeyword("_NORMALMAP");
                                dst.SetFloat("_BumpScale", 0.40f);
                                dst.SetFloat("_Metallic", 0.22f);
                                dst.SetFloat("_Smoothness", 0.36f);
                            }
                        }
                    }

                    matCache[src] = dst;
                    upgraded[m] = dst;
                }
                ren.sharedMaterials = upgraded;
                ren.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.On;
                ren.receiveShadows = true;
            }
        }

        private static Texture TryGetTex(Material mat, params string[] names)
        {
            for (int i = 0; i < names.Length; i++)
            {
                if (mat.HasProperty(names[i]))
                {
                    Texture t = mat.GetTexture(names[i]);
                    if (t != null) return t;
                }
            }
            return null;
        }

        private static void BuildContactShadow(Transform chassisPivot, SupercarRigRefs rig)
        {
            var shadowPlane = GameObject.CreatePrimitive(PrimitiveType.Quad);
            DestroySafe(shadowPlane.GetComponent<Collider>());
            shadowPlane.name = "ContactShadow";
            shadowPlane.transform.SetParent(chassisPivot, false);
            shadowPlane.transform.localPosition = new Vector3(0f, 0.015f, 0f);
            shadowPlane.transform.localRotation = Quaternion.Euler(90f, 0f, 0f);
            shadowPlane.transform.localScale = new Vector3(rig.bodyWidth * 0.94f, rig.bodyLength * 0.94f, 1f);

            Shader unlit = Shader.Find("Universal Render Pipeline/Unlit");
            if (unlit == null) unlit = Shader.Find("Unlit/Transparent");
            var mat = new Material(unlit);
            mat.SetTexture("_BaseMap", ProceduralTextureLibrary.SoftContactShadow());
            mat.SetColor("_BaseColor", new Color(0f, 0f, 0f, 0.52f));
            mat.SetFloat("_Surface", 1f);
            mat.renderQueue = 2990;
            mat.SetInt("_SrcBlend", (int)UnityEngine.Rendering.BlendMode.SrcAlpha);
            mat.SetInt("_DstBlend", (int)UnityEngine.Rendering.BlendMode.OneMinusSrcAlpha);
            mat.SetInt("_ZWrite", 0);
            mat.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");

            var mr = shadowPlane.GetComponent<Renderer>();
            mr.sharedMaterial = mat;
            mr.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off;
            mr.receiveShadows = false;
        }

        private static void BuildLightingAndFx(Transform chassisPivot, SupercarRigRefs rig, SupercarSpec spec, CarCustomization custom, bool isShowcase)
        {
            float halfL = rig.bodyLength * 0.48f;
            float halfW = rig.bodyWidth * 0.34f;
            float lightH = Mathf.Clamp(rig.bodyHeight * 0.42f, 0.42f, 0.65f);

            // Real GLB cars already have sculpted LED headlights & taillights baked in.
            // Attach real Spotlight beams for racing without blocky primitive cubes sticking out!
            Color headCol = custom != null ? CosmeticCatalog.HeadlightColor(custom.lightKitStyle) : Color.white;
            if (rig.headlightMaterial == null)
                rig.headlightMaterial = CreateEmissiveMaterial(headCol, headCol * 2.4f);
            for (int side = -1; side <= 1; side += 2)
            {
                if (!isShowcase)
                {
                    var spotGo = new GameObject(side < 0 ? "HeadSpotL" : "HeadSpotR");
                    spotGo.transform.SetParent(chassisPivot, false);
                    spotGo.transform.localPosition = new Vector3(side * halfW * 0.78f, lightH, halfL);
                    spotGo.transform.localRotation = Quaternion.Euler(7f, 0f, 0f);
                    var sl = spotGo.AddComponent<Light>();
                    sl.type = LightType.Spot;
                    sl.color = headCol;
                    sl.intensity = 18f;
                    sl.range = 42f;
                    sl.spotAngle = 48f;
                    sl.shadows = LightShadows.None;
                    rig.headlightSpots[side < 0 ? 0 : 1] = sl;
                }
            }

            // Keep material reference for brake-intensity modulation without blocky rear cubes
            if (rig.taillightMaterial == null)
                rig.taillightMaterial = CreateEmissiveMaterial(NitroPalette.RaceRed, NitroPalette.RaceRed * 1.6f);

            // Subtle optional underglow (kept tasteful, zero toy-neon wash)
            Color glowCol = custom != null ? NitroPalette.FromArgb(custom.underglowArgb) : NitroPalette.FromHex(0x38BDF8);
            var glowGo = new GameObject("UnderglowLight");
            glowGo.transform.SetParent(chassisPivot, false);
            glowGo.transform.localPosition = new Vector3(0f, 0.24f, 0f);
            var ul = glowGo.AddComponent<Light>();
            ul.type = LightType.Point;
            ul.color = glowCol;
            ul.intensity = 0.0f; // Off by default unless user picks a custom LightKit
            ul.range = 4.2f;
            ul.shadows = LightShadows.None;
            rig.underglowLight = ul;

            // Sleek translucent additive exhaust nitro flame cones
            Shader unlitCone = Shader.Find("Universal Render Pipeline/Unlit");
            if (unlitCone == null) unlitCone = Shader.Find("Unlit/Transparent");
            rig.nitroConeMaterial = new Material(unlitCone);
            rig.nitroConeMaterial.SetColor("_BaseColor", new Color(0.25f, 0.78f, 1.0f, 0.55f));
            rig.nitroConeMaterial.SetFloat("_Surface", 1f);
            rig.nitroConeMaterial.SetInt("_SrcBlend", (int)UnityEngine.Rendering.BlendMode.SrcAlpha);
            rig.nitroConeMaterial.SetInt("_DstBlend", (int)UnityEngine.Rendering.BlendMode.One);
            rig.nitroConeMaterial.SetInt("_ZWrite", 0);
            rig.nitroConeMaterial.renderQueue = 3050;
            rig.nitroConeMaterial.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");

            for (int i = 0; i < 2; i++)
            {
                float sx = (i == 0 ? -0.26f : 0.26f);
                var cone = GameObject.CreatePrimitive(PrimitiveType.Capsule);
                DestroySafe(cone.GetComponent<Collider>());
                cone.name = "NitroFlame_" + i;
                cone.transform.SetParent(chassisPivot, false);
                cone.transform.localPosition = new Vector3(sx, 0.28f, -halfL - 0.12f);
                cone.transform.localRotation = Quaternion.Euler(90f, 0f, 0f);
                cone.transform.localScale = new Vector3(0.08f, 0.34f, 0.08f);
                var cmr = cone.GetComponent<Renderer>();
                cmr.sharedMaterial = rig.nitroConeMaterial;
                cmr.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off;
                cone.SetActive(false);
                rig.nitroCones[i] = cone;
            }

            // Drift smoke, nitro sparks & collision metal spark burst emitters
            rig.driftSmokeLeft = CreateSmokeEmitter(chassisPivot, "DriftSmokeL", new Vector3(-halfW * 0.95f, 0.18f, -halfL * 0.62f));
            rig.driftSmokeRight = CreateSmokeEmitter(chassisPivot, "DriftSmokeR", new Vector3(halfW * 0.95f, 0.18f, -halfL * 0.62f));
            rig.nitroSparks = CreateSparkEmitter(chassisPivot, "NitroSparks", new Vector3(0f, 0.28f, -halfL - 0.1f));
            rig.impactSparks = CreateImpactSparkEmitter(chassisPivot, "ImpactSparks", new Vector3(0f, 0.48f, 0f));

            // Soft additive underglow halo quad hugging the asphalt
            BuildUnderglowPlane(chassisPivot, rig, glowCol);

            // Subtle additive headlight beam cones for racing night/sunset drama
            if (!isShowcase)
                BuildHeadlightBeams(chassisPivot, rig, headCol, halfW, lightH, halfL);

            // Rear tire drift skidmark trails during active races
            if (!isShowcase)
            {
                Material skidMat = CreateSkidMaterial();
                rig.skidLeft = CreateSkidTrail(chassisPivot, "SkidL", new Vector3(-halfW * 0.86f, 0.035f, -halfL * 0.58f), skidMat);
                rig.skidRight = CreateSkidTrail(chassisPivot, "SkidR", new Vector3(halfW * 0.86f, 0.035f, -halfL * 0.58f), skidMat);
            }
        }

        private static Material CreateSkidMaterial()
        {
            Shader s = Shader.Find("Universal Render Pipeline/Unlit");
            if (s == null) s = Shader.Find("Unlit/Transparent");
            var m = new Material(s);
            m.SetColor("_BaseColor", new Color(0.04f, 0.04f, 0.05f, 0.65f));
            m.SetFloat("_Surface", 1f);
            m.SetInt("_SrcBlend", (int)UnityEngine.Rendering.BlendMode.SrcAlpha);
            m.SetInt("_DstBlend", (int)UnityEngine.Rendering.BlendMode.OneMinusSrcAlpha);
            m.SetInt("_ZWrite", 0);
            m.renderQueue = 2995;
            m.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
            return m;
        }

        private static TrailRenderer CreateSkidTrail(Transform parent, string name, Vector3 localPos, Material mat)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            go.transform.localPosition = localPos;
            var tr = go.AddComponent<TrailRenderer>();
            tr.time = 2.8f;
            tr.minVertexDistance = 0.25f;
            tr.startWidth = 0.26f;
            tr.endWidth = 0.22f;
            tr.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off;
            tr.receiveShadows = false;
            tr.emitting = false;
            tr.sharedMaterial = mat;
            return tr;
        }

        private static ParticleSystem CreateSmokeEmitter(Transform parent, string name, Vector3 localPos)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            go.transform.localPosition = localPos;
            var ps = go.AddComponent<ParticleSystem>();
            var main = ps.main;
            main.loop = true;
            main.startLifetime = 0.65f;
            main.startSpeed = 1.6f;
            main.startSize = 0.65f;
            main.startColor = new Color(0.86f, 0.88f, 0.92f, 0.34f);
            main.simulationSpace = ParticleSystemSimulationSpace.World;
            var em = ps.emission;
            em.rateOverTime = 0f;
            var ren = ps.GetComponent<ParticleSystemRenderer>();
            ren.material = CreateUnlitParticleMaterial(new Color(0.90f, 0.92f, 0.95f, 0.35f));
            return ps;
        }

        private static ParticleSystem CreateSparkEmitter(Transform parent, string name, Vector3 localPos)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            go.transform.localPosition = localPos;
            go.transform.localRotation = Quaternion.Euler(0f, 180f, 0f);
            var ps = go.AddComponent<ParticleSystem>();
            var main = ps.main;
            main.loop = true;
            main.startLifetime = 0.28f;
            main.startSpeed = 9f;
            main.startSize = 0.11f;
            main.startColor = new Color(0.45f, 0.85f, 1.0f, 1.0f);
            main.simulationSpace = ParticleSystemSimulationSpace.World;
            var em = ps.emission;
            em.rateOverTime = 0f;
            var ren = ps.GetComponent<ParticleSystemRenderer>();
            ren.material = CreateEmissiveMaterial(new Color(0.55f, 0.90f, 1.0f), new Color(0.5f, 0.9f, 1.0f) * 3.5f);
            return ps;
        }

        private static ParticleSystem CreateImpactSparkEmitter(Transform parent, string name, Vector3 localPos)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            go.transform.localPosition = localPos;
            var ps = go.AddComponent<ParticleSystem>();
            var main = ps.main;
            main.playOnAwake = false;
            main.loop = false;
            main.maxParticles = 64;
            main.startLifetime = new ParticleSystem.MinMaxCurve(0.22f, 0.52f);
            main.startSpeed = new ParticleSystem.MinMaxCurve(5.5f, 13.5f);
            main.startSize = new ParticleSystem.MinMaxCurve(0.05f, 0.11f);
            main.gravityModifier = 1.35f;
            main.startColor = new Color(1.0f, 0.72f, 0.24f, 1.0f);
            main.simulationSpace = ParticleSystemSimulationSpace.World;
            var em = ps.emission;
            em.rateOverTime = 0f;
            var shape = ps.shape;
            shape.shapeType = ParticleSystemShapeType.Hemisphere;
            shape.radius = 0.35f;
            var ren = ps.GetComponent<ParticleSystemRenderer>();
            ren.renderMode = ParticleSystemRenderMode.Stretch;
            ren.lengthScale = 3.0f;
            ren.material = CreateEmissiveMaterial(new Color(1.0f, 0.78f, 0.28f), new Color(1.0f, 0.62f, 0.14f) * 4.0f);
            return ps;
        }

        private static void BuildRearDiffuser(Transform chassisPivot, SupercarRigRefs rig)
        {
            var root = new GameObject("RearDiffuserRoot");
            root.transform.SetParent(chassisPivot, false);
            float rearZ = -rig.bodyLength * 0.455f;
            root.transform.localPosition = new Vector3(0f, 0.14f, rearZ);
            rig.diffuserRoot = root;

            var carbonMat = CreateLitMaterial(new Color(0.11f, 0.12f, 0.14f), 0.54f, 0.32f);
            carbonMat.SetTexture("_BaseMap", ProceduralTextureLibrary.CarbonAlbedo());
            carbonMat.SetTexture("_BumpMap", ProceduralTextureLibrary.CarbonNormal());
            carbonMat.EnableKeyword("_NORMALMAP");
            carbonMat.SetFloat("_BumpScale", 0.55f);

            rig.diffuserAccentMaterial = CreateEmissiveMaterial(NitroPalette.NeonCyan, NitroPalette.NeonCyan * 0.9f);
            rig.diffuserStrobeMaterial = CreateEmissiveMaterial(NitroPalette.RaceRed, Color.black);

            float w = rig.bodyWidth * 0.62f;
            // Base carbon valance bar tucked cleanly under rear bumper
            var valance = GameObject.CreatePrimitive(PrimitiveType.Cube);
            DestroySafe(valance.GetComponent<Collider>());
            valance.name = "DiffuserValance";
            valance.transform.SetParent(root.transform, false);
            valance.transform.localPosition = new Vector3(0f, 0.04f, 0.10f);
            valance.transform.localScale = new Vector3(w, 0.09f, 0.22f);
            valance.GetComponent<Renderer>().sharedMaterial = carbonMat;

            int[] finCounts = { 2, 4, 5, 5 };
            for (int v = 0; v < 4; v++)
            {
                var vg = new GameObject("DiffuserVariant_" + v);
                vg.transform.SetParent(root.transform, false);
                rig.diffuserVariants[v] = vg;

                int fins = finCounts[v];
                float finH = 0.09f + v * 0.02f;
                float finLen = 0.16f + v * 0.03f;
                for (int f = 0; f < fins; f++)
                {
                    float t = fins == 1 ? 0f : ((f / (float)(fins - 1)) * 2f - 1f);
                    float fx = t * (w * 0.38f);
                    var blade = GameObject.CreatePrimitive(PrimitiveType.Cube);
                    DestroySafe(blade.GetComponent<Collider>());
                    blade.transform.SetParent(vg.transform, false);
                    blade.transform.localPosition = new Vector3(fx, 0.02f, -finLen * 0.08f);
                    blade.transform.localRotation = Quaternion.Euler(-12f, 0f, 0f);
                    blade.transform.localScale = new Vector3(0.024f, finH, finLen);
                    blade.GetComponent<Renderer>().sharedMaterial = carbonMat;
                }

                // Sleek thin accent lip splitter on D2..D4
                if (v >= 1)
                {
                    var lip = GameObject.CreatePrimitive(PrimitiveType.Cube);
                    DestroySafe(lip.GetComponent<Collider>());
                    lip.transform.SetParent(vg.transform, false);
                    lip.transform.localPosition = new Vector3(0f, -0.02f, -finLen * 0.22f);
                    lip.transform.localScale = new Vector3(w * (0.90f + v * 0.03f), 0.015f, 0.04f);
                    lip.GetComponent<Renderer>().sharedMaterial = rig.diffuserAccentMaterial;
                }

                // Low-profile carbon twin-deck aero blade on D4 (subtle motorsport winglet)
                if (v == 3)
                {
                    var deck = GameObject.CreatePrimitive(PrimitiveType.Cube);
                    DestroySafe(deck.GetComponent<Collider>());
                    deck.transform.SetParent(vg.transform, false);
                    deck.transform.localPosition = new Vector3(0f, 0.11f, -0.08f);
                    deck.transform.localRotation = Quaternion.Euler(8f, 0f, 0f);
                    deck.transform.localScale = new Vector3(w * 0.96f, 0.018f, 0.15f);
                    deck.GetComponent<Renderer>().sharedMaterial = carbonMat;

                    for (int s = -1; s <= 1; s += 2)
                    {
                        var endplate = GameObject.CreatePrimitive(PrimitiveType.Cube);
                        DestroySafe(endplate.GetComponent<Collider>());
                        endplate.transform.SetParent(vg.transform, false);
                        endplate.transform.localPosition = new Vector3(s * w * 0.49f, 0.07f, -0.06f);
                        endplate.transform.localScale = new Vector3(0.018f, 0.12f, 0.18f);
                        endplate.GetComponent<Renderer>().sharedMaterial = carbonMat;
                    }
                }
            }

            // Central F1 pulsing rain/brake strobe LED (enabled on D3 & D4)
            var strobe = GameObject.CreatePrimitive(PrimitiveType.Cube);
            DestroySafe(strobe.GetComponent<Collider>());
            strobe.name = "F1DiffuserStrobe";
            strobe.transform.SetParent(root.transform, false);
            strobe.transform.localPosition = new Vector3(0f, 0.055f, -0.09f);
            strobe.transform.localScale = new Vector3(0.048f, 0.075f, 0.024f);
            var sr = strobe.GetComponent<Renderer>();
            sr.sharedMaterial = rig.diffuserStrobeMaterial;
            sr.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off;
            rig.diffuserStrobeRenderer = sr;
        }

        private static void BuildWheelAccentRings(Transform chassisPivot, SupercarRigRefs rig)
        {
            rig.wheelAccentMaterial = CreateLitMaterial(new Color(0.76f, 0.78f, 0.84f), 0.90f, 0.88f);
            rig.wheelAccentMaterial.EnableKeyword("_EMISSION");
            rig.wheelAccentMaterial.SetColor("_EmissionColor", Color.black);

            Mesh ringMesh = BuildRimTorusMesh(0.205f, 0.011f, 20);
            float halfTrack = rig.bodyWidth * 0.42f;
            float halfBase = rig.bodyLength * 0.295f;
            float wheelR = Mathf.Clamp(rig.wheelRadius, 0.30f, 0.46f);
            Vector3[] fallbackOffsets =
            {
                new Vector3(-halfTrack, wheelR,  halfBase),
                new Vector3( halfTrack, wheelR,  halfBase),
                new Vector3(-halfTrack, wheelR, -halfBase),
                new Vector3( halfTrack, wheelR, -halfBase),
            };

            for (int i = 0; i < 4; i++)
            {
                bool leftSide = (i % 2) == 0;
                var go = new GameObject("WheelRimRing_" + i);
                if (rig.hasSeparatedWheels && rig.wheelMeshes[i] != null)
                {
                    go.transform.SetParent(rig.wheelMeshes[i], false);
                    go.transform.localPosition = new Vector3(leftSide ? -0.125f : 0.125f, 0f, 0f);
                }
                else
                {
                    go.transform.SetParent(chassisPivot, false);
                    go.transform.localPosition = fallbackOffsets[i] + new Vector3(leftSide ? -0.11f : 0.11f, 0f, 0f);
                }
                float scale = Mathf.Clamp(wheelR / 0.35f, 0.85f, 1.35f);
                go.transform.localScale = Vector3.one * scale;
                go.AddComponent<MeshFilter>().sharedMesh = ringMesh;
                var mr = go.AddComponent<MeshRenderer>();
                mr.sharedMaterial = rig.wheelAccentMaterial;
                mr.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off;
                rig.wheelAccentRings[i] = mr;
            }
        }

        private static Mesh BuildRimTorusMesh(float majorR, float minorR, int segments)
        {
            const int sides = 6;
            var verts = new Vector3[segments * sides];
            var norms = new Vector3[segments * sides];
            var tris = new int[segments * sides * 6];
            int vi = 0;
            for (int i = 0; i < segments; i++)
            {
                float a = (i / (float)segments) * Mathf.PI * 2f;
                float ca = Mathf.Cos(a), sa = Mathf.Sin(a);
                Vector3 center = new Vector3(0f, ca * majorR, sa * majorR);
                Vector3 radial = new Vector3(0f, ca, sa);
                for (int j = 0; j < sides; j++)
                {
                    float b = (j / (float)sides) * Mathf.PI * 2f;
                    Vector3 n = (radial * Mathf.Cos(b) + Vector3.right * Mathf.Sin(b)).normalized;
                    verts[vi] = center + n * minorR;
                    norms[vi] = n;
                    vi++;
                }
            }
            int ti = 0;
            for (int i = 0; i < segments; i++)
            {
                int nextI = (i + 1) % segments;
                for (int j = 0; j < sides; j++)
                {
                    int nextJ = (j + 1) % sides;
                    int a = i * sides + j;
                    int b = nextI * sides + j;
                    int c = i * sides + nextJ;
                    int d = nextI * sides + nextJ;
                    tris[ti++] = a; tris[ti++] = b; tris[ti++] = c;
                    tris[ti++] = c; tris[ti++] = b; tris[ti++] = d;
                }
            }
            var mesh = new Mesh { name = "WheelRimRing" };
            mesh.vertices = verts;
            mesh.normals = norms;
            mesh.triangles = tris;
            mesh.RecalculateBounds();
            return mesh;
        }

        private static void BuildUnderglowPlane(Transform chassisPivot, SupercarRigRefs rig, Color glowCol)
        {
            var quad = GameObject.CreatePrimitive(PrimitiveType.Quad);
            DestroySafe(quad.GetComponent<Collider>());
            quad.name = "UnderglowPlane";
            quad.transform.SetParent(chassisPivot, false);
            quad.transform.localPosition = new Vector3(0f, 0.028f, 0f);
            quad.transform.localRotation = Quaternion.Euler(90f, 0f, 0f);
            quad.transform.localScale = new Vector3(rig.bodyWidth * 1.48f, rig.bodyLength * 1.18f, 1f);

            Shader unlit = Shader.Find("Universal Render Pipeline/Unlit");
            if (unlit == null) unlit = Shader.Find("Unlit/Transparent");
            var mat = new Material(unlit);
            mat.SetTexture("_BaseMap", ProceduralTextureLibrary.SoftLightPoolTexture());
            mat.SetColor("_BaseColor", new Color(glowCol.r, glowCol.g, glowCol.b, 0f));
            mat.SetFloat("_Surface", 1f);
            mat.renderQueue = 2992;
            mat.SetInt("_SrcBlend", (int)UnityEngine.Rendering.BlendMode.SrcAlpha);
            mat.SetInt("_DstBlend", (int)UnityEngine.Rendering.BlendMode.One);
            mat.SetInt("_ZWrite", 0);
            mat.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");

            var mr = quad.GetComponent<Renderer>();
            mr.sharedMaterial = mat;
            mr.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off;
            mr.receiveShadows = false;
            rig.underglowPlane = quad;
            rig.underglowMaterial = mat;
        }

        private static void BuildHeadlightBeams(Transform chassisPivot, SupercarRigRefs rig, Color headCol, float halfW, float lightH, float halfL)
        {
            Shader unlit = Shader.Find("Universal Render Pipeline/Unlit");
            if (unlit == null) unlit = Shader.Find("Unlit/Transparent");
            var mat = new Material(unlit);
            mat.SetTexture("_BaseMap", ProceduralTextureLibrary.SoftLightPoolTexture());
            mat.SetColor("_BaseColor", new Color(headCol.r, headCol.g, headCol.b, 0.14f));
            mat.SetFloat("_Surface", 1f);
            mat.renderQueue = 3010;
            mat.SetInt("_SrcBlend", (int)UnityEngine.Rendering.BlendMode.SrcAlpha);
            mat.SetInt("_DstBlend", (int)UnityEngine.Rendering.BlendMode.One);
            mat.SetInt("_ZWrite", 0);
            mat.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
            rig.headlightBeamMaterial = mat;

            for (int i = 0; i < 2; i++)
            {
                float sx = (i == 0 ? -1f : 1f) * halfW * 0.78f;
                var beam = GameObject.CreatePrimitive(PrimitiveType.Quad);
                DestroySafe(beam.GetComponent<Collider>());
                beam.name = "HeadlightBeam_" + i;
                beam.transform.SetParent(chassisPivot, false);
                beam.transform.localPosition = new Vector3(sx, 0.08f, halfL + 4.4f);
                beam.transform.localRotation = Quaternion.Euler(90f, 0f, 0f);
                beam.transform.localScale = new Vector3(2.8f, 9.2f, 1f);
                var mr = beam.GetComponent<Renderer>();
                mr.sharedMaterial = mat;
                mr.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off;
                mr.receiveShadows = false;
                rig.headlightBeamCones[i] = mr;
            }
        }

        public static void ApplyCustomization(SupercarRigRefs rig, CarCustomization custom)
        {
            if (rig == null || custom == null) return;
            var spec = SupercarCatalog.Get(rig.carId);
            bool isDefaultPaint = custom.paintArgb == spec.defaultPaintArgb;
            Color paintCol = NitroPalette.FromArgb(custom.paintArgb);
            int finishType = CosmeticCatalog.FinishTypeForArgb(custom.paintArgb);

            for (int i = 0; i < rig.carPbrMaterials.Count; i++)
            {
                var mat = rig.carPbrMaterials[i];
                if (mat == null) continue;
                if (mat.HasProperty("_PaintTint"))
                {
                    mat.SetColor("_PaintTint", paintCol);
                    mat.SetFloat("_PaintTintStrength", isDefaultPaint ? 0.0f : 0.76f);
                }
                if (mat.HasProperty("_FinishType"))
                    mat.SetFloat("_FinishType", isDefaultPaint ? 0f : finishType);
            }

            for (int i = 0; i < rig.paintSlotMaterials.Count; i++)
            {
                var mat = rig.paintSlotMaterials[i];
                if (mat == null) continue;
                if (mat.HasProperty("_PaintColor")) mat.SetColor("_PaintColor", paintCol);
                if (mat.HasProperty("_BaseColor")) mat.SetColor("_BaseColor", paintCol);
                if (mat.HasProperty("_FinishType")) mat.SetFloat("_FinishType", finishType);
            }

            // 3D Wheel Rim Style finishes (W1..W4)
            Color rimBase;
            Color rimEmission = Color.black;
            float rimSmooth = 0.86f;
            float rimMetal = 0.90f;
            switch (custom.wheelStyle)
            {
                case WheelStyle.TURBINE_AERO:
                    rimBase = new Color(0.24f, 0.28f, 0.34f);
                    rimEmission = NitroPalette.NeonCyan * 0.45f;
                    rimSmooth = 0.92f;
                    break;
                case WheelStyle.FORGED_GOLD_MESH:
                    rimBase = new Color(0.95f, 0.74f, 0.26f);
                    rimSmooth = 0.90f;
                    rimMetal = 0.96f;
                    break;
                case WheelStyle.NEON_RING_CARBON:
                    rimBase = new Color(0.10f, 0.11f, 0.13f);
                    rimEmission = CosmeticCatalog.HeadlightColor(custom.lightKitStyle) * 1.45f;
                    rimSmooth = 0.78f;
                    rimMetal = 0.45f;
                    break;
                default:
                    rimBase = new Color(0.56f, 0.59f, 0.64f);
                    rimSmooth = 0.88f;
                    break;
            }
            if (rig.wheelAccentRings != null)
            {
                bool showRing = custom.wheelStyle != WheelStyle.TWIN_5_SPOKE || !rig.hasSeparatedWheels;
                for (int i = 0; i < rig.wheelAccentRings.Length; i++)
                    if (rig.wheelAccentRings[i] != null) rig.wheelAccentRings[i].gameObject.SetActive(showRing);
            }
            if (rig.wheelRimMaterial != null)
            {
                rig.wheelRimMaterial.SetColor("_BaseColor", rimBase);
                rig.wheelRimMaterial.SetFloat("_Smoothness", rimSmooth);
                rig.wheelRimMaterial.SetFloat("_Metallic", rimMetal);
            }
            if (rig.wheelAccentMaterial != null)
            {
                rig.wheelAccentMaterial.SetColor("_BaseColor", rimBase);
                rig.wheelAccentMaterial.SetColor("_EmissionColor", rimEmission);
                rig.wheelAccentMaterial.SetFloat("_Smoothness", rimSmooth);
                rig.wheelAccentMaterial.SetFloat("_Metallic", rimMetal);
            }

            // 3D Rear Aero Diffuser variants (D1..D4)
            int diffIdx = Mathf.Clamp((int)custom.diffuserStyle, 0, 3);
            if (rig.diffuserVariants != null)
            {
                for (int i = 0; i < rig.diffuserVariants.Length; i++)
                    if (rig.diffuserVariants[i] != null) rig.diffuserVariants[i].SetActive(i == diffIdx);
            }
            Color glowCol = NitroPalette.FromArgb(custom.underglowArgb);
            if (rig.diffuserAccentMaterial != null)
            {
                Color dCol = custom.lightKitStyle == LightKitStyle.XENON_WHITE ? NitroPalette.NeonCyan : glowCol;
                rig.diffuserAccentMaterial.SetColor("_BaseColor", dCol);
                rig.diffuserAccentMaterial.SetColor("_EmissionColor", dCol * (diffIdx >= 2 ? 2.2f : 1.0f));
            }
            if (rig.diffuserStrobeRenderer != null)
                rig.diffuserStrobeRenderer.gameObject.SetActive(diffIdx >= 2);

            // Headlights, beam cones & soft underglow plane
            Color headCol = CosmeticCatalog.HeadlightColor(custom.lightKitStyle);
            if (rig.headlightMaterial != null)
            {
                rig.headlightMaterial.SetColor("_BaseColor", headCol);
                rig.headlightMaterial.SetColor("_EmissionColor", headCol * 3.8f);
            }
            if (rig.headlightSpots != null)
            {
                for (int i = 0; i < rig.headlightSpots.Length; i++)
                    if (rig.headlightSpots[i] != null) rig.headlightSpots[i].color = headCol;
            }
            if (rig.headlightBeamMaterial != null)
                rig.headlightBeamMaterial.SetColor("_BaseColor", new Color(headCol.r, headCol.g, headCol.b, 0.14f));

            bool customGlow = custom.lightKitStyle != LightKitStyle.XENON_WHITE;
            if (rig.underglowLight != null)
            {
                rig.underglowLight.color = glowCol;
                rig.underglowLight.intensity = customGlow ? 5.5f : 0.0f;
            }
            if (rig.underglowMaterial != null)
                rig.underglowMaterial.SetColor("_BaseColor", new Color(glowCol.r, glowCol.g, glowCol.b, customGlow ? 0.58f : 0.0f));
        }

        public static void UpdateDynamicVisuals(SupercarRigRefs rig, float speedKmh, bool braking, NitroStage nitro, float brakeTemp01, bool shiftBackfire)
        {
            if (rig == null) return;
            if (rig.brakeMaterial != null)
            {
                float heat = Mathf.Pow(Mathf.Clamp01(brakeTemp01), 1.6f);
                rig.brakeMaterial.SetColor("_EmissionColor", new Color(1.0f, 0.28f, 0.04f) * (heat * 3.2f));
            }
            if (rig.diffuserStrobeMaterial != null && rig.diffuserStrobeRenderer != null && rig.diffuserStrobeRenderer.gameObject.activeSelf)
            {
                bool activeStrobe = braking || speedKmh > 220f;
                float pulse = activeStrobe && (Mathf.Sin(Time.time * Mathf.PI * 15f) > 0f) ? 3.8f : 0.25f;
                rig.diffuserStrobeMaterial.SetColor("_EmissionColor", NitroPalette.RaceRed * pulse);
            }
            if (shiftBackfire && rig.nitroSparks != null)
            {
                rig.nitroSparks.Emit(6);
            }
        }

        public static Material CreateLitMaterial(Color baseColor, float smoothness = 0.5f, float metallic = 0.0f)
        {
            Shader s = Shader.Find("Universal Render Pipeline/Lit");
            if (s == null) s = Shader.Find("Standard");
            var m = new Material(s);
            m.SetColor("_BaseColor", baseColor);
            m.SetColor("_Color", baseColor);
            m.SetFloat("_Smoothness", smoothness);
            m.SetFloat("_Metallic", metallic);
            return m;
        }

        public static Material CreateEmissiveMaterial(Color baseColor, Color emissionColor)
        {
            var m = CreateLitMaterial(baseColor, 0.35f, 0.1f);
            m.EnableKeyword("_EMISSION");
            m.SetColor("_EmissionColor", emissionColor);
            return m;
        }

        private static Material CreateUnlitParticleMaterial(Color color)
        {
            Shader s = Shader.Find("Universal Render Pipeline/Unlit");
            if (s == null) s = Shader.Find("Unlit/Color");
            var m = new Material(s);
            m.SetColor("_BaseColor", color);
            return m;
        }

        private static void DestroySafe(Object o)
        {
            if (o == null) return;
            if (o is Collider c) c.enabled = false;
            Object.DestroyImmediate(o);
        }
    }
}
