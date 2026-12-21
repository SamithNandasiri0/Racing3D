using System.Collections.Generic;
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
                    float a = Mathf.Pow(Mathf.Clamp01(1f - d), 2.4f);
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

            // Physically grounded automotive clearcoat materials (smooth micro-flake, zero grain speckle)
            rig.bodyMaterial = CreateCarMaterial(paintCol, glowCol, finishType, 0.95f, finishType > 0 ? 0.94f : 0.78f, 0.04f);
            rig.bodyMaterial.SetFloat("_FlakeStrength", 0.018f);
            rig.wheelRimMaterial = CreateCarMaterial(GetRimColor(custom.wheelStyle), glowCol, custom.wheelStyle == WheelStyle.FORGED_GOLD_MESH ? 1 : 0, 0.92f, 0.92f, 0.04f);
            rig.diffuserAccentMaterial = CreateEmissiveMaterial(
                custom.diffuserStyle == DiffuserStyle.HYPER_PLASMA_DIFFUSER ? glowCol : NitroPalette.CarbonDark,
                custom.diffuserStyle == DiffuserStyle.HYPER_PLASMA_DIFFUSER ? glowCol * 2.0f : NitroPalette.Clear);
            rig.headlightMaterial = CreateEmissiveMaterial(headCol, headCol * 3.6f);
            rig.taillightMaterial = CreateEmissiveMaterial(new Color(0.85f, 0.06f, 0.08f), new Color(1.0f, 0.08f, 0.08f) * 2.8f);
            // Restrained underglow only pops when light kit is non-stock or during showcase
            bool isStockLights = custom.lightKitStyle == LightKitStyle.XENON_WHITE;
            rig.underglowMaterial = CreateSoftGlowMaterial(glowCol, isStockLights ? 0.06f : 0.34f);
            rig.nitroConeMaterial = CreateTransparentUnlit(NitroPalette.NeonCyan, 0.56f);

            Material carbonMat = CreateCarbonMaterial();
            Material glassMat = CreateCarMaterial(new Color(0.03f, 0.045f, 0.068f), NitroPalette.PureWhite, 1, 0.99f, 0.92f, 0.03f);
            Material darkTrimMat = CreateCarMaterial(new Color(0.045f, 0.048f, 0.055f), NitroPalette.PureWhite, 0, 0.55f, 0.25f, 0.0f);
            Material tireMat = CreateLitMaterial(new Color(0.045f, 0.047f, 0.052f), 0.16f, 0.02f);
            Material rotorMat = CreateRotorMaterial();
            Material caliperMat = CreateCarMaterial(GetCaliperColor(spec.carClass), NitroPalette.PureWhite, 0, 0.86f, 0.60f, 0.04f);
            Material chromeMat = CreateCarMaterial(new Color(0.82f, 0.84f, 0.88f), NitroPalette.PureWhite, 1, 0.96f, 0.98f, 0.02f);
            Material particleMat = CreateSoftGlowMaterial(NitroPalette.PureWhite, 0.72f);

            float len = v.bodyLength;
            float wid = v.bodyWidth;
            float hgt = v.bodyHeight;
            float bodyBaseY = v.wheelRadius * 0.48f;
            float halfBase = v.wheelbase * 0.50f;
            float halfTrack = v.trackWidth * 0.50f;

            // 1. High-resolution 18-station sculpted automotive body mesh tailored by archetype
            var bodyGo = new GameObject("SculptedBody");
            bodyGo.transform.SetParent(chassis, false);
            bodyGo.AddComponent<MeshFilter>().sharedMesh = BuildSculptedBodyMesh(len, wid, hgt, bodyBaseY, halfBase, v.wheelRadius, v.noseSlope, v.archetype);
            var bodyRen = bodyGo.AddComponent<MeshRenderer>();
            bodyRen.sharedMaterial = rig.bodyMaterial;
            bodyRen.shadowCastingMode = ShadowCastingMode.On;
            bodyRen.receiveShadows = true;

            // 2. Dark reflective obsidian glass greenhouse (realistic curved cabin — never bright cyan!)
            var glassGo = new GameObject("SculptedGreenhouse");
            glassGo.transform.SetParent(chassis, false);
            glassGo.AddComponent<MeshFilter>().sharedMesh = BuildGreenhouseMesh(len, wid * v.cabinWidthRatio, hgt, bodyBaseY, v.cabinApexOffsetZ, v.archetype);
            var glassRen = glassGo.AddComponent<MeshRenderer>();
            glassRen.sharedMaterial = glassMat;
            glassRen.shadowCastingMode = ShadowCastingMode.On;

            // Sculpted aerodynamic wing mirrors on slim stalks (clean flush cabin, no blocky RoofCap/APillar spikes)
            float roofApexZ = v.cabinApexOffsetZ;
            for (int side = -1; side <= 1; side += 2)
            {
                CreateBox(side < 0 ? "MirrorStalkL" : "MirrorStalkR", chassis,
                    new Vector3(side * (wid * 0.44f), bodyBaseY + 0.50f, roofApexZ + len * 0.14f),
                    new Vector3(0.16f, 0.028f, 0.05f), darkTrimMat);
                var cap = CreateBox(side < 0 ? "MirrorCapL" : "MirrorCapR", chassis,
                    new Vector3(side * (wid * 0.515f), bodyBaseY + 0.525f, roofApexZ + len * 0.13f),
                    new Vector3(0.12f, 0.062f, 0.17f), v.archetype == BodyArchetype.TRACK_GT || v.archetype == BodyArchetype.HYPER_AERO ? carbonMat : rig.bodyMaterial);
                cap.localRotation = Quaternion.Euler(0f, side * -12f, 0f);
            }

            // 3. Recessed front carbon grille, cooling ducts, aero splitter & side skirts
            CreateBox("FrontGrille", chassis, new Vector3(0f, bodyBaseY + 0.11f, len * 0.482f), new Vector3(wid * 0.54f, 0.14f, 0.10f), darkTrimMat);
            CreateBox("FrontSplitter", chassis, new Vector3(0f, bodyBaseY + 0.015f, len * 0.485f), new Vector3(wid * 0.90f, 0.032f, 0.28f), carbonMat);
            CreateBox("SplitterCanardL", chassis, new Vector3(-wid * 0.455f, bodyBaseY + 0.06f, len * 0.44f), new Vector3(0.06f, 0.09f, 0.22f), carbonMat);
            CreateBox("SplitterCanardR", chassis, new Vector3(wid * 0.455f, bodyBaseY + 0.06f, len * 0.44f), new Vector3(0.06f, 0.09f, 0.22f), carbonMat);
            CreateBox("SideSkirtL", chassis, new Vector3(-wid * 0.48f, bodyBaseY + 0.025f, 0f), new Vector3(0.09f, 0.048f, v.wheelbase * 0.78f), carbonMat);
            CreateBox("SideSkirtR", chassis, new Vector3(wid * 0.48f, bodyBaseY + 0.025f, 0f), new Vector3(0.09f, 0.048f, v.wheelbase * 0.78f), carbonMat);

            // Recessed side air intakes & rear deck cooling louvers
            CreateBox("IntakeL", chassis, new Vector3(-wid * 0.472f, bodyBaseY + 0.29f, -len * 0.05f), new Vector3(0.055f, 0.18f, 0.78f), darkTrimMat);
            CreateBox("IntakeR", chassis, new Vector3(wid * 0.472f, bodyBaseY + 0.29f, -len * 0.05f), new Vector3(0.055f, 0.18f, 0.78f), darkTrimMat);
            for (int i = 0; i < 4; i++)
            {
                CreateBox("RearLouver_" + i, chassis,
                    new Vector3(0f, bodyBaseY + 0.565f - i * 0.015f, -len * 0.18f - i * 0.18f),
                    new Vector3(wid * 0.36f, 0.02f, 0.06f), darkTrimMat);
            }

            // 4. Recessed projector LED headlights with sharp DRL light blades
            for (int side = -1; side <= 1; side += 2)
            {
                var bezel = CreateBox(side < 0 ? "HeadBezelL" : "HeadBezelR", chassis,
                    new Vector3(side * wid * 0.325f, bodyBaseY + 0.305f, len * 0.425f),
                    new Vector3(0.40f, 0.065f, 0.24f), darkTrimMat);
                bezel.localRotation = Quaternion.Euler(14f, side * 14f, side * -6f);

                var drl = CreateBox(side < 0 ? "HeadlightL" : "HeadlightR", chassis,
                    new Vector3(side * wid * 0.325f, bodyBaseY + 0.318f, len * 0.445f),
                    new Vector3(0.36f, 0.026f, 0.12f), rig.headlightMaterial);
                drl.localRotation = Quaternion.Euler(14f, side * 14f, side * -6f);

                var proj = CreateBox(side < 0 ? "ProjectorL" : "ProjectorR", chassis,
                    new Vector3(side * wid * 0.275f, bodyBaseY + 0.318f, len * 0.435f),
                    new Vector3(0.085f, 0.038f, 0.08f), rig.headlightMaterial);
                proj.localRotation = Quaternion.Euler(12f, side * 10f, 0f);
            }

            // 5. Recessed rear taillight assembly
            BuildTaillights(chassis, wid, bodyBaseY, len, v.taillightStyle, darkTrimMat, rig.taillightMaterial);

            // 6. Active Rear Spoiler Pivot
            var spoilerPivot = new GameObject("SpoilerPivot").transform;
            spoilerPivot.SetParent(chassis, false);
            spoilerPivot.localPosition = new Vector3(0f, bodyBaseY + 0.56f, -len * 0.435f);
            BuildSpoiler(spoilerPivot, wid, v.spoilerStyle, carbonMat, rig.bodyMaterial);
            rig.spoilerPivot = spoilerPivot;

            // 7. Rear Carbon Diffuser ("suffixer")
            var diffuser = new GameObject("RearDiffuser");
            diffuser.transform.SetParent(chassis, false);
            diffuser.transform.localPosition = new Vector3(0f, bodyBaseY + 0.025f, -len * 0.475f);
            BuildDiffuserGeometry(diffuser.transform, wid, custom.diffuserStyle, carbonMat, rig.diffuserAccentMaterial);
            rig.diffuserRoot = diffuser;

            // 8. Metallic Exhaust Tips & Volumetric Nitro Cones
            float exSpread = v.quadCenterExhaust ? 0.17f : (v.dualExhaustSplit ? wid * 0.27f : 0.22f);
            int pipes = v.quadCenterExhaust ? 4 : 2;
            for (int i = 0; i < pipes; i++)
            {
                float sx = pipes == 4
                    ? Mathf.Lerp(-0.27f, 0.27f, i / 3f)
                    : (i == 0 ? -exSpread : exSpread);
                var pipe = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
                DestroyCollider(pipe);
                pipe.name = "Exhaust_" + i;
                pipe.transform.SetParent(chassis, false);
                pipe.transform.localPosition = new Vector3(sx, bodyBaseY + 0.145f, -len * 0.482f);
                pipe.transform.localRotation = Quaternion.Euler(90f, 0f, 0f);
                pipe.transform.localScale = new Vector3(pipes == 4 ? 0.085f : 0.105f, 0.09f, pipes == 4 ? 0.085f : 0.105f);
                ApplyMat(pipe, chromeMat);
            }
            for (int i = 0; i < 2; i++)
            {
                float sx = i == 0 ? -exSpread : exSpread;
                var cone = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
                DestroyCollider(cone);
                cone.name = "NitroCone_" + i;
                cone.transform.SetParent(chassis, false);
                cone.transform.localPosition = new Vector3(sx, bodyBaseY + 0.145f, -len * 0.48f - 0.72f);
                cone.transform.localRotation = Quaternion.Euler(90f, 0f, 0f);
                cone.transform.localScale = new Vector3(0.15f, 0.70f, 0.15f);
                ApplyMat(cone, rig.nitroConeMaterial);
                cone.SetActive(false);
                rig.nitroCones[i] = cone;
            }

            // 9. Recessed fender arch cutouts reveal wheels cleanly with zero hood clipping
            Vector3[] wheelPos =
            {
                new Vector3(-(halfTrack + 0.055f), v.wheelRadius, halfBase),
                new Vector3(halfTrack + 0.055f, v.wheelRadius, halfBase),
                new Vector3(-(halfTrack + 0.055f), v.wheelRadius, -halfBase),
                new Vector3(halfTrack + 0.055f, v.wheelRadius, -halfBase)
            };

            // 10. Realistic multi-part wheels (profiled rubber tire, deep recessed barrel, visible cross-drilled rotor, painted caliper, crisp outer spokes)
            for (int i = 0; i < 4; i++)
            {
                bool isLeft = (i % 2 == 0);
                var pivot = new GameObject("WheelPivot_" + i).transform;
                pivot.SetParent(root.transform, false);
                pivot.localPosition = wheelPos[i];
                if (i < 2) rig.frontSteerPivots[i] = pivot;

                // Static painted brake caliper mounted cleanly inside rim behind outer spokes
                var cal = CreateBox("BrakeCaliper_" + i, pivot,
                    new Vector3(isLeft ? -v.wheelWidth * 0.26f : v.wheelWidth * 0.26f, 0.03f, -v.wheelRadius * 0.36f),
                    new Vector3(0.065f, 0.16f, 0.095f), caliperMat);
                cal.localRotation = Quaternion.Euler(14f, 0f, 0f);

                var spinObj = BuildWheelAssembly(v.wheelRadius, v.wheelWidth, isLeft, custom.wheelStyle, tireMat, rig.wheelRimMaterial, rotorMat, darkTrimMat);
                spinObj.transform.SetParent(pivot, false);
                rig.wheelMeshes[i] = spinObj.transform;
            }

            // 11. Realistic soft elliptical ambient-occlusion contact shadow underneath chassis
            var shadowQuad = GameObject.CreatePrimitive(PrimitiveType.Quad);
            DestroyCollider(shadowQuad);
            shadowQuad.name = "ContactShadow";
            shadowQuad.transform.SetParent(root.transform, false);
            shadowQuad.transform.localPosition = new Vector3(0f, 0.014f, 0f);
            shadowQuad.transform.localRotation = Quaternion.Euler(90f, 0f, 0f);
            shadowQuad.transform.localScale = new Vector3(wid * 1.24f, len * 1.16f, 1f);
            ApplyMatNoShadow(shadowQuad, CreateTextureTransparentMaterial(ProceduralTextureLibrary.SoftContactShadow(), NitroPalette.PureWhite, 1.0f));

            // 12. Subtle optional neon underglow halo (restrained unless player equips neon kit)
            var glowQuad = GameObject.CreatePrimitive(PrimitiveType.Quad);
            DestroyCollider(glowQuad);
            glowQuad.name = "UnderglowHalo";
            glowQuad.transform.SetParent(root.transform, false);
            glowQuad.transform.localPosition = new Vector3(0f, 0.022f, 0f);
            glowQuad.transform.localRotation = Quaternion.Euler(90f, 0f, 0f);
            glowQuad.transform.localScale = new Vector3(wid * 1.38f, len * 1.18f, 1f);
            ApplyMatNoShadow(glowQuad, rig.underglowMaterial);
            rig.underglowPlane = glowQuad;

            var glowLightObj = new GameObject("UnderglowLight");
            glowLightObj.transform.SetParent(root.transform, false);
            glowLightObj.transform.localPosition = new Vector3(0f, 0.11f, 0f);
            var pl = glowLightObj.AddComponent<Light>();
            pl.type = LightType.Point;
            pl.color = glowCol;
            pl.intensity = isStockLights ? 0.12f : 0.72f;
            pl.range = 3.8f;
            rig.underglowLight = pl;

            // Drift smoke & nitro sparks
            rig.driftSmokeLeft = CreateSmokeEmitter("DriftSmokeL", root.transform, new Vector3(-halfTrack, 0.14f, -halfBase), particleMat, NitroPalette.MutedSilver);
            rig.driftSmokeRight = CreateSmokeEmitter("DriftSmokeR", root.transform, new Vector3(halfTrack, 0.14f, -halfBase), particleMat, NitroPalette.MutedSilver);
            rig.nitroSparks = CreateSparksEmitter("NitroSparks", chassis, new Vector3(0f, bodyBaseY + 0.16f, -len * 0.48f), particleMat, glowCol);

            return rig;
        }

        private static Mesh BuildSculptedBodyMesh(float len, float wid, float hgt, float baseY, float halfBase, float wheelRad, float noseSlope, BodyArchetype arch)
        {
            // 18 longitudinal stations with wheel-arch flare/cutouts & archetype-specific hood/deck curves
            const int rings = 18;
            const int ringVerts = 12;
            float hl = len * 0.5f;
            float hw = wid * 0.5f;

            float[] zFrac = { -1.00f, -0.94f, -0.84f, -0.70f, -0.56f, -0.44f, -0.32f, -0.18f, -0.02f, 0.14f, 0.28f, 0.42f, 0.56f, 0.68f, 0.80f, 0.90f, 0.97f, 1.00f };
            var verts = new Vector3[rings * ringVerts + 2];
            var tris = new List<int>();

            float deckPeak = arch == BodyArchetype.HYPER_AERO ? 0.57f : arch == BodyArchetype.MID_EXOTIC ? 0.58f : 0.55f;
            float noseLow = arch == BodyArchetype.HYPER_AERO ? 0.15f : arch == BodyArchetype.MID_EXOTIC ? 0.17f : 0.21f;

            for (int r = 0; r < rings; r++)
            {
                float zf = zFrac[r];
                float z = zf * hl;

                // Smooth front & rear fender flares centered on wheel axles
                float dFront = Mathf.Abs(z - halfBase);
                float dRear = Mathf.Abs(z + halfBase);
                float archFlareF = Mathf.Exp(-dFront * dFront * 4.8f) * 0.085f;
                float archFlareR = Mathf.Exp(-dRear * dRear * 4.4f) * (arch == BodyArchetype.TRACK_GT || arch == BodyArchetype.HYPER_AERO ? 0.115f : 0.095f);

                // Plan-view body taper (sleek pinched waist + wide haunches + tapered nose)
                float plan = 1.0f;
                if (zf < -0.78f) plan = Mathf.Lerp(0.82f, 1.00f, Mathf.InverseLerp(-1.0f, -0.78f, zf));
                else if (zf > 0.72f) plan = Mathf.Lerp(1.00f, 0.70f, Mathf.Pow(Mathf.InverseLerp(0.72f, 1.0f, zf), 1.45f));
                else if (zf > -0.25f && zf < 0.30f) plan = 0.945f; // subtle hourglass coke-bottle waist

                float w = hw * (plan + archFlareF + archFlareR);
                float wUpper = w * (zf > 0.6f ? 0.88f : 0.84f);

                // Side elevation hood/beltline profile with proud muscular fender arches clearing tires cleanly
                float yt;
                if (zf <= -0.35f)
                    yt = baseY + Mathf.Lerp(0.50f, deckPeak, Mathf.InverseLerp(-1.0f, -0.35f, zf));
                else if (zf <= 0.32f)
                    yt = baseY + Mathf.Lerp(deckPeak, 0.50f, Mathf.InverseLerp(-0.35f, 0.32f, zf));
                else
                    yt = baseY + Mathf.Lerp(0.50f, noseLow, Mathf.Pow(Mathf.InverseLerp(0.32f, 1.0f, zf), 1.15f + noseSlope * 0.4f));

                float wheelArchCrest = Mathf.Max(archFlareF * 1.9f, archFlareR * 1.5f);
                float wheelArchLift = 0f;
                if (dFront < wheelRad * 1.18f)
                    wheelArchLift = Mathf.Max(wheelArchLift, Mathf.Sqrt(Mathf.Max(0f, 1f - Mathf.Pow(dFront / (wheelRad * 1.18f), 2f))) * wheelRad * 1.65f);
                if (dRear < wheelRad * 1.20f)
                    wheelArchLift = Mathf.Max(wheelArchLift, Mathf.Sqrt(Mathf.Max(0f, 1f - Mathf.Pow(dRear / (wheelRad * 1.20f), 2f))) * wheelRad * 1.68f);

                float yb = baseY + (Mathf.Abs(zf) > 0.92f ? 0.06f : 0.015f);
                float ybEdge = yb + wheelArchLift;
                float ym = Mathf.Max(ybEdge + 0.02f, Mathf.Lerp(yb, yt + wheelArchCrest * 0.5f, 0.58f));
                float crown = arch == BodyArchetype.HYPER_AERO ? -0.025f : 0.022f; // Valkyrie/Jesko low center hood valley vs coupe dome

                int o = r * ringVerts;
                // 12-point cross section clockwise viewed from rear (-Z looking +Z)
                verts[o + 0] = new Vector3(-w * 0.80f, yb, z);
                verts[o + 1] = new Vector3(-w * 0.94f, ybEdge, z);
                verts[o + 2] = new Vector3(-w * 1.00f, ym, z);
                verts[o + 3] = new Vector3(-wUpper, yt + wheelArchCrest - 0.01f, z);
                verts[o + 4] = new Vector3(-wUpper * 0.58f, yt + wheelArchCrest * 0.45f + 0.02f, z);
                verts[o + 5] = new Vector3(-wUpper * 0.22f, yt + crown, z);
                verts[o + 6] = new Vector3(wUpper * 0.22f, yt + crown, z);
                verts[o + 7] = new Vector3(wUpper * 0.58f, yt + wheelArchCrest * 0.45f + 0.02f, z);
                verts[o + 8] = new Vector3(wUpper, yt + wheelArchCrest - 0.01f, z);
                verts[o + 9] = new Vector3(w * 1.00f, ym, z);
                verts[o + 10] = new Vector3(w * 0.94f, ybEdge, z);
                verts[o + 11] = new Vector3(w * 0.80f, yb, z);
            }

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

            int rearCenter = rings * ringVerts;
            int frontCenter = rearCenter + 1;
            verts[rearCenter] = new Vector3(0f, baseY + 0.28f, zFrac[0] * hl);
            verts[frontCenter] = new Vector3(0f, baseY + 0.14f, zFrac[rings - 1] * hl);
            int fBase = (rings - 1) * ringVerts;
            for (int i = 0; i < ringVerts; i++)
            {
                int inxt = (i + 1) % ringVerts;
                tris.Add(rearCenter); tris.Add(i); tris.Add(inxt);
                tris.Add(frontCenter); tris.Add(fBase + inxt); tris.Add(fBase + i);
            }

            var mesh = new Mesh { name = "SculptedSupercarBody" };
            mesh.vertices = verts;
            mesh.triangles = tris.ToArray();
            mesh.RecalculateNormals();
            mesh.RecalculateBounds();
            return mesh;
        }

        private static Mesh BuildGreenhouseMesh(float len, float cabinWid, float hgt, float baseY, float apexZ, BodyArchetype arch)
        {
            const int rings = 6;
            const int ringVerts = 8;
            float hl = len * (arch == BodyArchetype.HYPER_AERO ? 0.27f : 0.25f);
            float hw = cabinWid * 0.48f;
            float yBot = baseY + 0.45f;
            float yTop = baseY + (hgt - baseY) * (arch == BodyArchetype.HYPER_AERO ? 0.85f : 0.89f);

            float[] zPos = {
                apexZ - hl * 1.48f, apexZ - hl * 0.92f, apexZ - hl * 0.35f,
                apexZ + hl * 0.22f, apexZ + hl * 0.78f, apexZ + hl * 1.24f
            };
            float[] wScale = { 0.72f, 0.92f, 1.00f, 0.98f, 0.90f, 0.76f };
            float[] yHeights = {
                yBot + 0.05f, Mathf.Lerp(yBot, yTop, 0.72f), yTop,
                yTop - 0.01f, Mathf.Lerp(yBot, yTop, 0.66f), yBot + 0.01f
            };

            var verts = new Vector3[rings * ringVerts + 2];
            var tris = new List<int>();
            for (int r = 0; r < rings; r++)
            {
                float z = zPos[r];
                float w = hw * wScale[r];
                float wt = w * (arch == BodyArchetype.HYPER_AERO ? 0.64f : 0.72f);
                float yt = yHeights[r];
                float ym = Mathf.Lerp(yBot, yt, 0.52f);
                int o = r * ringVerts;
                verts[o + 0] = new Vector3(-w, yBot, z);
                verts[o + 1] = new Vector3(-w * 0.92f, ym, z);
                verts[o + 2] = new Vector3(-wt, yt, z);
                verts[o + 3] = new Vector3(-wt * 0.35f, yt + 0.022f, z);
                verts[o + 4] = new Vector3(wt * 0.35f, yt + 0.022f, z);
                verts[o + 5] = new Vector3(wt, yt, z);
                verts[o + 6] = new Vector3(w * 0.92f, ym, z);
                verts[o + 7] = new Vector3(w, yBot, z);
            }

            for (int r = 0; r < rings - 1; r++)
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

            int rCenter = rings * ringVerts;
            int fCenter = rCenter + 1;
            verts[rCenter] = new Vector3(0f, yBot + 0.03f, zPos[0]);
            verts[fCenter] = new Vector3(0f, yBot + 0.01f, zPos[rings - 1]);
            int fBase = (rings - 1) * ringVerts;
            for (int i = 0; i < ringVerts; i++)
            {
                int inxt = (i + 1) % ringVerts;
                tris.Add(rCenter); tris.Add(i); tris.Add(inxt);
                tris.Add(fCenter); tris.Add(fBase + inxt); tris.Add(fBase + i);
            }

            var mesh = new Mesh { name = "SculptedGreenhouse" };
            mesh.vertices = verts;
            mesh.triangles = tris.ToArray();
            mesh.RecalculateNormals();
            mesh.RecalculateBounds();
            return mesh;
        }

        private static Mesh BuildTireMesh(float outerRadius, float width)
        {
            const int segs = 24;
            float hw = width * 0.5f;
            float inner = outerRadius * 0.68f;
            float midR = outerRadius * 0.94f;
            // 8 profile points around cross section (revolved around X axis)
            Vector2[] profile =
            {
                new Vector2(-hw * 0.88f, inner),
                new Vector2(-hw, midR),
                new Vector2(-hw * 0.84f, outerRadius),
                new Vector2(hw * 0.84f, outerRadius),
                new Vector2(hw, midR),
                new Vector2(hw * 0.88f, inner),
                new Vector2(hw * 0.72f, inner * 0.96f),
                new Vector2(-hw * 0.72f, inner * 0.96f)
            };
            int pCount = profile.Length;
            var verts = new Vector3[segs * pCount];
            var tris = new List<int>();
            for (int s = 0; s < segs; s++)
            {
                float ang = (s / (float)segs) * Mathf.PI * 2f;
                float cy = Mathf.Cos(ang);
                float sz = Mathf.Sin(ang);
                for (int p = 0; p < pCount; p++)
                {
                    verts[s * pCount + p] = new Vector3(profile[p].x, cy * profile[p].y, sz * profile[p].y);
                }
            }
            for (int s = 0; s < segs; s++)
            {
                int sn = (s + 1) % segs;
                for (int p = 0; p < pCount; p++)
                {
                    int pn = (p + 1) % pCount;
                    int a = s * pCount + p;
                    int b = sn * pCount + p;
                    int c = s * pCount + pn;
                    int d = sn * pCount + pn;
                    tris.Add(a); tris.Add(c); tris.Add(b);
                    tris.Add(b); tris.Add(c); tris.Add(d);
                }
            }
            var mesh = new Mesh { name = "ProfiledTire" };
            mesh.vertices = verts;
            mesh.triangles = tris.ToArray();
            mesh.RecalculateNormals();
            mesh.RecalculateBounds();
            return mesh;
        }

        private static GameObject BuildWheelAssembly(float radius, float width, bool isLeft, WheelStyle style, Material tireMat, Material rimMat, Material rotorMat, Material accentMat)
        {
            var holder = new GameObject("WheelSpin");

            // Profiled rounded rubber tire
            var tireGo = new GameObject("Tire");
            tireGo.transform.SetParent(holder.transform, false);
            tireGo.AddComponent<MeshFilter>().sharedMesh = BuildTireMesh(radius, width);
            var tireRen = tireGo.AddComponent<MeshRenderer>();
            tireRen.sharedMaterial = tireMat;
            tireRen.shadowCastingMode = ShadowCastingMode.On;

            // Dark inner wheel barrel backing (recessed behind rotor & spokes)
            var innerBarrel = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
            DestroyCollider(innerBarrel);
            innerBarrel.name = "InnerBarrel";
            innerBarrel.transform.SetParent(holder.transform, false);
            innerBarrel.transform.localPosition = new Vector3(isLeft ? width * 0.10f : -width * 0.10f, 0f, 0f);
            innerBarrel.transform.localRotation = Quaternion.Euler(0f, 0f, 90f);
            innerBarrel.transform.localScale = new Vector3(radius * 1.32f, width * 0.28f, radius * 1.32f);
            ApplyMat(innerBarrel, accentMat);

            // Cross-drilled metallic brake rotor clearly visible behind spokes!
            var rotor = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
            DestroyCollider(rotor);
            rotor.name = "BrakeRotor";
            rotor.transform.SetParent(holder.transform, false);
            rotor.transform.localPosition = new Vector3(isLeft ? -width * 0.21f : width * 0.21f, 0f, 0f);
            rotor.transform.localRotation = Quaternion.Euler(0f, 0f, 90f);
            rotor.transform.localScale = new Vector3(radius * 1.12f, 0.024f, radius * 1.12f);
            ApplyMat(rotor, rotorMat);

            // Recessed center hub locknut on outer face
            float faceX = isLeft ? -width * 0.42f : width * 0.42f;
            var hub = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
            DestroyCollider(hub);
            hub.name = "CenterHub";
            hub.transform.SetParent(holder.transform, false);
            hub.transform.localPosition = new Vector3(faceX, 0f, 0f);
            hub.transform.localRotation = Quaternion.Euler(0f, 0f, 90f);
            hub.transform.localScale = new Vector3(radius * 0.28f, 0.042f, radius * 0.28f);
            ApplyMat(hub, rimMat);

            // Crisp outer multi-spoke alloy face (clearly shows rotor & caliper behind!)
            int spokes = style == WheelStyle.TURBINE_AERO ? 10 : (style == WheelStyle.FORGED_GOLD_MESH ? 8 : 5);
            for (int i = 0; i < spokes; i++)
            {
                float angle = (360f / spokes) * i + (style == WheelStyle.TURBINE_AERO ? 14f : 0f);
                var sp = GameObject.CreatePrimitive(PrimitiveType.Cube);
                DestroyCollider(sp);
                sp.transform.SetParent(holder.transform, false);
                sp.transform.localPosition = new Vector3(faceX, 0f, 0f);
                sp.transform.localRotation = Quaternion.Euler(angle, 0f, 0f);
                sp.transform.localScale = new Vector3(0.032f, style == WheelStyle.TWIN_5_SPOKE ? 0.046f : 0.030f, radius * 1.32f);
                ApplyMat(sp, rimMat);
            }
            return holder;
        }

        public static void ApplyCustomization(SupercarRigRefs rig, CarCustomization custom)
        {
            if (rig == null) return;
            EnsureShaders();
            Color paintCol = NitroPalette.FromArgb(custom.paintArgb);
            Color glowCol = NitroPalette.FromArgb(custom.underglowArgb);
            Color headCol = CosmeticCatalog.HeadlightColor(custom.lightKitStyle);
            int finishType = CosmeticCatalog.FinishTypeForArgb(custom.paintArgb);
            bool isStockLights = custom.lightKitStyle == LightKitStyle.XENON_WHITE;

            rig.bodyMaterial.SetColor("_PaintColor", paintCol);
            rig.bodyMaterial.SetColor("_AccentColor", glowCol);
            rig.bodyMaterial.SetFloat("_FinishType", finishType);
            rig.bodyMaterial.SetFloat("_Metallic", finishType > 0 ? 0.94f : 0.78f);

            rig.wheelRimMaterial.SetColor("_PaintColor", GetRimColor(custom.wheelStyle));
            rig.wheelRimMaterial.SetColor("_AccentColor", glowCol);
            rig.wheelRimMaterial.SetFloat("_FinishType", custom.wheelStyle == WheelStyle.FORGED_GOLD_MESH ? 1f : 0f);

            rig.headlightMaterial.SetColor("_BaseColor", headCol);
            rig.headlightMaterial.SetColor("_EmissionColor", headCol * 3.6f);

            rig.underglowMaterial.SetColor("_BaseColor", new Color(glowCol.r, glowCol.g, glowCol.b, isStockLights ? 0.06f : 0.34f));
            if (rig.underglowLight != null)
            {
                rig.underglowLight.color = glowCol;
                rig.underglowLight.intensity = isStockLights ? 0.12f : 0.72f;
            }

            if (rig.diffuserRoot != null)
            {
                var spec = SupercarCatalog.Get(rig.carId);
                for (int i = rig.diffuserRoot.transform.childCount - 1; i >= 0; i--)
                    Object.Destroy(rig.diffuserRoot.transform.GetChild(i).gameObject);

                Material carbonMat = CreateCarbonMaterial();
                bool plasma = custom.diffuserStyle == DiffuserStyle.HYPER_PLASMA_DIFFUSER;
                rig.diffuserAccentMaterial.SetColor("_BaseColor", plasma ? glowCol : NitroPalette.CarbonDark);
                rig.diffuserAccentMaterial.SetColor("_EmissionColor", plasma ? glowCol * 2.0f : NitroPalette.Clear);
                BuildDiffuserGeometry(rig.diffuserRoot.transform, spec.visual.bodyWidth, custom.diffuserStyle, carbonMat, rig.diffuserAccentMaterial);
            }
        }

        private static void BuildDiffuserGeometry(Transform parent, float wid, DiffuserStyle style, Material carbonMat, Material accentMat)
        {
            float trayWidth = wid * (style == DiffuserStyle.STOCK_AERO ? 0.72f : style == DiffuserStyle.STREET_DIFFUSER ? 0.84f : 0.92f);
            float trayDepth = style == DiffuserStyle.HYPER_PLASMA_DIFFUSER ? 0.34f : 0.24f;
            CreateBox("DiffuserTray", parent, new Vector3(0f, 0.055f, -trayDepth * 0.30f), new Vector3(trayWidth, 0.065f, trayDepth), carbonMat);

            int fins = style == DiffuserStyle.STOCK_AERO ? 4 : style == DiffuserStyle.STREET_DIFFUSER ? 5 : style == DiffuserStyle.GT3_CARBON_DIFFUSER ? 6 : 7;
            float finHeight = style == DiffuserStyle.STOCK_AERO ? 0.13f : style == DiffuserStyle.STREET_DIFFUSER ? 0.20f : 0.26f;
            for (int i = 0; i < fins; i++)
            {
                float u = fins == 1 ? 0f : (i / (float)(fins - 1)) * 2f - 1f;
                float x = u * (trayWidth * 0.44f);
                bool neonFin = style == DiffuserStyle.HYPER_PLASMA_DIFFUSER && (i == 0 || i == fins - 1 || i == fins / 2);
                CreateBox("Fin_" + i, parent, new Vector3(x, finHeight * 0.45f, -trayDepth * 0.45f), new Vector3(0.035f, finHeight, trayDepth * 1.1f), neonFin ? accentMat : carbonMat);
            }
            if (style == DiffuserStyle.HYPER_PLASMA_DIFFUSER)
                CreateBox("PlasmaBlade", parent, new Vector3(0f, 0.19f, -trayDepth * 0.78f), new Vector3(trayWidth * 0.96f, 0.035f, 0.05f), accentMat);
        }

        private static void BuildSpoiler(Transform pivot, float wid, SpoilerStyle style, Material carbonMat, Material bodyMat)
        {
            float wingW = wid * (style == SpoilerStyle.LOW_GT ? 0.80f : style == SpoilerStyle.TWIN_FIN_HYPER ? 1.04f : 0.96f);
            float h = style == SpoilerStyle.LOW_GT ? 0.13f : style == SpoilerStyle.FORGED_WING ? 0.28f : 0.24f;
            CreateBox("WingBlade", pivot, new Vector3(0f, h, 0f), new Vector3(wingW, 0.038f, 0.26f), style == SpoilerStyle.LOW_GT ? bodyMat : carbonMat);
            CreateBox("StrutL", pivot, new Vector3(-wid * 0.24f, h * 0.5f, 0.02f), new Vector3(0.042f, h, 0.14f), carbonMat);
            CreateBox("StrutR", pivot, new Vector3(wid * 0.24f, h * 0.5f, 0.02f), new Vector3(0.042f, h, 0.14f), carbonMat);
            if (style != SpoilerStyle.LOW_GT)
            {
                CreateBox("EndplateL", pivot, new Vector3(-wingW * 0.5f, h, 0f), new Vector3(0.026f, 0.16f, 0.30f), bodyMat);
                CreateBox("EndplateR", pivot, new Vector3(wingW * 0.5f, h, 0f), new Vector3(0.026f, 0.16f, 0.30f), bodyMat);
            }
        }

        private static void BuildTaillights(Transform chassis, float wid, float bodyBaseY, float len, TaillightStyle style, Material trimMat, Material mat)
        {
            float z = -len * 0.468f;
            float y = bodyBaseY + 0.35f;
            CreateBox("RearFascia", chassis, new Vector3(0f, y, z + 0.015f), new Vector3(wid * 0.86f, 0.14f, 0.06f), trimMat);
            if (style == TaillightStyle.LIGHT_BAR || style == TaillightStyle.FULL_BLADE)
            {
                CreateBox("TailBar", chassis, new Vector3(0f, y + 0.01f, z), new Vector3(wid * 0.82f, 0.035f, 0.07f), mat);
            }
            else if (style == TaillightStyle.QUAD_RINGS)
            {
                for (int i = -1; i <= 1; i += 2)
                {
                    CreateBox("TailOuter_" + i, chassis, new Vector3(i * wid * 0.33f, y, z), new Vector3(0.11f, 0.08f, 0.07f), mat);
                    CreateBox("TailInner_" + i, chassis, new Vector3(i * wid * 0.22f, y, z), new Vector3(0.11f, 0.08f, 0.07f), mat);
                }
            }
            else
            {
                CreateBox("TailL", chassis, new Vector3(-wid * 0.30f, y, z), new Vector3(0.40f, 0.048f, 0.07f), mat);
                CreateBox("TailR", chassis, new Vector3(wid * 0.30f, y, z), new Vector3(0.40f, 0.048f, 0.07f), mat);
            }
        }

        private static Color GetRimColor(WheelStyle style)
        {
            switch (style)
            {
                case WheelStyle.FORGED_GOLD_MESH: return new Color(0.76f, 0.60f, 0.28f);
                case WheelStyle.NEON_RING_CARBON: return new Color(0.14f, 0.15f, 0.18f);
                case WheelStyle.TURBINE_AERO: return new Color(0.54f, 0.56f, 0.60f);
                default: return new Color(0.76f, 0.78f, 0.82f);
            }
        }

        private static Color GetCaliperColor(CarClass cls)
        {
            switch (cls)
            {
                case CarClass.A: return new Color(0.92f, 0.68f, 0.12f);
                case CarClass.B: return new Color(0.86f, 0.14f, 0.14f);
                case CarClass.C: return new Color(0.92f, 0.42f, 0.08f);
                default: return new Color(0.78f, 0.16f, 0.18f);
            }
        }

        private static ParticleSystem CreateSmokeEmitter(string name, Transform parent, Vector3 pos, Material mat, Color tint)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            go.transform.localPosition = pos;
            var ps = go.AddComponent<ParticleSystem>();
            var main = ps.main;
            main.startLifetime = 0.48f;
            main.startSpeed = 1.6f;
            main.startSize = 0.72f;
            main.startColor = new Color(tint.r, tint.g, tint.b, 0.30f);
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
            main.startSize = 0.18f;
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

        private static void ApplyMatNoShadow(GameObject go, Material mat)
        {
            var r = go.GetComponent<Renderer>();
            if (r != null)
            {
                r.sharedMaterial = mat;
                r.shadowCastingMode = ShadowCastingMode.Off;
                r.receiveShadows = false;
            }
        }

        public static Material CreateCarMaterial(Color paint, Color accent, int finishType, float smoothness, float metallic, float rimIntensity = 0.08f)
        {
            EnsureShaders();
            var m = new Material(_carShader);
            m.SetColor("_PaintColor", paint);
            m.SetColor("_AccentColor", accent);
            m.SetFloat("_FinishType", finishType);
            m.SetFloat("_Smoothness", smoothness);
            m.SetFloat("_Metallic", metallic);
            m.SetFloat("_RimIntensity", rimIntensity);
            return m;
        }

        public static Material CreateLitMaterial(Color baseCol, float smoothness, float metallic)
        {
            EnsureShaders();
            var m = new Material(_litShader);
            m.SetColor("_BaseColor", baseCol);
            m.SetFloat("_Smoothness", smoothness);
            m.SetFloat("_Metallic", metallic);
            return m;
        }

        public static Material CreateCarbonMaterial()
        {
            EnsureShaders();
            var m = new Material(_litShader);
            m.SetTexture("_BaseMap", ProceduralTextureLibrary.CarbonAlbedo());
            m.SetTexture("_BumpMap", ProceduralTextureLibrary.CarbonNormal());
            m.EnableKeyword("_NORMALMAP");
            m.SetColor("_BaseColor", Color.white);
            m.SetFloat("_Smoothness", 0.68f);
            m.SetFloat("_Metallic", 0.35f);
            m.SetTextureScale("_BaseMap", new Vector2(6f, 6f));
            m.SetTextureScale("_BumpMap", new Vector2(6f, 6f));
            return m;
        }

        public static Material CreateRotorMaterial()
        {
            EnsureShaders();
            var m = new Material(_litShader);
            m.SetTexture("_BaseMap", ProceduralTextureLibrary.BrakeRotorAlbedo());
            m.SetColor("_BaseColor", Color.white);
            m.SetFloat("_Smoothness", 0.78f);
            m.SetFloat("_Metallic", 0.92f);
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

        public static Material CreateTextureTransparentMaterial(Texture2D tex, Color col, float alpha)
        {
            EnsureShaders();
            var m = new Material(_unlitShader);
            m.SetTexture("_BaseMap", tex);
            m.SetColor("_BaseColor", new Color(col.r, col.g, col.b, alpha));
            m.SetFloat("_Surface", 1f);
            m.SetInt("_SrcBlend", (int)BlendMode.SrcAlpha);
            m.SetInt("_DstBlend", (int)BlendMode.OneMinusSrcAlpha);
            m.SetInt("_ZWrite", 0);
            m.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
            m.renderQueue = (int)RenderQueue.Transparent;
            return m;
        }

        public static Material CreateSoftGlowMaterial(Color col, float alpha)
        {
            return CreateTextureTransparentMaterial(SoftRadialGlowTexture(), col, alpha);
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
