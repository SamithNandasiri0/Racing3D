using System.Collections.Generic;
using NitroApex.Core;
using UnityEngine;

namespace NitroApex.Rendering
{
    public class SupercarRigRefs : MonoBehaviour
    {
        public SupercarId carId;
        public string glbSlug;
        public Transform chassisPivot;
        public Transform modelRoot;
        public Transform spoilerPivot;
        public Transform[] wheelMeshes = new Transform[4]; // FL, FR, RL, RR
        public Transform[] frontSteerPivots = new Transform[2]; // FL, FR
        public GameObject diffuserRoot;
        public GameObject[] diffuserVariants = new GameObject[4];
        public Renderer diffuserStrobeRenderer;
        public Material diffuserStrobeMaterial;
        public Renderer[] wheelAccentRings = new Renderer[4];
        public Material wheelAccentMaterial;
        public Material brakeMaterial;
        public Renderer[] headlightBeamCones = new Renderer[2];
        public Material headlightBeamMaterial;
        public GameObject[] nitroCones = new GameObject[2];
        public GameObject underglowPlane;
        public Light underglowLight;
        public Light[] headlightSpots = new Light[2];
        public ParticleSystem driftSmokeLeft;
        public ParticleSystem driftSmokeRight;
        public ParticleSystem nitroSparks;
        public ParticleSystem impactSparks;
        public TrailRenderer skidLeft;
        public TrailRenderer skidRight;
        public Material bodyMaterial;
        public List<Material> carPbrMaterials = new List<Material>();
        public List<Material> paintSlotMaterials = new List<Material>();
        public Material wheelRimMaterial;
        public Material diffuserAccentMaterial;
        public Material headlightMaterial;
        public Material taillightMaterial;
        public Material underglowMaterial;
        public Material nitroConeMaterial;
        public Bounds localBounds;
        public float wheelRadius = 0.36f;
        public float bodyLength = 4.6f;
        public float bodyWidth = 1.96f;
        public float bodyHeight = 1.24f;
        public bool hasRealGlb;
        public bool hasSeparatedWheels;
    }
}
