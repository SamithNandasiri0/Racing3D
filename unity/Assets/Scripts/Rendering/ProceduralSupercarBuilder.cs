using NitroApex.Core;
using UnityEngine;
using UnityEngine.Rendering;

namespace NitroApex.Rendering
{
    public static class ProceduralSupercarBuilder
    {
        private static Shader _carShader;
        private static Shader _litShader;
        private static Shader _unlitShader;
        private static Texture2D _softGlowTex;

        private static void EnsureShaders()
        {
            if (_carShader == null) _carShader = Shader.Find("Universal Render Pipeline/NitroSupercar");
            if (_litShader == null) _litShader = Shader.Find("Universal Render Pipeline/Lit");
            if (_unlitShader == null) _unlitShader = Shader.Find("Universal Render Pipeline/Unlit");
            if (_carShader == null) _carShader = _litShader;
            if (_unlitShader == null) _unlitShader = _litShader;
        }

        public static Texture2D SoftRadialGlowTexture()
        {
            if (_softGlowTex != null) return _softGlowTex;
            const int s = 128;
            var tex = new Texture2D(s, s, TextureFormat.RGBA32, false);
            var px = new Color32[s * s];
            for (int y = 0; y < s; y++)
            {
                for (int x = 0; x < s; x++)
                {
                    float u = (x / (float)(s - 1)) * 2f - 1f;
                    float v = (y / (float)(s - 1)) * 2f - 1f;
                    float d = Mathf.Sqrt(u * u + v * v);
                    float a = Mathf.Pow(Mathf.Clamp01(1f - d), 2.2f);
                    px[y * s + x] = new Color(1f, 1f, 1f, a);
                }
            }
            tex.SetPixels32(px);
            tex.Apply();
            _softGlowTex = tex;
            return tex;
        }

