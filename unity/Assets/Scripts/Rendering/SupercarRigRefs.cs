using NitroApex.Core;
using UnityEngine;

namespace NitroApex.Rendering
{
    public class SupercarRigRefs : MonoBehaviour
    {
        public SupercarId carId;
        public Transform chassisPivot;
        public Transform spoilerPivot;
        public Transform[] wheelMeshes = new Transform[4]; // FL, FR, RL, RR
        public Transform[] frontSteerPivots = new Transform[2]; // FL, FR
        public GameObject diffuserRoot;
        public GameObject[] nitroCones = new GameObject[2];
        public GameObject underglowPlane;
        public Light underglowLight;
        public ParticleSystem driftSmokeLeft;
        public ParticleSystem driftSmokeRight;
        public ParticleSystem nitroSparks;
        public Material bodyMaterial;
        public Material wheelRimMaterial;
        public Material diffuserAccentMaterial;
        public Material headlightMaterial;
        public Material taillightMaterial;
        public Material underglowMaterial;
        public Material nitroConeMaterial;
        public float wheelRadius = 0.36f;
    }
}
