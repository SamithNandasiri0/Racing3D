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
        public Material boostPadMaterial;
        public ReflectionProbe trackReflectionProbe;
        public ParticleSystem weatherParticles;

        public GameObject BuildTrack(TrackSpec spec, TrackSpline spline, out List<TrackBottleRef> bottles)
        {
            var root = new GameObject("Track_" + spec.code);
            bottles = new List<TrackBottleRef>();
            var biome = spec.biome;
            var db = NitroAssetDatabase.Instance;
            boostPadMaterial = null;
            trackReflectionProbe = null;
            weatherParticles = null;

            // Real scanned PBR Asphalt (Poly Haven asphalt_04) — readable dark motorsport tarmac with crisp specular relief
            var asphaltSet = db != null ? db.GetPbrSet("asphalt") : null;
            Material asphaltMat = CreatePbrSurface(
                asphaltSet != null && asphaltSet.diffuse != null ? asphaltSet.diffuse : ProceduralTextureLibrary.AsphaltAlbedo(),
                asphaltSet != null && asphaltSet.normalGl != null ? asphaltSet.normalGl : ProceduralTextureLibrary.AsphaltNormal(),
                new Color(0.52f, 0.54f, 0.58f),
                Mathf.Lerp(0.32f, 0.56f, biome.asphaltWetness),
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
            Material concreteMat = CreatePbrSurface(
                asphaltSet != null && asphaltSet.diffuse != null ? asphaltSet.diffuse : null,
                asphaltSet != null && asphaltSet.normalGl != null ? asphaltSet.normalGl : null,
                new Color(0.42f, 0.43f, 0.45f), 0.20f, 0.05f, 0.85f);
            Material rampMat = RealCarAssembler.CreateEmissiveMaterial(new Color(0.96f, 0.62f, 0.12f), new Color(1.0f, 0.58f, 0.10f) * 1.15f);
            Material boostMat = CreatePbrSurface(
                ProceduralTextureLibrary.BoostPadAlbedo(),
                null,
                Color.white, 0.78f, 0.25f, 1.0f);
            boostMat.EnableKeyword("_EMISSION");
            boostMat.SetTexture("_EmissionMap", ProceduralTextureLibrary.BoostPadEmission());
            boostMat.SetColor("_EmissionColor", new Color(0.28f, 0.92f, 1.0f) * 2.1f);
            boostPadMaterial = boostMat;
            Material neonRailMat = RealCarAssembler.CreateEmissiveMaterial(biome.accentNeon, biome.accentNeon * 2.0f);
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

            // 2. Lane markings (outer white edge lines, dashed center divider, starting grid boxes & checkered line)
            var markingsObj = new GameObject("RoadMarkings");
            markingsObj.transform.SetParent(root.transform, false);
            markingsObj.AddComponent<MeshFilter>().sharedMesh = BuildRoadMarkingsMesh(spline);
            var markMat = RealCarAssembler.CreateLitMaterial(new Color(0.94f, 0.95f, 0.96f), 0.25f, 0.0f);
            markingsObj.AddComponent<MeshRenderer>().sharedMaterial = markMat;

            SpawnStartFinishCheckeredLine(root.transform, spline);

            // 2b. Emissive kerb reflector cat's-eyes
            var studsObj = new GameObject("ReflectorStuds");
            studsObj.transform.SetParent(root.transform, false);
            studsObj.AddComponent<MeshFilter>().sharedMesh = BuildReflectorStudsMesh(spline);
            studsObj.AddComponent<MeshRenderer>().sharedMaterial = neonRailMat;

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

            // 4b. 3D Highway Viaduct Box-Girder Deck & Concrete Support Piers (eliminates floating paper-thin roads)
            var viaductGo = new GameObject("HighwayViaduct");
            viaductGo.transform.SetParent(root.transform, false);
            Mesh viaductMesh = BuildHighwayDeckAndPiersMesh(spline, biome.sceneryTheme);
            viaductGo.AddComponent<MeshFilter>().sharedMesh = viaductMesh;
            var vRen = viaductGo.AddComponent<MeshRenderer>();
            vRen.sharedMaterial = concreteMat;
            vRen.shadowCastingMode = ShadowCastingMode.On;
            vRen.receiveShadows = true;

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

            // 5. Real CC0 GLB Streetlamps with ground light pools + LED corner chevron signs
            PlaceRealTracksideProps(root.transform, spline, spec.biome, db);
            SpawnCornerChevrons(root.transform, spline, steelMat);

            // 6. Start/Finish Structural Gantry & Sector Gantries
            int gantryCount = 4;
            for (int i = 0; i < gantryCount; i++)
            {
                float s = (i / (float)gantryCount) * spline.TotalLength;
                SplineFrame f = spline.Evaluate(s);
                bool isStart = i == 0;
                BuildSteelGantry(root.transform, f, isStart, isStart ? rampMat : gantryBarMat, steelMat);
            }

            // 7. Curved Parabolic & Helical Twisted Jump Ramps (smooth WheelCollider entry + glowing chevron strip)
            for (int i = 0; i < spec.ramps.Count; i++)
            {
                var r = spec.ramps[i];
                SplineFrame f = spline.Evaluate(r.distanceS);
                var ramp = new GameObject("Ramp_" + i);
                ramp.transform.SetParent(root.transform, false);
                ramp.transform.position = f.position + f.right * r.lateralOffset;
                ramp.transform.rotation = Quaternion.LookRotation(f.forward, f.up);
                Mesh rampMesh = BuildCurvedRampMesh(r.halfWidth * 2f, r.height, r.length, r.type);
                ramp.AddComponent<MeshFilter>().sharedMesh = rampMesh;
                ramp.AddComponent<MeshRenderer>().sharedMaterial = r.type == RampType.BARREL_ROLL ? rampMat : steelMat;
                ramp.AddComponent<MeshCollider>().sharedMesh = rampMesh;

                // Glowing chevron deck overlay strip for instant high-speed readability
                var strip = new GameObject("RampStrip_" + i);
                strip.transform.SetParent(ramp.transform, false);
                strip.transform.localPosition = Vector3.up * 0.04f;
                Mesh stripMesh = BuildCurvedRampMesh(r.halfWidth * 0.72f, r.height, r.length * 0.96f, r.type, true);
                strip.AddComponent<MeshFilter>().sharedMesh = stripMesh;
                var smr = strip.AddComponent<MeshRenderer>();
                smr.sharedMaterial = r.type == RampType.BARREL_ROLL ? rampMat : boostMat;
                smr.shadowCastingMode = ShadowCastingMode.Off;
            }

            // 8. Scrolling Holo-Chevron Boost Pads with twin neon side rails
            for (int i = 0; i < spec.boostPads.Count; i++)
            {
                var bp = spec.boostPads[i];
                SplineFrame f = spline.Evaluate(bp.distanceS);
                float pw = Mathf.Min(bp.width, 3.8f);
                float pl = bp.length * 0.88f;
                var padRoot = new GameObject("BoostPad_" + i);
                padRoot.transform.SetParent(root.transform, false);
                padRoot.transform.position = f.position + f.right * bp.lateralOffset + f.up * 0.068f;
                padRoot.transform.rotation = Quaternion.LookRotation(f.forward, f.up);

                var deck = GameObject.CreatePrimitive(PrimitiveType.Quad);
                DestroyImmediateSafe(deck.GetComponent<Collider>());
                deck.transform.SetParent(padRoot.transform, false);
                deck.transform.localRotation = Quaternion.Euler(90f, 0f, 0f);
                deck.transform.localScale = new Vector3(pw, pl, 1f);
                var dmr = deck.GetComponent<Renderer>();
                dmr.sharedMaterial = boostMat;
                dmr.shadowCastingMode = ShadowCastingMode.Off;

                for (int side = -1; side <= 1; side += 2)
                {
                    var rail = GameObject.CreatePrimitive(PrimitiveType.Cube);
                    DestroyImmediateSafe(rail.GetComponent<Collider>());
                    rail.transform.SetParent(padRoot.transform, false);
                    rail.transform.localPosition = new Vector3(side * (pw * 0.52f), 0.045f, 0f);
                    rail.transform.localScale = new Vector3(0.11f, 0.09f, pl);
                    rail.GetComponent<Renderer>().sharedMaterial = neonRailMat;
                }
            }

            // 9. Multi-part Energy Nitro Canisters (metallic caps + glowing plasma core + soft ground halo)
            Material haloMat = CreateAdditivePoolMaterial(biome.accentNeon, 0.42f);
            Material goldHaloMat = CreateAdditivePoolMaterial(NitroPalette.GoldStar, 0.52f);
            for (int i = 0; i < spec.nitroBottles.Count; i++)
            {
                var b = spec.nitroBottles[i];
                SplineFrame f = spline.Evaluate(b.distanceS);
                var obj = new GameObject("NitroBottle_" + b.id);
                obj.transform.SetParent(root.transform, false);
                obj.transform.position = f.position + f.right * b.lateralOffset + f.up * 1.15f;

                var core = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
                DestroyImmediateSafe(core.GetComponent<Collider>());
                core.transform.SetParent(obj.transform, false);
                core.transform.localScale = new Vector3(0.46f, 0.58f, 0.46f);
                core.GetComponent<Renderer>().sharedMaterial = b.isGold ? goldMat : boostMat;

                for (int end = -1; end <= 1; end += 2)
                {
                    var cap = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
                    DestroyImmediateSafe(cap.GetComponent<Collider>());
                    cap.transform.SetParent(obj.transform, false);
                    cap.transform.localPosition = new Vector3(0f, end * 0.62f, 0f);
                    cap.transform.localScale = new Vector3(0.56f, 0.11f, 0.56f);
                    cap.GetComponent<Renderer>().sharedMaterial = steelMat;
                }

                var halo = GameObject.CreatePrimitive(PrimitiveType.Quad);
                DestroyImmediateSafe(halo.GetComponent<Collider>());
                halo.transform.SetParent(obj.transform, false);
                halo.transform.localPosition = new Vector3(0f, -1.08f, 0f);
                halo.transform.localRotation = Quaternion.Euler(90f, 0f, 0f);
                halo.transform.localScale = new Vector3(2.8f, 2.8f, 1f);
                var hmr = halo.GetComponent<Renderer>();
                hmr.sharedMaterial = b.isGold ? goldHaloMat : haloMat;
                hmr.shadowCastingMode = ShadowCastingMode.Off;

                bottles.Add(new TrackBottleRef
                {
                    id = b.id, distanceS = b.distanceS, lateralOffset = b.lateralOffset, isGold = b.isGold, obj = obj, active = true
                });
            }

            // 10. Real 20k-tri CC0 GLB Biome Landmarks (Skyscrapers, Red Suspension Bridge, Dealership, Palms, Cliffs, Spires)
            PlaceRealBiomeLandmarks(root.transform, spline, spec.biome, db);

            // 11. Real 2K Poly Haven HDRI Skybox & Ambient Lighting
            ApplyBiomeEnvironment(spec.biome);

            // 12. Track-baked ReflectionProbe for grounded HDR clearcoat car reflections
            var probeGo = new GameObject("TrackReflectionProbe");
            probeGo.transform.SetParent(root.transform, false);
            SplineFrame fp = spline.Evaluate(18f);
            probeGo.transform.position = fp.position + Vector3.up * 3.2f;
            var probe = probeGo.AddComponent<ReflectionProbe>();
            probe.mode = ReflectionProbeMode.Realtime;
            probe.refreshMode = ReflectionProbeRefreshMode.ViaScripting;
            probe.timeSlicingMode = ReflectionProbeTimeSlicingMode.NoTimeSlicing;
            probe.resolution = 128;
            probe.hdr = true;
            probe.size = new Vector3(2600f, 500f, 2600f);
            probe.RenderProbe();
            trackReflectionProbe = probe;

            // 13. Biome Weather Particle Emitter (Tokyo rain, Alpine snow, Iceland embers, golden dust motes)
            weatherParticles = SpawnBiomeWeather(root.transform, spec);

            return root;
        }

        private static void PlaceRealTracksideProps(Transform parent, TrackSpline spline, BiomeVisuals biome, NitroAssetDatabase db)
        {
            if (db == null) return;
            GameObject lampPrefab = db.GetEnvPrefab("lamp");

            if (lampPrefab != null)
            {
                Material poolMat = CreateAdditivePoolMaterial(biome.sunColor, 0.22f);
                int lampCount = 24;
                for (int i = 0; i < lampCount; i++)
                {
                    float s = (i / (float)lampCount) * spline.TotalLength;
                    SplineFrame f = spline.Evaluate(s);
                    float side = (i % 2 == 0) ? -1f : 1f;
                    var pos = f.position + f.right * (side * (f.halfWidth + 3.6f));
                    SpawnScaledEnv(lampPrefab, parent, pos, Quaternion.LookRotation(f.forward, Vector3.up), 9.2f, false);

                    // Ground light-pool decal aligned to road banking under each streetlamp
                    var pool = GameObject.CreatePrimitive(PrimitiveType.Quad);
                    DestroyImmediateSafe(pool.GetComponent<Collider>());
                    pool.name = "LampPool_" + i;
                    pool.transform.SetParent(parent, false);
                    pool.transform.position = f.position + f.right * (side * (f.halfWidth - 2.6f)) + f.up * 0.068f;
                    pool.transform.rotation = Quaternion.LookRotation(f.forward, f.up) * Quaternion.Euler(90f, 0f, 0f);
                    pool.transform.localScale = new Vector3(7.5f, 7.5f, 1f);
                    var pmr = pool.GetComponent<Renderer>();
                    pmr.sharedMaterial = poolMat;
                    pmr.shadowCastingMode = ShadowCastingMode.Off;
                }
            }
        }

        private static Material CreateAdditivePoolMaterial(Color color, float alpha)
        {
            Shader unlit = Shader.Find("Universal Render Pipeline/Unlit");
            if (unlit == null) unlit = Shader.Find("Unlit/Transparent");
            var mat = new Material(unlit);
            mat.SetTexture("_BaseMap", ProceduralTextureLibrary.SoftLightPoolTexture());
            mat.SetColor("_BaseColor", new Color(color.r, color.g, color.b, alpha));
            mat.SetFloat("_Surface", 1f);
            mat.renderQueue = 2993;
            mat.SetInt("_SrcBlend", (int)BlendMode.SrcAlpha);
            mat.SetInt("_DstBlend", (int)BlendMode.One);
            mat.SetInt("_ZWrite", 0);
            mat.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
            return mat;
        }

        private static void SpawnStartFinishCheckeredLine(Transform parent, TrackSpline spline)
        {
            SplineFrame f0 = spline.Evaluate(0f);
            var quad = GameObject.CreatePrimitive(PrimitiveType.Quad);
            DestroyImmediateSafe(quad.GetComponent<Collider>());
            quad.name = "StartFinishCheckeredLine";
            quad.transform.SetParent(parent, false);
            quad.transform.position = f0.position + f0.up * 0.072f;
            quad.transform.rotation = Quaternion.LookRotation(f0.forward, f0.up) * Quaternion.Euler(90f, 0f, 0f);
            quad.transform.localScale = new Vector3(f0.halfWidth * 1.94f, 3.2f, 1f);
            var mat = RealCarAssembler.CreateLitMaterial(Color.white, 0.25f, 0.0f);
            mat.SetTexture("_BaseMap", ProceduralTextureLibrary.CheckeredGridTexture());
            var mr = quad.GetComponent<Renderer>();
            mr.sharedMaterial = mat;
            mr.shadowCastingMode = ShadowCastingMode.Off;
        }

        private static void SpawnCornerChevrons(Transform parent, TrackSpline spline, Material steelMat)
        {
            Shader unlit = Shader.Find("Universal Render Pipeline/Unlit");
            if (unlit == null) unlit = Shader.Find("Unlit/Texture");
            var signMat = new Material(unlit);
            signMat.SetTexture("_BaseMap", ProceduralTextureLibrary.CornerChevronSignTexture());
            signMat.SetColor("_BaseColor", Color.white);

            float lastPlaced = -100f;
            for (float s = 0f; s < spline.TotalLength; s += 8f)
            {
                if (s - lastPlaced < 24f) continue;
                float curv = spline.EvaluateCurvature(s, 12f);
                if (Mathf.Abs(curv) < 0.0065f) continue;

                lastPlaced = s;
                SplineFrame f = spline.Evaluate(s);
                float outerSide = curv > 0f ? -1f : 1f;
                Vector3 basePos = f.position + f.right * (outerSide * (f.halfWidth + 2.35f));

                var sign = new GameObject("ChevronSign");
                sign.transform.SetParent(parent, false);
                sign.transform.position = basePos;
                sign.transform.rotation = Quaternion.LookRotation(f.forward, Vector3.up);

                var board = GameObject.CreatePrimitive(PrimitiveType.Quad);
                DestroyImmediateSafe(board.GetComponent<Collider>());
                board.transform.SetParent(sign.transform, false);
                board.transform.localPosition = new Vector3(0f, 1.55f, 0f);
                board.transform.localScale = new Vector3(curv > 0f ? 2.1f : -2.1f, 1.05f, 1f);
                var bmr = board.GetComponent<Renderer>();
                bmr.sharedMaterial = signMat;
                bmr.shadowCastingMode = ShadowCastingMode.Off;

                for (int p = -1; p <= 1; p += 2)
                {
                    var post = GameObject.CreatePrimitive(PrimitiveType.Cube);
                    DestroyImmediateSafe(post.GetComponent<Collider>());
                    post.transform.SetParent(sign.transform, false);
                    post.transform.localPosition = new Vector3(p * 0.65f, 0.72f, 0.06f);
                    post.transform.localScale = new Vector3(0.09f, 1.44f, 0.09f);
                    post.GetComponent<Renderer>().sharedMaterial = steelMat;
                }
            }
        }

        private static ParticleSystem SpawnBiomeWeather(Transform parent, TrackSpec spec)
        {
            var go = new GameObject("BiomeWeather");
            go.transform.SetParent(parent, false);
            var ps = go.AddComponent<ParticleSystem>();
            var main = ps.main;
            main.loop = true;
            main.simulationSpace = ParticleSystemSimulationSpace.World;
            main.maxParticles = 320;

            var em = ps.emission;
            var shape = ps.shape;
            shape.shapeType = ParticleSystemShapeType.Box;
            shape.scale = new Vector3(48f, 22f, 48f);
            var ren = ps.GetComponent<ParticleSystemRenderer>();
            Shader unlit = Shader.Find("Universal Render Pipeline/Unlit");
            if (unlit == null) unlit = Shader.Find("Unlit/Color");
            var mat = new Material(unlit);

            switch (spec.id)
            {
                case TrackId.TOKYO_NEON:
                    main.startLifetime = 0.75f;
                    main.startSpeed = 24f;
                    main.startSize = 0.055f;
                    main.gravityModifier = 0f;
                    main.startColor = new Color(0.68f, 0.86f, 1.0f, 0.42f);
                    em.rateOverTime = 240f;
                    go.transform.localRotation = Quaternion.Euler(90f, 0f, 0f);
                    ren.renderMode = ParticleSystemRenderMode.Stretch;
                    ren.lengthScale = 6.5f;
                    mat.SetColor("_BaseColor", new Color(0.72f, 0.88f, 1.0f, 0.45f));
                    break;
                case TrackId.ALPINE_SUMMIT:
                    main.startLifetime = 3.2f;
                    main.startSpeed = 2.4f;
                    main.startSize = 0.14f;
                    main.gravityModifier = 0.12f;
                    main.startColor = new Color(0.92f, 0.96f, 1.0f, 0.65f);
                    em.rateOverTime = 130f;
                    go.transform.localRotation = Quaternion.Euler(90f, 0f, 0f);
                    mat.SetColor("_BaseColor", new Color(0.94f, 0.97f, 1.0f, 0.65f));
                    break;
                case TrackId.ICELAND_VOLCANO:
                    main.startLifetime = 2.2f;
                    main.startSpeed = 3.2f;
                    main.startSize = 0.11f;
                    main.gravityModifier = -0.18f;
                    main.startColor = new Color(1.0f, 0.46f, 0.12f, 0.85f);
                    em.rateOverTime = 90f;
                    go.transform.localRotation = Quaternion.Euler(-90f, 0f, 0f);
                    mat.SetColor("_BaseColor", new Color(1.0f, 0.55f, 0.16f, 0.85f));
                    break;
                default:
                    main.startLifetime = 2.8f;
                    main.startSpeed = 1.4f;
                    main.startSize = 0.09f;
                    main.gravityModifier = 0.02f;
                    main.startColor = new Color(1.0f, 0.90f, 0.68f, 0.28f);
                    em.rateOverTime = 55f;
                    mat.SetColor("_BaseColor", new Color(1.0f, 0.90f, 0.68f, 0.30f));
                    break;
            }
            mat.SetFloat("_Surface", 1f);
            mat.SetInt("_SrcBlend", (int)BlendMode.SrcAlpha);
            mat.SetInt("_DstBlend", (int)BlendMode.One);
            mat.SetInt("_ZWrite", 0);
            mat.renderQueue = 3020;
            mat.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
            ren.sharedMaterial = mat;
            return ps;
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
                RenderSettings.ambientIntensity = 0.96f;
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
                    lights[i].intensity = 1.65f;
                    lights[i].shadowBias = 0.08f;
                    lights[i].shadowNormalBias = 0.85f;
                    lights[i].transform.rotation = Quaternion.Euler(26f, 44f, 0f);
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
            mesh.RecalculateTangents();
            mesh.RecalculateBounds();
            return mesh;
        }

        public static Mesh BuildHighwayDeckAndPiersMesh(TrackSpline spline, SceneryTheme theme)
        {
            int n = spline.SampleCount;
            var verts = new List<Vector3>();
            var uvs = new List<Vector2>();
            var tris = new List<int>();
            const float apronDepth = 1.45f;
            float dist = 0f;

            // Continuous sloped concrete box-girder skirt + underside soffit along the full loop
            for (int i = 0; i < n; i++)
            {
                SplineFrame a = spline.GetSample(i);
                SplineFrame b = spline.GetSample(i + 1);
                float segLen = Vector3.Distance(a.position, b.position);
                float v0 = dist / 12f;
                dist += segLen;
                float v1 = dist / 12f;

                Vector3 aL = a.position - a.right * (a.halfWidth + 1.05f) + a.up * 0.12f;
                Vector3 aR = a.position + a.right * (a.halfWidth + 1.05f) + a.up * 0.12f;
                Vector3 aBL = a.position - a.right * (a.halfWidth + 0.35f) - Vector3.up * apronDepth;
                Vector3 aBR = a.position + a.right * (a.halfWidth + 0.35f) - Vector3.up * apronDepth;

                Vector3 bL = b.position - b.right * (b.halfWidth + 1.05f) + b.up * 0.12f;
                Vector3 bR = b.position + b.right * (b.halfWidth + 1.05f) + b.up * 0.12f;
                Vector3 bBL = b.position - b.right * (b.halfWidth + 0.35f) - Vector3.up * apronDepth;
                Vector3 bBR = b.position + b.right * (b.halfWidth + 0.35f) - Vector3.up * apronDepth;

                AddQuad(verts, uvs, tris, aL, bL, aBL, bBL, v0, v1);
                AddQuad(verts, uvs, tris, bR, aR, bBR, aBR, v1, v0);
                AddQuad(verts, uvs, tris, aBL, bBL, aBR, bBR, v0, v1);
            }

            // Twin tapered concrete support piers down to terrain every 5 samples
            float hillAmp = theme == SceneryTheme.ALPINE_PEAKS ? 65f
                : theme == SceneryTheme.NEVADA_MESA ? 44f
                : theme == SceneryTheme.ICELAND_LAVA ? 36f
                : 18f;
            for (int i = 0; i < n; i += 5)
            {
                SplineFrame f = spline.GetSample(i);
                float estTerrain = (Mathf.PerlinNoise(f.position.x * 0.0045f + 13.7f, f.position.z * 0.0045f + 41.2f) - 0.72f) * hillAmp - 4.0f;
                float topY = f.position.y - apronDepth;
                float botY = Mathf.Min(estTerrain - 3.5f, topY - 4.5f);
                if (topY - botY < 1.5f) continue;

                for (int side = -1; side <= 1; side += 2)
                {
                    Vector3 pCenter = f.position + f.right * (side * f.halfWidth * 0.62f);
                    Vector3 pTop = new Vector3(pCenter.x, topY + 0.15f, pCenter.z);
                    Vector3 pBot = new Vector3(pCenter.x, botY, pCenter.z);
                    AddPillarBox(verts, uvs, tris, pTop, pBot, f.right, f.forward, 1.05f, 1.35f);
                }
            }

            var mesh = new Mesh { name = "HighwayViaduct" };
            if (verts.Count > 65535) mesh.indexFormat = IndexFormat.UInt32;
            mesh.SetVertices(verts);
            mesh.SetUVs(0, uvs);
            mesh.SetTriangles(tris, 0);
            mesh.RecalculateNormals();
            mesh.RecalculateTangents();
            mesh.RecalculateBounds();
            return mesh;
        }

        private static void AddQuad(List<Vector3> verts, List<Vector2> uvs, List<int> tris,
            Vector3 p0, Vector3 p1, Vector3 p2, Vector3 p3, float v0, float v1)
        {
            int idx = verts.Count;
            verts.Add(p0); verts.Add(p1); verts.Add(p2); verts.Add(p3);
            uvs.Add(new Vector2(0f, v0)); uvs.Add(new Vector2(0f, v1));
            uvs.Add(new Vector2(1f, v0)); uvs.Add(new Vector2(1f, v1));
            tris.Add(idx); tris.Add(idx + 1); tris.Add(idx + 2);
            tris.Add(idx + 2); tris.Add(idx + 1); tris.Add(idx + 3);
        }

        private static void AddPillarBox(List<Vector3> verts, List<Vector2> uvs, List<int> tris,
            Vector3 top, Vector3 bot, Vector3 right, Vector3 fwd, float halfTop, float halfBot)
        {
            Vector3 r = new Vector3(right.x, 0f, right.z).normalized;
            Vector3 f = new Vector3(fwd.x, 0f, fwd.z).normalized;
            Vector3[] t =
            {
                top - r * halfTop - f * halfTop,
                top + r * halfTop - f * halfTop,
                top + r * halfTop + f * halfTop,
                top - r * halfTop + f * halfTop
            };
            Vector3[] b =
            {
                bot - r * halfBot - f * halfBot,
                bot + r * halfBot - f * halfBot,
                bot + r * halfBot + f * halfBot,
                bot - r * halfBot + f * halfBot
            };
            for (int k = 0; k < 4; k++)
            {
                int kn = (k + 1) & 3;
                AddQuad(verts, uvs, tris, t[k], t[kn], b[k], b[kn], 0f, 1f);
            }
        }

        public static Mesh BuildRoadMesh(TrackSpline spline)
        {
            const int cols = 5;
            float[] uFactors = { -1f, -0.5f, 0f, 0.5f, 1f };
            int n = spline.SampleCount;
            var verts = new Vector3[(n + 1) * cols];
            var norms = new Vector3[(n + 1) * cols];
            var uvs = new Vector2[(n + 1) * cols];
            var tris = new int[n * (cols - 1) * 6];
            float dist = 0f;

            for (int i = 0; i <= n; i++)
            {
                SplineFrame f = spline.GetSample(i);
                if (i > 0) dist += Vector3.Distance(spline.GetSample(i - 1).position, f.position);
                float v = dist / 16f;
                for (int c = 0; c < cols; c++)
                {
                    float uf = uFactors[c];
                    float crown = 0.035f * (1f - uf * uf);
                    int vi = i * cols + c;
                    verts[vi] = f.position + f.right * (uf * f.halfWidth) + f.up * crown;
                    norms[vi] = f.up;
                    uvs[vi] = new Vector2((uf * 0.5f + 0.5f) * 2f, v);
                }
            }

            int ti = 0;
            for (int i = 0; i < n; i++)
            {
                for (int c = 0; c < cols - 1; c++)
                {
                    int a = i * cols + c;
                    int b = a + 1;
                    int cc = a + cols;
                    int d = cc + 1;
                    tris[ti++] = a; tris[ti++] = cc; tris[ti++] = b;
                    tris[ti++] = b; tris[ti++] = cc; tris[ti++] = d;
                }
            }

            var mesh = new Mesh { name = "RoadRibbon" };
            mesh.vertices = verts;
            mesh.normals = norms;
            mesh.uv = uvs;
            mesh.triangles = tris;
            mesh.RecalculateNormals();
            mesh.RecalculateTangents();
            mesh.RecalculateBounds();
            return mesh;
        }

        private static Mesh BuildRoadMarkingsMesh(TrackSpline spline)
        {
            int n = spline.SampleCount;
            var verts = new List<Vector3>();
            var norms = new List<Vector3>();
            var tris = new List<int>();

            for (int i = 0; i < n; i++)
            {
                SplineFrame a = spline.GetSample(i);
                SplineFrame b = spline.GetSample(i + 1);

                // Solid white outer edge lines on both shoulders
                for (int side = -1; side <= 1; side += 2)
                {
                    float offA = side * (a.halfWidth - 0.55f);
                    float offB = side * (b.halfWidth - 0.55f);
                    const float ehw = 0.11f;
                    AddFlatStrip(verts, norms, tris,
                        a.position + a.right * (offA - ehw) + a.up * 0.062f,
                        a.position + a.right * (offA + ehw) + a.up * 0.062f,
                        b.position + b.right * (offB - ehw) + b.up * 0.062f,
                        b.position + b.right * (offB + ehw) + b.up * 0.062f, a.up, b.up);
                }

                // Crisp dashed highway center divider
                if (i % 3 != 2)
                {
                    const float hw = 0.14f;
                    AddFlatStrip(verts, norms, tris,
                        a.position - a.right * hw + a.up * 0.068f,
                        a.position + a.right * hw + a.up * 0.068f,
                        b.position - b.right * hw + b.up * 0.068f,
                        b.position + b.right * hw + b.up * 0.068f, a.up, b.up);
                }
            }

            // 6 starting grid painted boxes behind start line
            for (int g = 0; g < 6; g++)
            {
                float gs = -5.5f - g * 6.5f;
                float lat = (g % 2 == 0) ? -2.8f : 2.8f;
                SplineFrame fg = spline.Evaluate(gs);
                SplineFrame fgFront = spline.Evaluate(gs + 1.4f);
                Vector3 c0 = fg.position + fg.right * (lat - 1.15f) + fg.up * 0.065f;
                Vector3 c1 = fg.position + fg.right * (lat + 1.15f) + fg.up * 0.065f;
                Vector3 c2 = fgFront.position + fgFront.right * (lat - 1.15f) + fgFront.up * 0.065f;
                Vector3 c3 = fgFront.position + fgFront.right * (lat + 1.15f) + fgFront.up * 0.065f;
                // Front stop bar
                AddFlatStrip(verts, norms, tris, c2 - fgFront.forward * 0.25f, c3 - fgFront.forward * 0.25f, c2, c3, fgFront.up, fgFront.up);
                // Left/Right side brackets
                AddFlatStrip(verts, norms, tris, c0, c0 + fg.right * 0.16f, c2, c2 + fgFront.right * 0.16f, fg.up, fgFront.up);
                AddFlatStrip(verts, norms, tris, c1 - fg.right * 0.16f, c1, c3 - fgFront.right * 0.16f, c3, fg.up, fgFront.up);
            }

            var mesh = new Mesh { name = "RoadMarkings" };
            mesh.SetVertices(verts);
            mesh.SetNormals(norms);
            mesh.SetTriangles(tris, 0);
            mesh.RecalculateBounds();
            return mesh;
        }

        private static void AddFlatStrip(List<Vector3> verts, List<Vector3> norms, List<int> tris,
            Vector3 p0, Vector3 p1, Vector3 p2, Vector3 p3, Vector3 na, Vector3 nb)
        {
            int idx = verts.Count;
            verts.Add(p0); verts.Add(p1); verts.Add(p2); verts.Add(p3);
            norms.Add(na); norms.Add(na); norms.Add(nb); norms.Add(nb);
            tris.Add(idx); tris.Add(idx + 2); tris.Add(idx + 1);
            tris.Add(idx + 1); tris.Add(idx + 2); tris.Add(idx + 3);
        }

        private static Mesh BuildReflectorStudsMesh(TrackSpline spline)
        {
            int n = spline.SampleCount;
            var verts = new List<Vector3>();
            var norms = new List<Vector3>();
            var tris = new List<int>();
            for (int i = 0; i < n; i += 3)
            {
                SplineFrame f = spline.GetSample(i);
                for (int side = -1; side <= 1; side += 2)
                {
                    Vector3 center = f.position + f.right * (side * (f.halfWidth + 0.08f)) + f.up * 0.10f;
                    AddFlatStrip(verts, norms, tris,
                        center - f.right * 0.09f - f.forward * 0.16f,
                        center + f.right * 0.09f - f.forward * 0.16f,
                        center - f.right * 0.09f + f.forward * 0.16f,
                        center + f.right * 0.09f + f.forward * 0.16f, f.up, f.up);
                }
            }
            var mesh = new Mesh { name = "ReflectorStuds" };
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
            mesh.RecalculateTangents();
            mesh.RecalculateBounds();
            return mesh;
        }

        private static Mesh BuildGuardrailMesh(TrackSpline spline, float side, float height)
        {
            int n = spline.SampleCount;
            var verts = new List<Vector3>((n + 1) * 2 + n * 4);
            var norms = new List<Vector3>((n + 1) * 2 + n * 4);
            var uvs = new List<Vector2>((n + 1) * 2 + n * 4);
            var tris = new List<int>(n * 6 + n * 6);
            float dist = 0f;

            for (int i = 0; i <= n; i++)
            {
                SplineFrame f = spline.GetSample(i);
                if (i > 0) dist += Vector3.Distance(spline.GetSample(i - 1).position, f.position);
                Vector3 basePt = f.position + f.right * (side * (f.halfWidth + 1.0f));
                verts.Add(basePt + f.up * 0.05f);
                verts.Add(basePt + f.up * height);
                Vector3 norm = (-f.right * side).normalized;
                norms.Add(norm);
                norms.Add(norm);
                float u = dist / 4f;
                uvs.Add(new Vector2(u, 0f));
                uvs.Add(new Vector2(u, 1f));
            }

            for (int i = 0; i < n; i++)
            {
                int a = i * 2; int b = a + 1; int c = a + 2; int d = a + 3;
                if (side > 0)
                {
                    tris.Add(a); tris.Add(c); tris.Add(b);
                    tris.Add(b); tris.Add(c); tris.Add(d);
                }
                else
                {
                    tris.Add(a); tris.Add(b); tris.Add(c);
                    tris.Add(b); tris.Add(d); tris.Add(c);
                }
            }

            // Steel I-beam guardrail posts every 2 samples for realistic industrial silhouette
            for (int i = 0; i < n; i += 2)
            {
                SplineFrame f = spline.GetSample(i);
                Vector3 postBase = f.position + f.right * (side * (f.halfWidth + 1.06f));
                Vector3 norm = (-f.right * side).normalized;
                int pi = verts.Count;
                verts.Add(postBase - f.forward * 0.07f);
                verts.Add(postBase + f.forward * 0.07f);
                verts.Add(postBase - f.forward * 0.07f + f.up * (height + 0.08f));
                verts.Add(postBase + f.forward * 0.07f + f.up * (height + 0.08f));
                for (int k = 0; k < 4; k++) { norms.Add(norm); uvs.Add(new Vector2(0.5f, k < 2 ? 0f : 1f)); }
                tris.Add(pi); tris.Add(pi + 2); tris.Add(pi + 1);
                tris.Add(pi + 1); tris.Add(pi + 2); tris.Add(pi + 3);
            }

            var mesh = new Mesh { name = "Guardrail" };
            mesh.SetVertices(verts);
            mesh.SetNormals(norms);
            mesh.SetUVs(0, uvs);
            mesh.SetTriangles(tris, 0);
            mesh.RecalculateTangents();
            mesh.RecalculateBounds();
            return mesh;
        }

        public static Mesh BuildCurvedRampMesh(float width, float height, float length, RampType type, bool deckOnly = false)
        {
            const int lenSegs = 10;
            const int widSegs = 5;
            float hw = width * 0.5f;
            float hl = length * 0.5f;

            var verts = new List<Vector3>();
            var uvs = new List<Vector2>();
            var tris = new List<int>();

            // Parabolic smooth-entry deck (helical lateral twist on BARREL_ROLL ramps)
            for (int iz = 0; iz <= lenSegs; iz++)
            {
                float t = iz / (float)lenSegs;
                float z = Mathf.Lerp(-hl, hl, t);
                for (int ix = 0; ix <= widSegs; ix++)
                {
                    float u = ix / (float)widSegs;
                    float x = Mathf.Lerp(-hw, hw, u);
                    float y = type == RampType.BARREL_ROLL
                        ? Mathf.Lerp(height * Mathf.Pow(t, 1.35f), height * 0.25f * Mathf.Pow(t, 1.85f), u)
                        : height * Mathf.Pow(t, 1.45f);
                    verts.Add(new Vector3(x, y, z));
                    uvs.Add(new Vector2(u, t));
                }
            }

            int stride = widSegs + 1;
            for (int iz = 0; iz < lenSegs; iz++)
            {
                for (int ix = 0; ix < widSegs; ix++)
                {
                    int a = iz * stride + ix;
                    int b = a + 1;
                    int c = a + stride;
                    int d = c + 1;
                    tris.Add(a); tris.Add(c); tris.Add(b);
                    tris.Add(b); tris.Add(c); tris.Add(d);
                }
            }

            if (!deckOnly)
            {
                // Solid left/right side walls and rear vertical drop panel
                for (int side = 0; side <= 1; side++)
                {
                    int ix = side == 0 ? 0 : widSegs;
                    float x = side == 0 ? -hw : hw;
                    for (int iz = 0; iz < lenSegs; iz++)
                    {
                        float t0 = iz / (float)lenSegs;
                        float t1 = (iz + 1) / (float)lenSegs;
                        Vector3 p0 = verts[iz * stride + ix];
                        Vector3 p1 = verts[(iz + 1) * stride + ix];
                        Vector3 b0 = new Vector3(x, 0f, Mathf.Lerp(-hl, hl, t0));
                        Vector3 b1 = new Vector3(x, 0f, Mathf.Lerp(-hl, hl, t1));
                        int si = verts.Count;
                        verts.Add(p0); verts.Add(p1); verts.Add(b0); verts.Add(b1);
                        uvs.Add(new Vector2(t0, 1f)); uvs.Add(new Vector2(t1, 1f));
                        uvs.Add(new Vector2(t0, 0f)); uvs.Add(new Vector2(t1, 0f));
                        if (side == 0)
                        {
                            tris.Add(si); tris.Add(si + 2); tris.Add(si + 1);
                            tris.Add(si + 1); tris.Add(si + 2); tris.Add(si + 3);
                        }
                        else
                        {
                            tris.Add(si); tris.Add(si + 1); tris.Add(si + 2);
                            tris.Add(si + 2); tris.Add(si + 1); tris.Add(si + 3);
                        }
                    }
                }
                int backRow = lenSegs * stride;
                for (int ix = 0; ix < widSegs; ix++)
                {
                    Vector3 top0 = verts[backRow + ix];
                    Vector3 top1 = verts[backRow + ix + 1];
                    Vector3 bot0 = new Vector3(top0.x, 0f, hl);
                    Vector3 bot1 = new Vector3(top1.x, 0f, hl);
                    AddQuad(verts, uvs, tris, top0, bot0, top1, bot1, 0f, 1f);
                }
            }

            var mesh = new Mesh { name = type == RampType.BARREL_ROLL ? "BarrelRollRamp" : "ParabolicJumpRamp" };
            mesh.SetVertices(verts);
            mesh.SetUVs(0, uvs);
            mesh.SetTriangles(tris, 0);
            mesh.RecalculateNormals();
            mesh.RecalculateTangents();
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