        public static SupercarRigRefs BuildSupercar(SupercarId carId, CarCustomization custom, Transform parent = null)
        {
            EnsureShaders();
            var spec = SupercarCatalog.Get(carId);
            var v = spec.visual;

            var root = new GameObject("Supercar_" + spec.shortCode);
            if (parent != null) root.transform.SetParent(parent, false);
            var rig = root.AddComponent<SupercarRigRefs>();
            rig.carId = carId;
            rig.wheelRadius = v.wheelRadius;

            var chassis = new GameObject("ChassisPivot").transform;
            chassis.SetParent(root.transform, false);
            rig.chassisPivot = chassis;

            Color paintCol = NitroPalette.FromArgb(custom.paintArgb);
            Color glowCol = NitroPalette.FromArgb(custom.underglowArgb);
            Color headCol = CosmeticCatalog.HeadlightColor(custom.lightKitStyle);
            int finishType = CosmeticCatalog.FinishTypeForArgb(custom.paintArgb);

            rig.bodyMaterial = CreateCarMaterial(paintCol, glowCol, finishType, 0.92f, 0.78f);
            rig.wheelRimMaterial = CreateCarMaterial(GetRimColor(custom.wheelStyle), glowCol, custom.wheelStyle == WheelStyle.FORGED_GOLD_MESH ? 1 : 0, 0.92f, 0.88f);
            rig.diffuserAccentMaterial = CreateEmissiveMaterial(custom.diffuserStyle == DiffuserStyle.HYPER_PLASMA_DIFFUSER ? glowCol : NitroPalette.CarbonDark,
                custom.diffuserStyle == DiffuserStyle.HYPER_PLASMA_DIFFUSER ? glowCol * 2.4f : NitroPalette.Clear);
            rig.headlightMaterial = CreateEmissiveMaterial(headCol, headCol * 2.8f);
            rig.taillightMaterial = CreateEmissiveMaterial(NitroPalette.RaceRed, NitroPalette.RaceRed * 2.6f);
            rig.underglowMaterial = CreateSoftGlowMaterial(glowCol, 0.72f);
            rig.nitroConeMaterial = CreateTransparentUnlit(NitroPalette.NeonCyan, 0.58f);

            Material carbonMat = CreateCarMaterial(NitroPalette.CarbonDark, NitroPalette.Curb, 0, 0.62f, 0.45f);
            Material glassMat = CreateCarMaterial(NitroPalette.TintedGlass, NitroPalette.HeroCyan, 1, 0.98f, 0.92f);
            Material tireMat = CreateCarMaterial(NitroPalette.TireRubber, NitroPalette.DeepShadow, 0, 0.25f, 0.08f);
            Material particleMat = CreateSoftGlowMaterial(NitroPalette.PureWhite, 0.8f);

            float len = v.bodyLength;
            float wid = v.bodyWidth;
            float hgt = v.bodyHeight;
            float bodyBaseY = v.wheelRadius * 0.62f;

            // Sleek sculpted aerodynamic supercar body mesh (beveled wedge + curved haunches + fastback)
            var bodyGo = new GameObject("SculptedBody");
            bodyGo.transform.SetParent(chassis, false);
            bodyGo.AddComponent<MeshFilter>().sharedMesh = BuildSleekBodyMesh(len, wid, hgt, bodyBaseY, v.noseSlope);
            var bodyRen = bodyGo.AddComponent<MeshRenderer>();
            bodyRen.sharedMaterial = rig.bodyMaterial;
            bodyRen.shadowCastingMode = ShadowCastingMode.On;

            // Swept low-profile teardrop glass canopy mesh (sloped windshield + fastback rear glass)
            var glassGo = new GameObject("SculptedCanopy");
            glassGo.transform.SetParent(chassis, false);
            glassGo.AddComponent<MeshFilter>().sharedMesh = BuildCanopyMesh(len, wid * v.cabinWidthRatio, hgt, bodyBaseY, v.cabinApexOffsetZ);
            var glassRen = glassGo.AddComponent<MeshRenderer>();
            glassRen.sharedMaterial = glassMat;
            glassRen.shadowCastingMode = ShadowCastingMode.On;

            // Carbon front aero splitter & side skirts
            CreateBox("FrontSplitter", chassis, new Vector3(0f, bodyBaseY + 0.02f, len * 0.46f), new Vector3(wid * 0.90f, 0.05f, 0.34f), carbonMat);
            CreateBox("SideSkirtL", chassis, new Vector3(-wid * 0.48f, bodyBaseY + 0.03f, -0.02f), new Vector3(0.08f, 0.06f, v.wheelbase * 0.86f), carbonMat);
            CreateBox("SideSkirtR", chassis, new Vector3(wid * 0.48f, bodyBaseY + 0.03f, -0.02f), new Vector3(0.08f, 0.06f, v.wheelbase * 0.86f), carbonMat);

            // Side air intake blades
            CreateBox("IntakeL", chassis, new Vector3(-wid * 0.455f, bodyBaseY + 0.25f, -len * 0.07f), new Vector3(0.08f, 0.16f, 0.92f), carbonMat);
            CreateBox("IntakeR", chassis, new Vector3(wid * 0.455f, bodyBaseY + 0.25f, -len * 0.07f), new Vector3(0.08f, 0.16f, 0.92f), carbonMat);

            // Aggressive angled LED headlights
            var hlL = CreateBox("HeadlightL", chassis, new Vector3(-wid * 0.32f, bodyBaseY + 0.21f, len * 0.44f), new Vector3(0.42f, 0.055f, 0.18f), rig.headlightMaterial);
            hlL.localRotation = Quaternion.Euler(14f, -14f, 6f);
            var hlR = CreateBox("HeadlightR", chassis, new Vector3(wid * 0.32f, bodyBaseY + 0.21f, len * 0.44f), new Vector3(0.42f, 0.055f, 0.18f), rig.headlightMaterial);
            hlR.localRotation = Quaternion.Euler(14f, 14f, -6f);

            // Taillights signature blade
            BuildTaillights(chassis, wid, bodyBaseY, len, v.taillightStyle, rig.taillightMaterial);

            // Active Rear Spoiler Pivot
            var spoilerPivot = new GameObject("SpoilerPivot").transform;
            spoilerPivot.SetParent(chassis, false);
            spoilerPivot.localPosition = new Vector3(0f, bodyBaseY + 0.56f, -len * 0.43f);
            BuildSpoiler(spoilerPivot, wid, v.spoilerStyle, carbonMat, rig.bodyMaterial);
            rig.spoilerPivot = spoilerPivot;

            // Rear Diffuser ("suffixer")
            var diffuser = new GameObject("RearDiffuser");
            diffuser.transform.SetParent(chassis, false);
            diffuser.transform.localPosition = new Vector3(0f, bodyBaseY + 0.02f, -len * 0.46f);
            BuildDiffuserGeometry(diffuser.transform, wid, custom.diffuserStyle, carbonMat, rig.diffuserAccentMaterial);
            rig.diffuserRoot = diffuser;

            // Dual exhausts & volumetric nitro flame cones
            float exSpread = v.quadCenterExhaust ? 0.18f : (v.dualExhaustSplit ? wid * 0.28f : 0.24f);
            for (int i = 0; i < 2; i++)
            {
                float sx = i == 0 ? -exSpread : exSpread;
                var pipe = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
                DestroyCollider(pipe);
                pipe.name = "Exhaust_" + i;
                pipe.transform.SetParent(chassis, false);
                pipe.transform.localPosition = new Vector3(sx, bodyBaseY + 0.15f, -len * 0.47f);
                pipe.transform.localRotation = Quaternion.Euler(90f, 0f, 0f);
                pipe.transform.localScale = new Vector3(0.11f, 0.12f, 0.11f);
                ApplyMat(pipe, carbonMat);

                var cone = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
                DestroyCollider(cone);
                cone.name = "NitroCone_" + i;
                cone.transform.SetParent(chassis, false);
                cone.transform.localPosition = new Vector3(sx, bodyBaseY + 0.15f, -len * 0.47f - 0.90f);
                cone.transform.localRotation = Quaternion.Euler(90f, 0f, 0f);
                cone.transform.localScale = new Vector3(0.16f, 0.72f, 0.16f);
                ApplyMat(cone, rig.nitroConeMaterial);
                cone.SetActive(false);
                rig.nitroCones[i] = cone;
            }

            // 4 Wheels
            float halfTrack = v.trackWidth * 0.50f;
            float halfBase = v.wheelbase * 0.50f;
            Vector3[] wheelPos =
            {
                new Vector3(-halfTrack, v.wheelRadius, halfBase),
                new Vector3(halfTrack, v.wheelRadius, halfBase),
                new Vector3(-halfTrack, v.wheelRadius, -halfBase),
                new Vector3(halfTrack, v.wheelRadius, -halfBase)
            };
            for (int i = 0; i < 4; i++)
            {
                var pivot = new GameObject("WheelPivot_" + i).transform;
                pivot.SetParent(root.transform, false);
                pivot.localPosition = wheelPos[i];
                if (i < 2) rig.frontSteerPivots[i] = pivot;
                var spinObj = BuildWheelAssembly(v.wheelRadius, v.wheelWidth, custom.wheelStyle, tireMat, rig.wheelRimMaterial, rig.diffuserAccentMaterial);
                spinObj.transform.SetParent(pivot, false);
                rig.wheelMeshes[i] = spinObj.transform;
            }

            // Soft feathered radial underglow halo (no harsh rectangular border!)
            var glowQuad = GameObject.CreatePrimitive(PrimitiveType.Quad);
            DestroyCollider(glowQuad);
            glowQuad.name = "UnderglowHalo";
            glowQuad.transform.SetParent(root.transform, false);
            glowQuad.transform.localPosition = new Vector3(0f, 0.025f, 0f);
            glowQuad.transform.localRotation = Quaternion.Euler(90f, 0f, 0f);
            glowQuad.transform.localScale = new Vector3(wid * 1.55f, len * 1.28f, 1f);
            ApplyMat(glowQuad, rig.underglowMaterial);
            rig.underglowPlane = glowQuad;

            var glowLightObj = new GameObject("UnderglowLight");
            glowLightObj.transform.SetParent(root.transform, false);
            glowLightObj.transform.localPosition = new Vector3(0f, 0.09f, 0f);
            var pl = glowLightObj.AddComponent<Light>();
            pl.type = LightType.Point;
            pl.color = glowCol;
            pl.intensity = 1.05f;
            pl.range = 4.2f;
            rig.underglowLight = pl;

            // Soft radial drift smoke & nitro sparks
            rig.driftSmokeLeft = CreateSmokeEmitter("DriftSmokeL", root.transform, new Vector3(-halfTrack, 0.14f, -halfBase), particleMat, NitroPalette.MutedSilver);
            rig.driftSmokeRight = CreateSmokeEmitter("DriftSmokeR", root.transform, new Vector3(halfTrack, 0.14f, -halfBase), particleMat, NitroPalette.MutedSilver);
            rig.nitroSparks = CreateSparksEmitter("NitroSparks", chassis, new Vector3(0f, bodyBaseY + 0.16f, -len * 0.48f), particleMat, glowCol);

            return rig;
        }

