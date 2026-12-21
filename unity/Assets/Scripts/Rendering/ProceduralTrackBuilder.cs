using System.Collections.Generic;
using NitroApex.Core;
using UnityEngine;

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

    public class ProceduralTrackBuilder : MonoBehaviour
    {
        public GameObject BuildTrack(TrackSpec spec, TrackSpline spline, out List<TrackBottleRef> bottles)
        {
            var root = new GameObject("Track_" + spec.code);
            bottles = new List<TrackBottleRef>();
            var biome = spec.biome;

            // Realistic PBR asphalt road with painted white dashed lane lines, puddles & normal grit
            Material asphaltMat = CreatePbrSurface(
                ProceduralTextureLibrary.AsphaltAlbedo(),
                ProceduralTextureLibrary.AsphaltNormal(),
                ProceduralTextureLibrary.AsphaltMetallicSmoothness(),
                Color.Lerp(Color.white, biome.asphaltTint * 4.5f, 0.25f),
                Mathf.Lerp(0.45f, 0.92f, biome.asphaltWetness),
                0.08f,
                1.0f);

            // Weathered red/white FIA racing kerbs
            Material kerbMat = CreatePbrSurface(
                ProceduralTextureLibrary.KerbAlbedo(),
                ProceduralTextureLibrary.KerbNormal(),
                null, Color.white, 0.28f, 0.04f, 1.0f);

            // Corrugated galvanized steel Armco guardrails
            Material guardrailMat = CreatePbrSurface(
                ProceduralTextureLibrary.GuardrailAlbedo(),
                ProceduralTextureLibrary.GuardrailNormal(),
                null, new Color(0.86f, 0.88f, 0.92f), 0.62f, 0.82f, 1.0f);

            Material steelMat = ProceduralSupercarBuilder.CreateLitMaterial(new Color(0.14f, 0.16f, 0.19f), 0.56f, 0.78f);
            Material lampGlowMat = ProceduralSupercarBuilder.CreateEmissiveMaterial(new Color(1.0f, 0.92f, 0.78f), new Color(1.0f, 0.88f, 0.68f) * 2.6f);
            Material gantryBarMat = ProceduralSupercarBuilder.CreateEmissiveMaterial(new Color(0.88f, 0.94f, 1.0f), new Color(0.82f, 0.92f, 1.0f) * 1.9f);
            Material rampMat = ProceduralSupercarBuilder.CreateEmissiveMaterial(new Color(0.95f, 0.62f, 0.10f), new Color(1.0f, 0.58f, 0.08f) * 1.15f);
            Material boostMat = ProceduralSupercarBuilder.CreateEmissiveMaterial(new Color(0.08f, 0.34f, 0.56f), new Color(0.08f, 0.45f, 0.72f) * 0.45f);
            Material goldMat = ProceduralSupercarBuilder.CreateEmissiveMaterial(NitroPalette.GoldStar, NitroPalette.GoldStar * 2.0f);
            Material groundMat = ProceduralSupercarBuilder.CreateLitMaterial(Color.Lerp(biome.fogColor, new Color(0.02f, 0.025f, 0.035f), 0.65f), 0.18f, 0.05f);

            // Road surface ribbon mesh
            var roadObj = new GameObject("RoadSurface");
            roadObj.transform.SetParent(root.transform, false);
            roadObj.AddComponent<MeshFilter>().sharedMesh = BuildRoadMesh(spline);
            var roadRen = roadObj.AddComponent<MeshRenderer>();
            roadRen.sharedMaterial = asphaltMat;
            roadRen.receiveShadows = true;

            // Left/Right weathered red/white FIA kerb strips + metallic Armco guardrails
            for (int side = -1; side <= 1; side += 2)
            {
                var kerb = new GameObject(side < 0 ? "FiaKerbLeft" : "FiaKerbRight");
                kerb.transform.SetParent(root.transform, false);
                kerb.AddComponent<MeshFilter>().sharedMesh = BuildKerbStripMesh(spline, side);
                kerb.AddComponent<MeshRenderer>().sharedMaterial = kerbMat;

                var rail = new GameObject(side < 0 ? "GuardrailLeft" : "GuardrailRight");
                rail.transform.SetParent(root.transform, false);
                rail.AddComponent<MeshFilter>().sharedMesh = BuildGuardrailMesh(spline, side);
                rail.AddComponent<MeshRenderer>().sharedMaterial = guardrailMat;
            }

            // Expansive textured ground basin underneath circuit
            var ground = GameObject.CreatePrimitive(PrimitiveType.Plane);
            DestroyImmediateSafe(ground.GetComponent<Collider>());
            ground.name = "BiomeFloor";
            ground.transform.SetParent(root.transform, false);
            ground.transform.localPosition = new Vector3(0f, -12f, 0f);
            ground.transform.localScale = new Vector3(160f, 1f, 160f);
            ground.GetComponent<Renderer>().sharedMaterial = groundMat;

            // Spaced realistic highway streetlights lining both shoulders
            int lampCount = 28;
            for (int i = 0; i < lampCount; i++)
            {
                float s = (i / (float)lampCount) * spline.TotalLength;
                SplineFrame f = spline.Evaluate(s);
                float side = (i % 2 == 0) ? -1f : 1f;
                BuildStreetlight(root.transform, f, side, steelMat, lampGlowMat);
            }

            // Dark structural steel overhead highway gantries & start/finish arch
            int gantryCount = 8;
            for (int i = 0; i < gantryCount; i++)
            {
                float s = (i / (float)gantryCount) * spline.TotalLength;
                SplineFrame f = spline.Evaluate(s);
                bool isStart = i == 0;
                BuildSteelGantry(root.transform, f, isStart, isStart ? rampMat : gantryBarMat, steelMat);
            }

            // Ramps (Barrel Roll / Flat Jump)
            for (int i = 0; i < spec.ramps.Count; i++)
            {
                var r = spec.ramps[i];
                SplineFrame f = spline.Evaluate(r.distanceS);
                var ramp = GameObject.CreatePrimitive(PrimitiveType.Cube);
                DestroyImmediateSafe(ramp.GetComponent<Collider>());
                ramp.name = "Ramp_" + i;
                ramp.transform.SetParent(root.transform, false);
                ramp.transform.position = f.position + f.right * r.lateralOffset + f.up * (r.height * 0.42f);
                Quaternion baseRot = Quaternion.LookRotation(f.forward, f.up);
                ramp.transform.rotation = baseRot * Quaternion.Euler(-14f, r.type == RampType.BARREL_ROLL ? 8f : 0f, r.type == RampType.BARREL_ROLL ? -14f : 0f);
                ramp.transform.localScale = new Vector3(r.halfWidth * 2f, r.height * 0.24f, r.length * 0.65f);
                ramp.GetComponent<Renderer>().sharedMaterial = r.type == RampType.BARREL_ROLL ? rampMat : steelMat;
            }

            // Recessed boost chevron pads
            for (int i = 0; i < spec.boostPads.Count; i++)
            {
                var bp = spec.boostPads[i];
                SplineFrame f = spline.Evaluate(bp.distanceS);
                var pad = GameObject.CreatePrimitive(PrimitiveType.Cube);
                DestroyImmediateSafe(pad.GetComponent<Collider>());
                pad.name = "BoostPad_" + i;
                pad.transform.SetParent(root.transform, false);
                pad.transform.position = f.position + f.right * bp.lateralOffset + f.up * 0.025f;
                pad.transform.rotation = Quaternion.LookRotation(f.forward, f.up);
                pad.transform.localScale = new Vector3(Mathf.Min(bp.width, 3.2f), 0.03f, bp.length * 0.8f);
                pad.GetComponent<Renderer>().sharedMaterial = boostMat;
            }

            // Spinning nitro canisters
            for (int i = 0; i < spec.nitroBottles.Count; i++)
            {
                var b = spec.nitroBottles[i];
                SplineFrame f = spline.Evaluate(b.distanceS);
                var obj = GameObject.CreatePrimitive(PrimitiveType.Capsule);
                DestroyImmediateSafe(obj.GetComponent<Collider>());
                obj.name = "NitroBottle_" + b.id;
                obj.transform.SetParent(root.transform, false);
                obj.transform.position = f.position + f.right * b.lateralOffset + f.up * 1.15f;
                obj.transform.localScale = new Vector3(0.55f, 0.85f, 0.55f);
                obj.GetComponent<Renderer>().sharedMaterial = b.isGold ? goldMat : boostMat;
                bottles.Add(new TrackBottleRef
                {
                    id = b.id, distanceS = b.distanceS, lateralOffset = b.lateralOffset, isGold = b.isGold, obj = obj, active = true
                });
            }

            // Realistic lit glass skyscrapers / desert mesas / alpine peaks / coastal landmarks
            BuildSceneryProps(root.transform, spline, spec.biome);
            ApplyBiomeEnvironment(spec.biome);

            return root;
        }

        private static Material CreatePbrSurface(Texture2D albedo, Texture2D normal, Texture2D metallicSmooth, Color tint, float smoothness, float metallic, float normalScale)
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
            if (metallicSmooth != null)
            {
                mat.SetTexture("_MetallicGlossMap", metallicSmooth);
                mat.EnableKeyword("_METALLICSPECGLOSSMAP");
                mat.SetFloat("_Smoothness", smoothness);
            }
            else
            {
                mat.SetFloat("_Smoothness", smoothness);
                mat.SetFloat("_Metallic", metallic);
            }
            return mat;
        }

        public static void ApplyBiomeEnvironment(BiomeVisuals biome)
        {
            Shader skyShader = Shader.Find("NitroApex/Skybox");
            if (skyShader != null)
            {
                var skyMat = new Material(skyShader);
                skyMat.SetColor("_ZenithColor", biome.skyZenith);
                skyMat.SetColor("_HorizonColor", biome.skyHorizon);
                skyMat.SetColor("_GroundColor", new Color(0.025f, 0.03f, 0.045f));
                skyMat.SetColor("_SunColor", biome.sunColor);
                skyMat.SetVector("_SunDirection", biome.sunDirection);
                skyMat.SetFloat("_HorizonGlow", 0.90f);
                RenderSettings.skybox = skyMat;
            }
            RenderSettings.fog = true;
            RenderSettings.fogMode = FogMode.ExponentialSquared;
            RenderSettings.fogColor = biome.fogColor;
            RenderSettings.fogDensity = biome.fogDensity;
            RenderSettings.ambientMode = UnityEngine.Rendering.AmbientMode.Trilight;
            RenderSettings.ambientSkyColor = Color.Lerp(new Color(0.32f, 0.38f, 0.48f), biome.skyHorizon, 0.45f);
            RenderSettings.ambientEquatorColor = Color.Lerp(new Color(0.20f, 0.22f, 0.26f), biome.sunColor, 0.16f);
            RenderSettings.ambientGroundColor = new Color(0.05f, 0.055f, 0.07f);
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
                float v = dist / 24f; // 1 texture repeat every 24 meters
                uvs[i * 2] = new Vector2(0f, v);
                uvs[i * 2 + 1] = new Vector2(1f, v);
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
                Vector3 innerPt = f.position + f.right * (side * (f.halfWidth - 0.15f)) + f.up * 0.04f;
                Vector3 outerPt = f.position + f.right * (side * (f.halfWidth + 0.95f)) + f.up * 0.16f;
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

        private static Mesh BuildGuardrailMesh(TrackSpline spline, float side)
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
                Vector3 basePt = f.position + f.right * (side * (f.halfWidth + 0.92f));
                verts[i * 2] = basePt + f.up * 0.14f;
                verts[i * 2 + 1] = basePt + f.up * 1.12f;
                Vector3 norm = (-f.right * side + f.up * 0.18f).normalized;
                norms[i * 2] = norm;
                norms[i * 2 + 1] = norm;
                float u = dist / 8f;
                uvs[i * 2] = new Vector2(u, 0f);
                uvs[i * 2 + 1] = new Vector2(u, 1f);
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

            var mesh = new Mesh { name = side < 0 ? "GuardrailL" : "GuardrailR" };
            mesh.vertices = verts;
            mesh.normals = norms;
            mesh.uv = uvs;
            mesh.triangles = tris;
            mesh.RecalculateBounds();
            return mesh;
        }

        private static void BuildStreetlight(Transform parent, SplineFrame f, float side, Material steelMat, Material lampMat)
        {
            var g = new GameObject("Streetlight");
            g.transform.SetParent(parent, false);
            g.transform.position = f.position + f.right * (side * (f.halfWidth + 1.35f));
            g.transform.rotation = Quaternion.LookRotation(f.forward, f.up);

            var pole = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
            DestroyImmediateSafe(pole.GetComponent<Collider>());
            pole.transform.SetParent(g.transform, false);
            pole.transform.localPosition = new Vector3(0f, 3.9f, 0f);
            pole.transform.localScale = new Vector3(0.18f, 3.9f, 0.18f);
            pole.GetComponent<Renderer>().sharedMaterial = steelMat;

            var arm = GameObject.CreatePrimitive(PrimitiveType.Cube);
            DestroyImmediateSafe(arm.GetComponent<Collider>());
            arm.transform.SetParent(g.transform, false);
            arm.transform.localPosition = new Vector3(-side * 1.4f, 7.65f, 0f);
            arm.transform.localScale = new Vector3(2.9f, 0.14f, 0.20f);
            arm.GetComponent<Renderer>().sharedMaterial = steelMat;

            var lamp = GameObject.CreatePrimitive(PrimitiveType.Cube);
            DestroyImmediateSafe(lamp.GetComponent<Collider>());
            lamp.transform.SetParent(g.transform, false);
            lamp.transform.localPosition = new Vector3(-side * 2.55f, 7.52f, 0f);
            lamp.transform.localScale = new Vector3(0.95f, 0.12f, 0.36f);
            lamp.GetComponent<Renderer>().sharedMaterial = lampMat;
        }

        private static void BuildSteelGantry(Transform parent, SplineFrame f, bool isStart, Material glowMat, Material steelMat)
        {
            var g = new GameObject(isStart ? "StartFinishGantry" : "SteelGantry");
            g.transform.SetParent(parent, false);
            g.transform.position = f.position;
            g.transform.rotation = Quaternion.LookRotation(f.forward, f.up);

            float span = f.halfWidth * 2.28f;
            float height = isStart ? 9.4f : 8.5f;

            for (int side = -1; side <= 1; side += 2)
            {
                var p = GameObject.CreatePrimitive(PrimitiveType.Cube);
                DestroyImmediateSafe(p.GetComponent<Collider>());
                p.transform.SetParent(g.transform, false);
                p.transform.localPosition = new Vector3(side * f.halfWidth * 1.12f, height * 0.5f, 0f);
                p.transform.localScale = new Vector3(0.62f, height, 0.72f);
                p.GetComponent<Renderer>().sharedMaterial = steelMat;
            }

            // Dark structural steel truss beam
            var beam = GameObject.CreatePrimitive(PrimitiveType.Cube);
            DestroyImmediateSafe(beam.GetComponent<Collider>());
            beam.transform.SetParent(g.transform, false);
            beam.transform.localPosition = new Vector3(0f, height, 0f);
            beam.transform.localScale = new Vector3(span, isStart ? 1.15f : 0.62f, 0.85f);
            beam.GetComponent<Renderer>().sharedMaterial = steelMat;

            // Sleek illuminated light strip mounted underneath gantry
            var lightStrip = GameObject.CreatePrimitive(PrimitiveType.Cube);
            DestroyImmediateSafe(lightStrip.GetComponent<Collider>());
            lightStrip.transform.SetParent(g.transform, false);
            lightStrip.transform.localPosition = new Vector3(0f, height - (isStart ? 0.52f : 0.28f), -0.44f);
            lightStrip.transform.localScale = new Vector3(span * 0.88f, isStart ? 0.28f : 0.14f, 0.08f);
            lightStrip.GetComponent<Renderer>().sharedMaterial = glowMat;
        }

        private static void BuildSceneryProps(Transform parent, TrackSpline spline, BiomeVisuals biome)
        {
            bool cityTheme = biome.sceneryTheme == SceneryTheme.TOKYO_CYBER
                || biome.sceneryTheme == SceneryTheme.MIAMI_PALMS
                || biome.sceneryTheme == SceneryTheme.MONACO_MARINA;

            Material bldgMat = null;
            if (cityTheme)
            {
                Shader litShader = Shader.Find("Universal Render Pipeline/Lit");
                bldgMat = new Material(litShader);
                bldgMat.SetTexture("_BaseMap", ProceduralTextureLibrary.SkyscraperAlbedo());
                bldgMat.SetTexture("_EmissionMap", ProceduralTextureLibrary.SkyscraperEmission());
                bldgMat.EnableKeyword("_EMISSION");
                bldgMat.SetColor("_BaseColor", Color.white);
                bldgMat.SetColor("_EmissionColor", Color.white * 1.15f);
                bldgMat.SetFloat("_Smoothness", 0.78f);
                bldgMat.SetFloat("_Metallic", 0.48f);
                bldgMat.SetTextureScale("_BaseMap", new Vector2(2f, 4f));
                bldgMat.SetTextureScale("_EmissionMap", new Vector2(2f, 4f));
            }
            else
            {
                bldgMat = ProceduralSupercarBuilder.CreateLitMaterial(Color.Lerp(biome.fogColor, new Color(0.28f, 0.24f, 0.22f), 0.55f), 0.16f, 0.04f);
            }

            Material rooftopMat = ProceduralSupercarBuilder.CreateLitMaterial(new Color(0.10f, 0.11f, 0.13f), 0.35f, 0.4f);
            Material beaconMat = ProceduralSupercarBuilder.CreateEmissiveMaterial(new Color(1.0f, 0.18f, 0.12f), new Color(1.0f, 0.16f, 0.10f) * 2.4f);

            int count = 56;
            for (int i = 0; i < count; i++)
            {
                float s = (i / (float)count) * spline.TotalLength;
                SplineFrame f = spline.Evaluate(s);
                float side = (i % 2 == 0) ? -1f : 1f;
                float dist = f.halfWidth + 18f + (i * 11 % 26);
                float h = cityTheme ? (28f + (i * 23 % 74)) : (20f + (i * 17 % 48));
                float w = cityTheme ? (10f + (i * 7 % 14)) : (14f + (i * 9 % 18));

                var obj = GameObject.CreatePrimitive(cityTheme ? PrimitiveType.Cube : PrimitiveType.Cylinder);
                DestroyImmediateSafe(obj.GetComponent<Collider>());
                obj.name = "Scenery_" + i;
                obj.transform.SetParent(parent, false);
                obj.transform.position = f.position + f.right * (side * dist) + Vector3.up * (h * 0.5f - 8f);
                obj.transform.rotation = Quaternion.LookRotation(f.forward, Vector3.up);
                obj.transform.localScale = new Vector3(w, h, w);
                obj.GetComponent<Renderer>().sharedMaterial = bldgMat;

                if (cityTheme && i % 2 == 0)
                {
                    // Architectural setback crown + aviation warning light on tall towers
                    var crown = GameObject.CreatePrimitive(PrimitiveType.Cube);
                    DestroyImmediateSafe(crown.GetComponent<Collider>());
                    crown.transform.SetParent(obj.transform, false);
                    crown.transform.localPosition = new Vector3(0f, 0.54f, 0f);
                    crown.transform.localScale = new Vector3(0.62f, 0.10f, 0.62f);
                    crown.GetComponent<Renderer>().sharedMaterial = rooftopMat;

                    if (h > 55f)
                    {
                        var beacon = GameObject.CreatePrimitive(PrimitiveType.Sphere);
                        DestroyImmediateSafe(beacon.GetComponent<Collider>());
                        beacon.transform.SetParent(crown.transform, false);
                        beacon.transform.localPosition = new Vector3(0f, 0.7f, 0f);
                        beacon.transform.localScale = new Vector3(0.18f, 0.18f, 0.18f);
                        beacon.GetComponent<Renderer>().sharedMaterial = beaconMat;
                    }
                }
            }
        }

        private static void DestroyImmediateSafe(Object o)
        {
            if (o == null) return;
            if (Application.isPlaying) Destroy(o);
            else DestroyImmediate(o);
        }
    }
}
