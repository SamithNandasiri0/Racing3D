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
            Material asphaltMat = CreateLitSurfaceMaterial(biome.asphaltTint, Mathf.Lerp(0.28f, 0.58f, biome.asphaltWetness), 0.08f);
            Material curbMat = ProceduralSupercarBuilder.CreateEmissiveMaterial(NitroPalette.Curb, biome.accentNeon * 0.45f);
            Material accentEmissive = ProceduralSupercarBuilder.CreateEmissiveMaterial(biome.accentNeon, biome.accentNeon * 2.1f);
            Material rampMat = ProceduralSupercarBuilder.CreateEmissiveMaterial(NitroPalette.NitroAmber, NitroPalette.NitroAmber * 1.4f);
            Material boostMat = ProceduralSupercarBuilder.CreateEmissiveMaterial(NitroPalette.NeonCyan, NitroPalette.NeonCyan * 2.4f);
            Material goldMat = ProceduralSupercarBuilder.CreateEmissiveMaterial(NitroPalette.GoldStar, NitroPalette.GoldStar * 2.3f);
            Material groundMat = CreateLitSurfaceMaterial(Color.Lerp(biome.fogColor, NitroPalette.DeepShadow, 0.72f), 0.14f, 0.04f);

            // Road surface ribbon mesh
            var roadObj = new GameObject("RoadSurface");
            roadObj.transform.SetParent(root.transform, false);
            var mf = roadObj.AddComponent<MeshFilter>();
            var mr = roadObj.AddComponent<MeshRenderer>();
            mf.sharedMesh = BuildRoadMesh(spline);
            mr.sharedMaterial = asphaltMat;

            // Left/Right glowing guard curbs
            var curbL = new GameObject("CurbLeft");
            curbL.transform.SetParent(root.transform, false);
            curbL.AddComponent<MeshFilter>().sharedMesh = BuildCurbMesh(spline, -1f);
            curbL.AddComponent<MeshRenderer>().sharedMaterial = curbMat;

            var curbR = new GameObject("CurbRight");
            curbR.transform.SetParent(root.transform, false);
            curbR.AddComponent<MeshFilter>().sharedMesh = BuildCurbMesh(spline, 1f);
            curbR.AddComponent<MeshRenderer>().sharedMaterial = curbMat;

            // Large styled ground basin underneath the circuit (no floating void!)
            var ground = GameObject.CreatePrimitive(PrimitiveType.Plane);
            DestroyImmediateSafe(ground.GetComponent<Collider>());
            ground.name = "BiomeFloor";
            ground.transform.SetParent(root.transform, false);
            ground.transform.localPosition = new Vector3(0f, -12f, 0f);
            ground.transform.localScale = new Vector3(140f, 1f, 140f);
            ground.GetComponent<Renderer>().sharedMaterial = groundMat;

            // Glowing neon center lane dashes & edge stripes for high-speed flow
            int dashCount = 64;
            for (int i = 0; i < dashCount; i++)
            {
                float s = (i / (float)dashCount) * spline.TotalLength;
                SplineFrame f = spline.Evaluate(s);
                var dash = GameObject.CreatePrimitive(PrimitiveType.Cube);
                DestroyImmediateSafe(dash.GetComponent<Collider>());
                dash.transform.SetParent(root.transform, false);
                dash.transform.position = f.position + f.up * 0.05f;
                dash.transform.rotation = Quaternion.LookRotation(f.forward, f.up);
                dash.transform.localScale = new Vector3(0.32f, 0.04f, 6.5f);
                dash.GetComponent<Renderer>().sharedMaterial = i % 2 == 0 ? accentEmissive : curbMat;
            }

            // Overhead neon arches & start/finish gantry
            int archCount = 14;
            for (int i = 0; i < archCount; i++)
            {
                float s = (i / (float)archCount) * spline.TotalLength;
                SplineFrame f = spline.Evaluate(s);
                bool isStart = i == 0;
                BuildArch(root.transform, f, isStart, isStart ? goldMat : accentEmissive, curbMat);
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
                ramp.transform.localScale = new Vector3(r.halfWidth * 2f, r.height * 0.25f, r.length * 0.65f);
                ramp.GetComponent<Renderer>().sharedMaterial = r.type == RampType.BARREL_ROLL ? rampMat : accentEmissive;
            }

            // Boost pads
            for (int i = 0; i < spec.boostPads.Count; i++)
            {
                var bp = spec.boostPads[i];
                SplineFrame f = spline.Evaluate(bp.distanceS);
                var pad = GameObject.CreatePrimitive(PrimitiveType.Cube);
                DestroyImmediateSafe(pad.GetComponent<Collider>());
                pad.name = "BoostPad_" + i;
                pad.transform.SetParent(root.transform, false);
                pad.transform.position = f.position + f.right * bp.lateralOffset + f.up * 0.08f;
                pad.transform.rotation = Quaternion.LookRotation(f.forward, f.up);
                pad.transform.localScale = new Vector3(bp.width, 0.12f, bp.length);
                pad.GetComponent<Renderer>().sharedMaterial = boostMat;
            }

            // Spinning nitro bottles
            for (int i = 0; i < spec.nitroBottles.Count; i++)
            {
                var b = spec.nitroBottles[i];
                SplineFrame f = spline.Evaluate(b.distanceS);
                var obj = GameObject.CreatePrimitive(PrimitiveType.Capsule);
                DestroyImmediateSafe(obj.GetComponent<Collider>());
                obj.name = "NitroBottle_" + b.id;
                obj.transform.SetParent(root.transform, false);
                obj.transform.position = f.position + f.right * b.lateralOffset + f.up * 1.15f;
                obj.transform.localScale = new Vector3(0.65f, 0.95f, 0.65f);
                obj.GetComponent<Renderer>().sharedMaterial = b.isGold ? goldMat : boostMat;
                bottles.Add(new TrackBottleRef
                {
                    id = b.id, distanceS = b.distanceS, lateralOffset = b.lateralOffset, isGold = b.isGold, obj = obj, active = true
                });
            }

            // Biome scenery skyline / landmarks lining the circuit
            BuildSceneryProps(root.transform, spline, spec.biome);

            // Apply biome lighting + skybox + fog
            ApplyBiomeEnvironment(spec.biome);

            return root;
        }

        private static Material CreateLitSurfaceMaterial(Color baseCol, float smoothness, float metallic)
        {
            Shader litShader = Shader.Find("Universal Render Pipeline/Lit");
            if (litShader == null) litShader = Shader.Find("Standard");
            var mat = new Material(litShader);
            mat.SetColor("_BaseColor", baseCol);
            mat.SetColor("_Color", baseCol);
            mat.SetFloat("_Smoothness", smoothness);
            mat.SetFloat("_Metallic", metallic);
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
                skyMat.SetColor("_GroundColor", NitroPalette.DeepShadow);
                skyMat.SetColor("_SunColor", biome.sunColor);
                skyMat.SetVector("_SunDirection", biome.sunDirection);
                RenderSettings.skybox = skyMat;
            }
            RenderSettings.fog = true;
            RenderSettings.fogMode = FogMode.ExponentialSquared;
            RenderSettings.fogColor = biome.fogColor;
            RenderSettings.fogDensity = biome.fogDensity;
            RenderSettings.ambientMode = UnityEngine.Rendering.AmbientMode.Trilight;
            RenderSettings.ambientSkyColor = Color.Lerp(NitroPalette.CoolSkyAmbient, biome.skyHorizon, 0.35f);
            RenderSettings.ambientEquatorColor = Color.Lerp(NitroPalette.EquatorAmbient, biome.accentNeon, 0.14f);
            RenderSettings.ambientGroundColor = NitroPalette.GroundDarkAmbient;
        }

        private static Mesh BuildRoadMesh(TrackSpline spline)
        {
            int n = spline.SampleCount;
            var verts = new Vector3[(n + 1) * 2];
            var norms = new Vector3[(n + 1) * 2];
            var uvs = new Vector2[(n + 1) * 2];
            var tris = new int[n * 6];

            for (int i = 0; i <= n; i++)
            {
                SplineFrame f = spline.GetSample(i);
                verts[i * 2] = f.position - f.right * f.halfWidth;
                verts[i * 2 + 1] = f.position + f.right * f.halfWidth;
                norms[i * 2] = f.up;
                norms[i * 2 + 1] = f.up;
                float v = i * 0.25f;
                uvs[i * 2] = new Vector2(0f, v);
                uvs[i * 2 + 1] = new Vector2(1f, v);
            }

            for (int i = 0; i < n; i++)
            {
                int a = i * 2;
                int b = a + 1;
                int c = a + 2;
                int d = a + 3;
                int t = i * 6;
                // Clockwise upward-facing winding viewed from +Y looking down in Unity LH coords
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

        private static Mesh BuildCurbMesh(TrackSpline spline, float side)
        {
            int n = spline.SampleCount;
            var verts = new Vector3[(n + 1) * 2];
            var norms = new Vector3[(n + 1) * 2];
            var tris = new int[n * 6];

            for (int i = 0; i <= n; i++)
            {
                SplineFrame f = spline.GetSample(i);
                Vector3 basePt = f.position + f.right * (side * f.halfWidth);
                verts[i * 2] = basePt;
                verts[i * 2 + 1] = basePt + f.up * 1.15f;
                Vector3 norm = (-f.right * side + f.up * 0.35f).normalized;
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

            var mesh = new Mesh { name = side < 0 ? "CurbL" : "CurbR" };
            mesh.vertices = verts;
            mesh.normals = norms;
            mesh.triangles = tris;
            mesh.RecalculateBounds();
            return mesh;
        }

        private static void BuildArch(Transform parent, SplineFrame f, bool isStart, Material glowMat, Material pillarMat)
        {
            var g = new GameObject(isStart ? "StartFinishGantry" : "NeonArch");
            g.transform.SetParent(parent, false);
            g.transform.position = f.position;
            g.transform.rotation = Quaternion.LookRotation(f.forward, f.up);

            float span = f.halfWidth * 2.1f;
            float height = isStart ? 9.5f : 8.2f;

            var pL = GameObject.CreatePrimitive(PrimitiveType.Cube);
            DestroyImmediateSafe(pL.GetComponent<Collider>());
            pL.transform.SetParent(g.transform, false);
            pL.transform.localPosition = new Vector3(-f.halfWidth * 1.04f, height * 0.5f, 0f);
            pL.transform.localScale = new Vector3(0.95f, height, 1.1f);
            pL.GetComponent<Renderer>().sharedMaterial = pillarMat;

            var pR = GameObject.CreatePrimitive(PrimitiveType.Cube);
            DestroyImmediateSafe(pR.GetComponent<Collider>());
            pR.transform.SetParent(g.transform, false);
            pR.transform.localPosition = new Vector3(f.halfWidth * 1.04f, height * 0.5f, 0f);
            pR.transform.localScale = new Vector3(0.95f, height, 1.1f);
            pR.GetComponent<Renderer>().sharedMaterial = pillarMat;

            var beam = GameObject.CreatePrimitive(PrimitiveType.Cube);
            DestroyImmediateSafe(beam.GetComponent<Collider>());
            beam.transform.SetParent(g.transform, false);
            beam.transform.localPosition = new Vector3(0f, height, 0f);
            beam.transform.localScale = new Vector3(span, isStart ? 1.45f : 0.75f, isStart ? 1.8f : 0.85f);
            beam.GetComponent<Renderer>().sharedMaterial = glowMat;
        }

        private static void BuildSceneryProps(Transform parent, TrackSpline spline, BiomeVisuals biome)
        {
            Material propMat = ProceduralSupercarBuilder.CreateCarMaterial(Color.Lerp(NitroPalette.DeepShadow, biome.skyHorizon, 0.35f), biome.accentNeon, 0, 0.55f, 0.35f);
            Material neonMat = ProceduralSupercarBuilder.CreateEmissiveMaterial(biome.accentNeon, biome.accentNeon * 1.8f);
            int count = 48;
            for (int i = 0; i < count; i++)
            {
                float s = (i / (float)count) * spline.TotalLength;
                SplineFrame f = spline.Evaluate(s);
                float side = (i % 2 == 0) ? -1f : 1f;
                float dist = f.halfWidth + 14f + (i * 7 % 18);
                float h = biome.sceneryTheme == SceneryTheme.TOKYO_CYBER ? (26f + (i * 19 % 58))
                    : biome.sceneryTheme == SceneryTheme.ALPINE_PEAKS || biome.sceneryTheme == SceneryTheme.ICELAND_LAVA ? (22f + (i * 17 % 42))
                    : (14f + (i * 13 % 28));
                float w = 8f + (i * 5 % 10);

                var obj = GameObject.CreatePrimitive(biome.sceneryTheme == SceneryTheme.ALPINE_PEAKS || biome.sceneryTheme == SceneryTheme.ICELAND_LAVA ? PrimitiveType.Cylinder : PrimitiveType.Cube);
                DestroyImmediateSafe(obj.GetComponent<Collider>());
                obj.name = "Scenery_" + i;
                obj.transform.SetParent(parent, false);
                obj.transform.position = f.position + f.right * (side * dist) + Vector3.up * (h * 0.5f - 6f);
                obj.transform.localScale = new Vector3(w, h, w);
                obj.GetComponent<Renderer>().sharedMaterial = propMat;

                if (i % 3 == 0)
                {
                    var strip = GameObject.CreatePrimitive(PrimitiveType.Cube);
                    DestroyImmediateSafe(strip.GetComponent<Collider>());
                    strip.transform.SetParent(obj.transform, false);
                    strip.transform.localPosition = new Vector3(0f, 0.38f, 0.51f);
                    strip.transform.localScale = new Vector3(0.85f, 0.08f, 0.08f);
                    strip.GetComponent<Renderer>().sharedMaterial = neonMat;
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