        private static Mesh BuildSleekBodyMesh(float len, float wid, float hgt, float baseY, float noseSlope)
        {
            // Lofted 7-station cross-section along Z (rear=-len/2 -> nose=+len/2) for genuine supercar wedge curves
            float hl = len * 0.5f;
            float hw = wid * 0.5f;
            float waistY = baseY + (hgt - baseY) * 0.50f;
            float[] zFrac = { -1.00f, -0.82f, -0.45f, 0.00f, 0.48f, 0.80f, 1.00f };
            float[] wScale = { 0.94f, 1.04f, 1.06f, 1.00f, 1.04f, 0.94f, 0.72f };
            float[] topY = {
                baseY + 0.50f,
                baseY + 0.56f,
                baseY + 0.58f,
                baseY + 0.49f,
                baseY + 0.44f,
                baseY + 0.30f - noseSlope * 0.08f,
                baseY + 0.17f
            };
            float[] botY = {
                baseY + 0.06f, baseY + 0.02f, baseY + 0.02f, baseY + 0.02f, baseY + 0.02f, baseY + 0.03f, baseY + 0.06f
            };

            const int ringVerts = 8;
            int rings = zFrac.Length;
            var verts = new Vector3[rings * ringVerts + 2];
            var tris = new System.Collections.Generic.List<int>();

            for (int r = 0; r < rings; r++)
            {
                float z = zFrac[r] * hl;
                float w = wScale[r] * hw;
                float wTop = w * 0.80f;
                float yt = topY[r];
                float yb = botY[r];
                float ym = Mathf.Lerp(yb, yt, 0.54f);
                int o = r * ringVerts;

                // Clockwise profile viewed from rear (-Z looking +Z)
                verts[o + 0] = new Vector3(-w * 0.86f, yb, z);
                verts[o + 1] = new Vector3(-w, ym, z);
                verts[o + 2] = new Vector3(-wTop, yt, z);
                verts[o + 3] = new Vector3(-wTop * 0.42f, yt + 0.02f, z);
                verts[o + 4] = new Vector3(wTop * 0.42f, yt + 0.02f, z);
                verts[o + 5] = new Vector3(wTop, yt, z);
                verts[o + 6] = new Vector3(w, ym, z);
                verts[o + 7] = new Vector3(w * 0.86f, yb, z);
            }

            // Side quads
            for (int r = 0; r < rings - 1; r++)
            {
                int a0 = r * ringVerts;
                int b0 = (r + 1) * ringVerts;
                for (int i = 0; i < ringVerts; i++)
                {
                    int inxt = (i + 1) % ringVerts;
                    int a = a0 + i;
                    int b = a0 + inxt;
                    int c = b0 + i;
                    int d = b0 + inxt;
                    tris.Add(a); tris.Add(c); tris.Add(b);
                    tris.Add(b); tris.Add(c); tris.Add(d);
                }
            }

            // Rear and front cap centers
            int rearCenter = rings * ringVerts;
            int frontCenter = rearCenter + 1;
            verts[rearCenter] = new Vector3(0f, Mathf.Lerp(botY[0], topY[0], 0.5f), zFrac[0] * hl);
            verts[frontCenter] = new Vector3(0f, Mathf.Lerp(botY[rings - 1], topY[rings - 1], 0.45f), zFrac[rings - 1] * hl);

            for (int i = 0; i < ringVerts; i++)
            {
                int inxt = (i + 1) % ringVerts;
                tris.Add(rearCenter); tris.Add(i); tris.Add(inxt);
                int fBase = (rings - 1) * ringVerts;
                tris.Add(frontCenter); tris.Add(fBase + inxt); tris.Add(fBase + i);
            }

            var mesh = new Mesh { name = "SculptedSupercarBody" };
            mesh.vertices = verts;
            mesh.triangles = tris.ToArray();
            mesh.RecalculateNormals();
            mesh.RecalculateBounds();
            return mesh;
        }

        private static Mesh BuildCanopyMesh(float len, float cabinWid, float hgt, float baseY, float apexZ)
        {
            float hl = len * 0.24f;
            float hw = cabinWid * 0.46f;
            float yBot = baseY + 0.41f;
            float yTop = baseY + (hgt - baseY) * 0.78f;
            float[] zPos = { apexZ - hl * 1.35f, apexZ - hl * 0.32f, apexZ + hl * 0.32f, apexZ + hl * 1.15f };
            float[] wScale = { 0.80f, 0.96f, 0.94f, 0.78f };
            float[] yHeights = { yBot + 0.08f, yTop, yTop - 0.02f, yBot + 0.02f };

            const int ringVerts = 6;
            var verts = new Vector3[4 * ringVerts];
            var tris = new System.Collections.Generic.List<int>();

            for (int r = 0; r < 4; r++)
            {
                float z = zPos[r];
                float w = hw * wScale[r];
                float wt = w * 0.74f;
                float yt = yHeights[r];
                int o = r * ringVerts;
                verts[o + 0] = new Vector3(-w, yBot, z);
                verts[o + 1] = new Vector3(-wt, yt, z);
                verts[o + 2] = new Vector3(0f, yt + 0.025f, z);
                verts[o + 3] = new Vector3(wt, yt, z);
                verts[o + 4] = new Vector3(w, yBot, z);
                verts[o + 5] = new Vector3(0f, yBot, z);
            }

            for (int r = 0; r < 3; r++)
            {
                int a0 = r * ringVerts;
                int b0 = (r + 1) * ringVerts;
                for (int i = 0; i < ringVerts; i++)
                {
                    int inxt = (i + 1) % ringVerts;
                    tris.Add(a0 + i); tris.Add(b0 + i); tris.Add(a0 + inxt);
                    tris.Add(a0 + inxt); tris.Add(b0 + i); tris.Add(b0 + inxt);
                }
            }

            var mesh = new Mesh { name = "SculptedCanopy" };
            mesh.vertices = verts;
            mesh.triangles = tris.ToArray();
            mesh.RecalculateNormals();
            mesh.RecalculateBounds();
            return mesh;
        }

        public static void ApplyCustomization(SupercarRigRefs rig, CarCustomization custom)
        {
            if (rig == null) return;
            EnsureShaders();
            Color paintCol = NitroPalette.FromArgb(custom.paintArgb);
            Color glowCol = NitroPalette.FromArgb(custom.underglowArgb);
            Color headCol = CosmeticCatalog.HeadlightColor(custom.lightKitStyle);
            int finishType = CosmeticCatalog.FinishTypeForArgb(custom.paintArgb);

            rig.bodyMaterial.SetColor("_PaintColor", paintCol);
            rig.bodyMaterial.SetColor("_AccentColor", glowCol);
            rig.bodyMaterial.SetFloat("_FinishType", finishType);

            rig.wheelRimMaterial.SetColor("_PaintColor", GetRimColor(custom.wheelStyle));
            rig.wheelRimMaterial.SetColor("_AccentColor", glowCol);
            rig.wheelRimMaterial.SetFloat("_FinishType", custom.wheelStyle == WheelStyle.FORGED_GOLD_MESH ? 1f : 0f);

            rig.headlightMaterial.SetColor("_BaseColor", headCol);
            rig.headlightMaterial.SetColor("_EmissionColor", headCol * 2.8f);

            rig.underglowMaterial.SetColor("_BaseColor", new Color(glowCol.r, glowCol.g, glowCol.b, 0.72f));
            if (rig.underglowLight != null) rig.underglowLight.color = glowCol;

            if (rig.diffuserRoot != null)
            {
                var spec = SupercarCatalog.Get(rig.carId);
                for (int i = rig.diffuserRoot.transform.childCount - 1; i >= 0; i--)
                    Object.Destroy(rig.diffuserRoot.transform.GetChild(i).gameObject);

                Material carbonMat = CreateCarMaterial(NitroPalette.CarbonDark, NitroPalette.Curb, 0, 0.62f, 0.45f);
                bool plasma = custom.diffuserStyle == DiffuserStyle.HYPER_PLASMA_DIFFUSER;
                rig.diffuserAccentMaterial.SetColor("_BaseColor", plasma ? glowCol : NitroPalette.CarbonDark);
                rig.diffuserAccentMaterial.SetColor("_EmissionColor", plasma ? glowCol * 2.4f : NitroPalette.Clear);
                BuildDiffuserGeometry(rig.diffuserRoot.transform, spec.visual.bodyWidth, custom.diffuserStyle, carbonMat, rig.diffuserAccentMaterial);
            }
        }

        private static GameObject BuildWheelAssembly(float radius, float width, WheelStyle style, Material tireMat, Material rimMat, Material accentMat)
        {
            var holder = new GameObject("WheelSpin");
            var tire = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
            DestroyCollider(tire);
            tire.name = "Tire";
            tire.transform.SetParent(holder.transform, false);
            tire.transform.localRotation = Quaternion.Euler(0f, 0f, 90f);
            tire.transform.localScale = new Vector3(radius * 2f, width * 0.5f, radius * 2f);
            ApplyMat(tire, tireMat);

            var rim = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
            DestroyCollider(rim);
            rim.name = "RimBarrel";
            rim.transform.SetParent(holder.transform, false);
            rim.transform.localRotation = Quaternion.Euler(0f, 0f, 90f);
            rim.transform.localScale = new Vector3(radius * 1.44f, width * 0.54f, radius * 1.44f);
            ApplyMat(rim, style == WheelStyle.NEON_RING_CARBON ? accentMat : rimMat);

            int spokes = style == WheelStyle.TURBINE_AERO ? 8 : (style == WheelStyle.FORGED_GOLD_MESH ? 6 : 5);
            for (int i = 0; i < spokes; i++)
            {
                float angle = (360f / spokes) * i + (style == WheelStyle.TURBINE_AERO ? 14f : 0f);
                var sp = GameObject.CreatePrimitive(PrimitiveType.Cube);
                DestroyCollider(sp);
                sp.transform.SetParent(holder.transform, false);
                sp.transform.localRotation = Quaternion.Euler(angle, 0f, 0f);
                sp.transform.localScale = new Vector3(width * 1.12f, 0.055f, radius * 1.25f);
                ApplyMat(sp, rimMat);
            }
            return holder;
        }

        private static void BuildDiffuserGeometry(Transform parent, float wid, DiffuserStyle style, Material carbonMat, Material accentMat)
        {
            float trayWidth = wid * (style == DiffuserStyle.STOCK_AERO ? 0.72f : style == DiffuserStyle.STREET_DIFFUSER ? 0.84f : 0.94f);
            float trayDepth = style == DiffuserStyle.HYPER_PLASMA_DIFFUSER ? 0.34f : 0.22f;
            CreateBox("DiffuserTray", parent, new Vector3(0f, 0.05f, -trayDepth * 0.35f), new Vector3(trayWidth, 0.08f, trayDepth), carbonMat);

            int fins = style == DiffuserStyle.STOCK_AERO ? 2 : style == DiffuserStyle.STREET_DIFFUSER ? 4 : style == DiffuserStyle.GT3_CARBON_DIFFUSER ? 6 : 7;
            float finHeight = style == DiffuserStyle.STOCK_AERO ? 0.14f : style == DiffuserStyle.STREET_DIFFUSER ? 0.22f : 0.30f;
            for (int i = 0; i < fins; i++)
            {
                float u = fins == 1 ? 0f : (i / (float)(fins - 1)) * 2f - 1f;
                float x = u * (trayWidth * 0.44f);
                bool neonFin = style == DiffuserStyle.HYPER_PLASMA_DIFFUSER && (i == 0 || i == fins - 1 || i == fins / 2);
                CreateBox("Fin_" + i, parent, new Vector3(x, finHeight * 0.45f, -trayDepth * 0.48f), new Vector3(0.04f, finHeight, trayDepth * 1.1f), neonFin ? accentMat : carbonMat);
            }
            if (style == DiffuserStyle.HYPER_PLASMA_DIFFUSER)
                CreateBox("PlasmaBlade", parent, new Vector3(0f, 0.22f, -trayDepth * 0.82f), new Vector3(trayWidth * 0.98f, 0.045f, 0.06f), accentMat);
        }

        private static void BuildSpoiler(Transform pivot, float wid, SpoilerStyle style, Material carbonMat, Material bodyMat)
        {
            float wingW = wid * (style == SpoilerStyle.LOW_GT ? 0.82f : style == SpoilerStyle.TWIN_FIN_HYPER ? 1.06f : 0.98f);
            float h = style == SpoilerStyle.LOW_GT ? 0.14f : style == SpoilerStyle.FORGED_WING ? 0.30f : 0.26f;
            CreateBox("WingBlade", pivot, new Vector3(0f, h, 0f), new Vector3(wingW, 0.055f, 0.28f), style == SpoilerStyle.LOW_GT ? bodyMat : carbonMat);
            CreateBox("StrutL", pivot, new Vector3(-wid * 0.24f, h * 0.5f, 0.02f), new Vector3(0.055f, h, 0.18f), carbonMat);
            CreateBox("StrutR", pivot, new Vector3(wid * 0.24f, h * 0.5f, 0.02f), new Vector3(0.055f, h, 0.18f), carbonMat);
            if (style != SpoilerStyle.LOW_GT)
            {
                CreateBox("EndplateL", pivot, new Vector3(-wingW * 0.5f, h, 0f), new Vector3(0.035f, 0.18f, 0.34f), bodyMat);
                CreateBox("EndplateR", pivot, new Vector3(wingW * 0.5f, h, 0f), new Vector3(0.035f, 0.18f, 0.34f), bodyMat);
            }
        }

        private static void BuildTaillights(Transform chassis, float wid, float bodyBaseY, float len, TaillightStyle style, Material mat)
        {
            float z = -len * 0.44f;
            float y = bodyBaseY + 0.34f;
            if (style == TaillightStyle.LIGHT_BAR || style == TaillightStyle.FULL_BLADE)
                CreateBox("TailBar", chassis, new Vector3(0f, y, z), new Vector3(wid * 0.84f, 0.06f, 0.10f), mat);
            else
            {
                CreateBox("TailL", chassis, new Vector3(-wid * 0.30f, y, z), new Vector3(0.42f, 0.085f, 0.10f), mat);
                CreateBox("TailR", chassis, new Vector3(wid * 0.30f, y, z), new Vector3(0.42f, 0.085f, 0.10f), mat);
            }
        }

        private static Color GetRimColor(WheelStyle style)
        {
            switch (style)
            {
                case WheelStyle.FORGED_GOLD_MESH: return NitroPalette.GoldStar;
                case WheelStyle.NEON_RING_CARBON: return NitroPalette.CarbonDark;
                case WheelStyle.TURBINE_AERO: return NitroPalette.MutedSilver;
                default: return NitroPalette.PureWhite;
            }
        }

        private static ParticleSystem CreateSmokeEmitter(string name, Transform parent, Vector3 pos, Material mat, Color tint)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            go.transform.localPosition = pos;
            var ps = go.AddComponent<ParticleSystem>();
            var main = ps.main;
            main.startLifetime = 0.42f;
            main.startSpeed = 1.8f;
            main.startSize = 0.65f;
            main.startColor = new Color(tint.r, tint.g, tint.b, 0.35f);
            main.simulationSpace = ParticleSystemSimulationSpace.World;
            var em = ps.emission;
            em.rateOverTime = 0f;
            var ren = go.GetComponent<ParticleSystemRenderer>();
            ren.sharedMaterial = mat;
            return ps;
        }

        private static ParticleSystem CreateSparksEmitter(string name, Transform parent, Vector3 pos, Material mat, Color tint)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            go.transform.localPosition = pos;
            var ps = go.AddComponent<ParticleSystem>();
            var main = ps.main;
            main.startLifetime = 0.24f;
            main.startSpeed = 7.5f;
            main.startSize = 0.22f;
            main.startColor = new Color(tint.r, tint.g, tint.b, 0.85f);
            main.simulationSpace = ParticleSystemSimulationSpace.World;
            var em = ps.emission;
            em.rateOverTime = 0f;
            var shape = ps.shape;
            shape.rotation = new Vector3(0f, 180f, 0f);
            shape.angle = 20f;
            var ren = go.GetComponent<ParticleSystemRenderer>();
            ren.sharedMaterial = mat;
            return ps;
        }

        private static Transform CreateBox(string name, Transform parent, Vector3 localPos, Vector3 scale, Material mat)
        {
            var go = GameObject.CreatePrimitive(PrimitiveType.Cube);
            DestroyCollider(go);
            go.name = name;
            go.transform.SetParent(parent, false);
            go.transform.localPosition = localPos;
            go.transform.localScale = scale;
            ApplyMat(go, mat);
            return go.transform;
        }

        private static void DestroyCollider(GameObject go)
        {
            var col = go.GetComponent<Collider>();
            if (col != null)
            {
                if (Application.isPlaying) Object.Destroy(col);
                else Object.DestroyImmediate(col);
            }
        }

        private static void ApplyMat(GameObject go, Material mat)
        {
            var r = go.GetComponent<Renderer>();
            if (r != null)
            {
                r.sharedMaterial = mat;
                r.shadowCastingMode = ShadowCastingMode.On;
                r.receiveShadows = true;
            }
        }

        public static Material CreateCarMaterial(Color paint, Color accent, int finishType, float smoothness, float metallic)
        {
            EnsureShaders();
            var m = new Material(_carShader);
            m.SetColor("_PaintColor", paint);
            m.SetColor("_AccentColor", accent);
            m.SetFloat("_FinishType", finishType);
            m.SetFloat("_Smoothness", smoothness);
            m.SetFloat("_Metallic", metallic);
            return m;
        }

        public static Material CreateEmissiveMaterial(Color baseCol, Color emission)
        {
            EnsureShaders();
            var m = new Material(_litShader);
            m.SetColor("_BaseColor", baseCol);
            m.SetFloat("_Smoothness", 0.85f);
            if (emission.maxColorComponent > 0.01f)
            {
                m.EnableKeyword("_EMISSION");
                m.SetColor("_EmissionColor", emission);
            }
            return m;
        }

        public static Material CreateSoftGlowMaterial(Color col, float alpha)
        {
            EnsureShaders();
            var m = new Material(_unlitShader);
            m.SetTexture("_BaseMap", SoftRadialGlowTexture());
            m.SetColor("_BaseColor", new Color(col.r, col.g, col.b, alpha));
            m.SetFloat("_Surface", 1f);
            m.SetInt("_SrcBlend", (int)BlendMode.SrcAlpha);
            m.SetInt("_DstBlend", (int)BlendMode.OneMinusSrcAlpha);
            m.SetInt("_ZWrite", 0);
            m.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
            m.renderQueue = (int)RenderQueue.Transparent;
            return m;
        }

        public static Material CreateTransparentUnlit(Color col, float alpha)
        {
            EnsureShaders();
            var m = new Material(_unlitShader);
            m.SetColor("_BaseColor", new Color(col.r, col.g, col.b, alpha));
            m.SetFloat("_Surface", 1f);
            m.SetInt("_SrcBlend", (int)BlendMode.SrcAlpha);
            m.SetInt("_DstBlend", (int)BlendMode.OneMinusSrcAlpha);
            m.SetInt("_ZWrite", 0);
            m.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
            m.renderQueue = (int)RenderQueue.Transparent;
            return m;
        }
    }
}
