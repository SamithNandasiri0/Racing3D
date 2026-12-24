using NitroApex.Ads;
using NitroApex.Audio;
using NitroApex.CameraSystem;
using NitroApex.Core;
using NitroApex.Data;
using NitroApex.Network;
using NitroApex.Physics;
using NitroApex.Rendering;
using NitroApex.Security;
using NitroApex.UI;
using UnityEngine;
using UnityEngine.InputSystem;
using UnityEngine.Rendering;

namespace NitroApex
{
    public class GameBootstrap : MonoBehaviour
    {
        public Camera mainCamera;
        public NitroCameraRig cameraRig;
        public RaceManager raceManager;
        public NitroUIManager uiManager;
        public ProceduralAudioSynth audioSynth;
        public MultiplayerClient Multiplayer;

        public PlayerProfile Profile { get; private set; }
        public AppScreen CurrentScreen { get; private set; } = AppScreen.LANDING;
        public CarClass ActiveClassFilter { get; private set; } = CarClass.D;
        public SupercarId BrowsingCarId { get; private set; }
        public bool ShowHomeSettings { get; private set; }
        public bool ServerOnline => Multiplayer != null && Multiplayer.serverOnline;
        public SecurityStatus SecurityStatus { get; private set; }
        public AdSessionSnapshot ActiveAd => _activeAd;

        public CarCustomization ActiveGarageCustomization
        {
            get
            {
                if (CurrentScreen == AppScreen.LANDING)
                {
                    var hero = SupercarCatalog.Get(SupercarId.APEX_LMH_01);
                    return new CarCustomization
                    {
                        paintArgb = hero.defaultPaintArgb,
                        underglowArgb = hero.defaultUnderglowArgb,
                        wheelStyle = WheelStyle.TURBINE_AERO,
                        diffuserStyle = DiffuserStyle.GT3_CARBON_DIFFUSER,
                        lightKitStyle = LightKitStyle.XENON_WHITE
                    };
                }
                var saved = Profile.GetCustomization(BrowsingCarId);
                return (CurrentScreen == AppScreen.GARAGE && _garagePreview != null) ? _garagePreview : saved;
            }
        }

        private ProfileRepository _repository;
        private AdSessionStateMachine _adMachine;
        private ContextualPrivacyAdAdapter _adAdapter;
        private GoogleAdMobService _googleAds;
        private UnityAdsService _unityAds;
        private DualAdMediationEngine _dualAdEngine;
        private SecurityPatchManager _patchManager;
        private AdSessionSnapshot _activeAd;
        private bool _adSkipChimePlayed;
        private CarCustomization _garagePreview;
        private GameObject _showroomRoot;
        private ReflectionProbe _showroomProbe;
        private SupercarRigRefs _showroomRig;
        private int _nitroTapSeq;

        private void Awake()
        {
            Application.targetFrameRate = 60;
            _repository = new ProfileRepository();
            Profile = _repository.LoadProfile();
            BrowsingCarId = SupercarId.APEX_LMH_01; // Hero showcase on Landing page
            ActiveClassFilter = SupercarCatalog.Get(Profile.selectedCarId).carClass;
            CurrentScreen = AppScreen.LANDING;

            _adMachine = new AdSessionStateMachine();
            _adAdapter = new ContextualPrivacyAdAdapter();
            _googleAds = gameObject.AddComponent<GoogleAdMobService>();
            _unityAds = gameObject.AddComponent<UnityAdsService>();
            _dualAdEngine = gameObject.AddComponent<DualAdMediationEngine>();
            _dualAdEngine.InitializeEngines(_googleAds, _unityAds);
            _patchManager = new SecurityPatchManager(SecurityPatchManager.DefaultPatchLevel);
            SecurityStatus = _patchManager.InitialStatus();

            if (mainCamera == null) mainCamera = Camera.main;
            if (cameraRig == null) cameraRig = gameObject.AddComponent<NitroCameraRig>();
            cameraRig.targetCamera = mainCamera;

            if (raceManager == null) raceManager = gameObject.AddComponent<RaceManager>();
            if (audioSynth == null) audioSynth = gameObject.AddComponent<ProceduralAudioSynth>();
            raceManager.onCountdownBeep = isGo => audioSynth?.PlayCountdownBeep(isGo);
            raceManager.onTakedown = () => { audioSynth?.PlayTakedown(); cameraRig?.AddTrauma(0.55f); };
            raceManager.onPlayerCollision = imp => { audioSynth?.PlayCollision(imp); cameraRig?.AddTrauma(imp * 0.72f); };
            raceManager.onPlayerBoostPad = () => { audioSynth?.PlayBoostPad(); cameraRig?.AddTrauma(0.22f); };
            raceManager.onPlayerRampLaunch = () => audioSynth?.PlayRampLaunch();
            raceManager.onPlayerLanding = () => { audioSynth?.PlayLandingThud(); cameraRig?.AddTrauma(0.32f); };
            raceManager.onPlayerBottle = gold => audioSynth?.PlayBottlePickup(gold);
            if (Multiplayer == null) Multiplayer = gameObject.AddComponent<MultiplayerClient>();
            Multiplayer.Configure(Profile.serverUrl, Profile.playerId, Profile.badge, Profile.selectedCarId, info =>
            {
                SecurityStatus = _patchManager.Evaluate(info);
                uiManager?.RefreshAllStatic();
            });
            audioSynth.muted = !Profile.soundEnabled;

            if (uiManager == null) uiManager = gameObject.AddComponent<NitroUIManager>();
            uiManager.Initialize(this, mainCamera);

            BuildShowroomStage();
            SyncShowroomCar();

            if (Profile.connectionMode == ConnectionMode.ONLINE)
                Multiplayer.RefreshServerHealthAndPatch();
        }

        private void Update()
        {
            float dt = Mathf.Min(Time.deltaTime, 0.05f);

            // Ad session drives its own tamper-resistant monotonic tick and freezes game physics/audio
            if (_activeAd != null)
            {
                bool wasSkippable = _activeAd.canSkip;
                _activeAd = _adMachine.Tick();
                if (_activeAd != null && _activeAd.canSkip && !wasSkippable && !_adSkipChimePlayed)
                {
                    _adSkipChimePlayed = true;
                    audioSynth.muted = !Profile.soundEnabled;
                    audioSynth.PlayAdSkipUnlocked();
                }
                uiManager.UpdateAdOverlay(_activeAd);
                audioSynth.muted = true;
                return;
            }

            if (CurrentScreen == AppScreen.LANDING)
            {
                audioSynth.showroomIdle = true;
                audioSynth.speedRatio = 0.04f;
                audioSynth.rpmNormalized = 0.16f;
                if (_showroomRig != null)
                    cameraRig.UpdateLanding(_showroomRig.transform, dt);
                return;
            }

            if (CurrentScreen == AppScreen.HOME || CurrentScreen == AppScreen.GARAGE || CurrentScreen == AppScreen.TRACK_SELECT || CurrentScreen == AppScreen.MULTIPLAYER_LOBBY)
            {
                if (_showroomRig != null)
                    cameraRig.UpdateShowroom(_showroomRig.transform, CurrentScreen == AppScreen.GARAGE, dt);
                audioSynth.showroomIdle = true;
                audioSynth.engineType = SupercarCatalog.Get(BrowsingCarId).engineType;
                audioSynth.speedRatio = 0.05f;
                audioSynth.rpmNormalized = 0.18f;
                audioSynth.throttle = 0.05f;
                audioSynth.isDrifting = false;
                audioSynth.isAirborne = false;
                audioSynth.nitroStage = NitroStage.NONE;
                return;
            }

            if (CurrentScreen == AppScreen.RACING)
            {
                CarInputState inp = SampleInput();
                raceManager.StepRace(dt, inp, false);
                cameraRig.UpdateRacing(raceManager.playerCar, dt);
                uiManager.UpdateHud(raceManager);

                if (raceManager.playerCar != null)
                {
                    var pc = raceManager.playerCar;
                    audioSynth.showroomIdle = false;
                    audioSynth.engineType = pc.spec.engineType;
                    audioSynth.speedRatio = Mathf.Clamp01(pc.speedKmh / 420f);
                    audioSynth.rpmNormalized = pc.rpmNormalized;
                    audioSynth.throttle = pc.throttleCurrent;
                    audioSynth.currentGear = pc.currentGear;
                    audioSynth.isDrifting = pc.isDrifting;
                    audioSynth.isAirborne = pc.isAirborne;
                    audioSynth.nitroStage = pc.nitroStage;
                }
            }
        }

        private CarInputState SampleInput()
        {
            float steer = 0f;
            bool drift = uiManager.touchDriftHeld;
            float throttle = Profile.autoAccel ? 1f : 0f;

            if (uiManager.touchLeftHeld) steer -= 1f;
            if (uiManager.touchRightHeld) steer += 1f;

            // Control Mode: Tilt Gyro via Unity Input System Gravity/Accelerometer
            if (Profile.controlMode == ControlMode.TILT_GYRO)
            {
                var accel = Accelerometer.current;
                if (accel != null)
                {
                    if (!accel.enabled) InputSystem.EnableDevice(accel);
                    steer += Mathf.Clamp(accel.acceleration.ReadValue().x * 2.4f * Profile.tiltSensitivity, -1f, 1f);
                }
            }
            else if (Profile.controlMode == ControlMode.STEERING_WHEEL)
            {
                steer += uiManager.wheelSteerValue;
            }

            var kb = Keyboard.current;
            if (kb != null)
            {
                if (kb.leftArrowKey.isPressed || kb.aKey.isPressed) steer -= 1f;
                if (kb.rightArrowKey.isPressed || kb.dKey.isPressed) steer += 1f;
                if (kb.upArrowKey.isPressed || kb.wKey.isPressed) throttle = 1f;
                if (kb.sKey.isPressed || kb.downArrowKey.isPressed || kb.leftShiftKey.isPressed) drift = true;
                if (kb.spaceKey.wasPressedThisFrame) _nitroTapSeq++;
                if (kb.cKey.wasPressedThisFrame) cameraRig.CycleMode();
                if (kb.escapeKey.wasPressedThisFrame) PauseRace();
            }

            return new CarInputState
            {
                steer = Mathf.Clamp(steer, -1f, 1f),
                throttle = throttle,
                brakeOrDrift = drift,
                nitroTapSeq = _nitroTapSeq
            };
        }

        private void BuildShowroomStage()
        {
            if (_showroomRoot != null) return;
            _showroomRoot = new GameObject("ShowroomStage");
            var db = NitroAssetDatabase.Instance;

            // Real scanned 2K concrete floor (Poly Haven concrete_floor_02)
            var floorSet = db != null ? db.GetPbrSet("floor") : null;
            Material floorMat = new Material(Shader.Find("Universal Render Pipeline/Lit"));
            floorMat.SetTexture("_BaseMap", floorSet != null && floorSet.diffuse != null ? floorSet.diffuse : ProceduralTextureLibrary.ShowroomFloorAlbedo());
            floorMat.SetTexture("_BumpMap", floorSet != null && floorSet.normalGl != null ? floorSet.normalGl : ProceduralTextureLibrary.ShowroomFloorNormal());
            floorMat.EnableKeyword("_NORMALMAP");
            floorMat.SetFloat("_BumpScale", 0.85f);
            floorMat.SetTextureScale("_BaseMap", new Vector2(24f, 24f));
            floorMat.SetTextureScale("_BumpMap", new Vector2(24f, 24f));
            floorMat.SetColor("_BaseColor", new Color(0.36f, 0.38f, 0.42f));
            floorMat.SetFloat("_Smoothness", 0.52f);
            floorMat.SetFloat("_Metallic", 0.05f);

            var floor = GameObject.CreatePrimitive(PrimitiveType.Plane);
            Destroy(floor.GetComponent<Collider>());
            floor.name = "ShowroomFloor";
            floor.transform.SetParent(_showroomRoot.transform, false);
            floor.transform.localPosition = new Vector3(0f, -0.10f, 0f);
            floor.transform.localScale = new Vector3(24f, 1f, 24f);
            floor.GetComponent<Renderer>().sharedMaterial = floorMat;

            // Brushed dark slate turntable with machined aluminum bevel ring (matte-satin avoids harsh glare)
            Material slateMat = RealCarAssembler.CreateLitMaterial(new Color(0.032f, 0.036f, 0.044f), 0.36f, 0.14f);
            Material alumMat = RealCarAssembler.CreateLitMaterial(new Color(0.42f, 0.46f, 0.52f), 0.72f, 0.88f);
            Material ledEdgeMat = RealCarAssembler.CreateEmissiveMaterial(new Color(0.65f, 0.78f, 0.94f), new Color(0.52f, 0.68f, 0.88f) * 0.75f);

            var pedestal = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
            Destroy(pedestal.GetComponent<Collider>());
            pedestal.name = "Turntable";
            pedestal.transform.SetParent(_showroomRoot.transform, false);
            pedestal.transform.localPosition = new Vector3(0f, -0.05f, 0f);
            pedestal.transform.localScale = new Vector3(6.8f, 0.05f, 6.8f);
            pedestal.GetComponent<Renderer>().sharedMaterial = slateMat;

            var trimRing = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
            Destroy(trimRing.GetComponent<Collider>());
            trimRing.name = "TurntableTrim";
            trimRing.transform.SetParent(_showroomRoot.transform, false);
            trimRing.transform.localPosition = new Vector3(0f, -0.075f, 0f);
            trimRing.transform.localScale = new Vector3(7.02f, 0.025f, 7.02f);
            trimRing.GetComponent<Renderer>().sharedMaterial = alumMat;

            var ledRing = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
            Destroy(ledRing.GetComponent<Collider>());
            ledRing.name = "TurntableLed";
            ledRing.transform.SetParent(_showroomRoot.transform, false);
            ledRing.transform.localPosition = new Vector3(0f, -0.095f, 0f);
            ledRing.transform.localScale = new Vector3(7.14f, 0.01f, 7.14f);
            ledRing.GetComponent<Renderer>().sharedMaterial = ledEdgeMat;

            // Sleek circular pit perimeter wall ring (hides ground horizon & frames car as a motorsport paddock)
            Material pitWallMat = RealCarAssembler.CreateLitMaterial(new Color(0.06f, 0.065f, 0.078f), 0.38f, 0.35f);
            Material pitTrimMat = RealCarAssembler.CreateLitMaterial(new Color(0.30f, 0.33f, 0.38f), 0.65f, 0.80f);
            const int pitSegs = 16;
            const float pitRadius = 18.5f;
            float segWidth = 2f * pitRadius * Mathf.Tan(Mathf.PI / pitSegs) + 0.12f;
            for (int i = 0; i < pitSegs; i++)
            {
                float ang = (i / (float)pitSegs) * Mathf.PI * 2f;
                Vector3 segPos = new Vector3(Mathf.Sin(ang) * pitRadius, 0.48f, Mathf.Cos(ang) * pitRadius);
                Quaternion segRot = Quaternion.Euler(0f, ang * Mathf.Rad2Deg, 0f);

                var wall = GameObject.CreatePrimitive(PrimitiveType.Cube);
                Destroy(wall.GetComponent<Collider>());
                wall.name = "PitWall_" + i;
                wall.transform.SetParent(_showroomRoot.transform, false);
                wall.transform.localPosition = segPos;
                wall.transform.localRotation = segRot;
                wall.transform.localScale = new Vector3(segWidth, 1.15f, 0.38f);
                wall.GetComponent<Renderer>().sharedMaterial = pitWallMat;

                var cap = GameObject.CreatePrimitive(PrimitiveType.Cube);
                Destroy(cap.GetComponent<Collider>());
                cap.name = "PitTrim_" + i;
                cap.transform.SetParent(_showroomRoot.transform, false);
                cap.transform.localPosition = segPos + Vector3.up * 0.60f;
                cap.transform.localRotation = segRot;
                cap.transform.localScale = new Vector3(segWidth, 0.06f, 0.44f);
                cap.GetComponent<Renderer>().sharedMaterial = pitTrimMat;
            }

            // Balanced 3-point automotive studio lighting (HDRI provides realistic shop reflections!)
            var pt1 = new GameObject("StudioKeyPoint");
            pt1.transform.SetParent(_showroomRoot.transform, false);
            pt1.transform.localPosition = new Vector3(-4.5f, 4.2f, 4.8f);
            var l1 = pt1.AddComponent<Light>();
            l1.type = LightType.Point;
            l1.color = new Color(1.0f, 0.95f, 0.88f);
            l1.intensity = 28f;
            l1.range = 24f;

            var pt2 = new GameObject("StudioRimPoint");
            pt2.transform.SetParent(_showroomRoot.transform, false);
            pt2.transform.localPosition = new Vector3(4.8f, 3.2f, -4.4f);
            var l2 = pt2.AddComponent<Light>();
            l2.type = LightType.Point;
            l2.color = new Color(0.76f, 0.86f, 1.0f);
            l2.intensity = 26f;
            l2.range = 22f;

            var pt3 = new GameObject("StudioFrontFill");
            pt3.transform.SetParent(_showroomRoot.transform, false);
            pt3.transform.localPosition = new Vector3(3.2f, 2.1f, 5.8f);
            var l3 = pt3.AddComponent<Light>();
            l3.type = LightType.Point;
            l3.color = new Color(0.92f, 0.95f, 1.0f);
            l3.intensity = 22f;
            l3.range = 20f;

            // High-res 512px realtime ReflectionProbe capturing real 2K autoshop HDRI onto car clearcoat
            var probeGo = new GameObject("ShowroomReflectionProbe");
            probeGo.transform.SetParent(_showroomRoot.transform, false);
            probeGo.transform.localPosition = new Vector3(0f, 1.35f, 0f);
            _showroomProbe = probeGo.AddComponent<ReflectionProbe>();
            _showroomProbe.mode = ReflectionProbeMode.Realtime;
            _showroomProbe.refreshMode = ReflectionProbeRefreshMode.ViaScripting;
            _showroomProbe.timeSlicingMode = ReflectionProbeTimeSlicingMode.NoTimeSlicing;
            _showroomProbe.resolution = 512;
            _showroomProbe.boxProjection = false;
            _showroomProbe.size = new Vector3(40f, 20f, 40f);
            _showroomProbe.intensity = 1.15f;
        }

        private void ApplyShowroomHdri()
        {
            var db = NitroAssetDatabase.Instance;
            if (db != null && db.hdriShowroom != null)
            {
                Shader pano = Shader.Find("Skybox/Panoramic");
                if (pano != null)
                {
                    var skyMat = new Material(pano);
                    skyMat.SetTexture("_MainTex", db.hdriShowroom);
                    skyMat.SetFloat("_Exposure", 0.68f);
                    skyMat.SetColor("_Tint", new Color(0.78f, 0.82f, 0.88f));
                    skyMat.SetFloat("_Rotation", 135f);
                    RenderSettings.skybox = skyMat;
                }
                RenderSettings.ambientMode = AmbientMode.Skybox;
                RenderSettings.ambientIntensity = 0.78f;
                RenderSettings.fog = false;
                var lights = FindObjectsByType<Light>();
                for (int i = 0; i < lights.Length; i++)
                {
                    if (lights[i].type == LightType.Directional && lights[i].name == "KeyLight")
                    {
                        lights[i].intensity = 1.18f;
                        lights[i].shadowBias = 0.08f;
                        lights[i].shadowNormalBias = 0.85f;
                    }
                    if (lights[i].type == LightType.Directional && lights[i].name == "RimFillLight")
                        lights[i].intensity = 0.48f;
                }
                DynamicGI.UpdateEnvironment();
            }
        }

        private void SyncShowroomCar()
        {
            if (_showroomRig != null) Destroy(_showroomRig.gameObject);
            if (_showroomRoot == null) return;
            bool inStudio = CurrentScreen == AppScreen.LANDING || CurrentScreen == AppScreen.HOME || CurrentScreen == AppScreen.GARAGE || CurrentScreen == AppScreen.TRACK_SELECT || CurrentScreen == AppScreen.MULTIPLAYER_LOBBY;
            _showroomRoot.SetActive(inStudio);
            if (!inStudio) return;

            ApplyShowroomHdri();

            var custom = ActiveGarageCustomization;
            _showroomRig = RealCarAssembler.BuildSupercar(BrowsingCarId, custom, _showroomRoot.transform, true);
            _showroomRig.transform.localPosition = Vector3.zero;

            if (_showroomProbe != null)
            {
                _showroomRig.gameObject.SetActive(false);
                _showroomProbe.RenderProbe();
                _showroomRig.gameObject.SetActive(true);
            }
        }

        // ---------------------------------------------------------------------
        // Public UI Hooks
        // ---------------------------------------------------------------------

        public void EnterHomeFromLanding()
        {
            BrowsingCarId = Profile.selectedCarId;
            ActiveClassFilter = SupercarCatalog.Get(Profile.selectedCarId).carClass;
            CurrentScreen = AppScreen.HOME;
            SyncShowroomCar();
            uiManager.SetScreen(CurrentScreen);
            audioSynth.PlayChirp(860f, 0.08f);
        }

        public void SelectCarClass(CarClass cls)
        {
            _garagePreview = null;
            ActiveClassFilter = cls;
            BrowsingCarId = SupercarCatalog.FirstInClass(cls);
            // If current equipped car is in this class, focus on it nicely
            var list = SupercarCatalog.GetByClass(cls);
            for (int i = 0; i < list.Count; i++)
            {
                if (list[i].id == Profile.selectedCarId) { BrowsingCarId = list[i].id; break; }
            }
            SyncShowroomCar();
            uiManager.RefreshAllStatic();
            audioSynth.PlayChirp(780f, 0.05f);
        }

        public void OnShowroomDrag(float dx, float dy) => cameraRig.SetShowroomDrag(dx, dy);
        public void TriggerNitro() { _nitroTapSeq++; audioSynth.PlayChirp(1180f, 0.07f); }
        public void CycleCamera() { cameraRig.CycleMode(); audioSynth.PlayChirp(680f, 0.05f); }

        public void PrevCar()
        {
            _garagePreview = null;
            BrowsingCarId = SupercarCatalog.PreviousInClass(BrowsingCarId);
            if (CurrentScreen == AppScreen.HOME && Profile.IsCarUnlocked(BrowsingCarId))
            {
                Profile.selectedCarId = BrowsingCarId;
                _repository.SaveProfile(Profile);
            }
            SyncShowroomCar();
            uiManager.RefreshAllStatic();
            audioSynth.PlayChirp(740f, 0.05f);
        }

        public void NextCar()
        {
            _garagePreview = null;
            BrowsingCarId = SupercarCatalog.NextInClass(BrowsingCarId);
            if (CurrentScreen == AppScreen.HOME && Profile.IsCarUnlocked(BrowsingCarId))
            {
                Profile.selectedCarId = BrowsingCarId;
                _repository.SaveProfile(Profile);
            }
            SyncShowroomCar();
            uiManager.RefreshAllStatic();
            audioSynth.PlayChirp(740f, 0.05f);
        }

        public void OpenGarage()
        {
            ShowHomeSettings = false;
            _garagePreview = null;
            CurrentScreen = AppScreen.GARAGE;
            uiManager.SetGarageTab(GarageTab.PAINT);
            uiManager.SetScreen(CurrentScreen);
            SyncShowroomCar();
        }

        public void OpenUpgradeGarage()
        {
            ShowHomeSettings = false;
            _garagePreview = null;
            CurrentScreen = AppScreen.GARAGE;
            uiManager.SetGarageTab(GarageTab.UPGRADE);
            uiManager.SetScreen(CurrentScreen);
            SyncShowroomCar();
        }

        public void OpenTracks() { ShowHomeSettings = false; CurrentScreen = AppScreen.TRACK_SELECT; uiManager.SetScreen(CurrentScreen); }
        public void OpenLobby() { ShowHomeSettings = false; CurrentScreen = AppScreen.MULTIPLAYER_LOBBY; uiManager.SetScreen(CurrentScreen); if (Profile.connectionMode == ConnectionMode.ONLINE) Multiplayer.RefreshServerHealthAndPatch(); }
        public void ToggleHomeSettings() { ShowHomeSettings = !ShowHomeSettings; uiManager.SetScreen(CurrentScreen); }
        public void ReturnHome() { ShowHomeSettings = false; _garagePreview = null; raceManager.Cleanup(); BrowsingCarId = Profile.selectedCarId; ActiveClassFilter = SupercarCatalog.Get(Profile.selectedCarId).carClass; CurrentScreen = AppScreen.HOME; SyncShowroomCar(); uiManager.SetScreen(CurrentScreen); }
        public void SelectTrack(TrackId id) { Profile.selectedTrackId = id; _repository.SaveProfile(Profile); SyncShowroomCar(); uiManager.RefreshAllStatic(); }
        public void SelectMode(RaceMode mode) { Profile.selectedRaceMode = mode; _repository.SaveProfile(Profile); uiManager.RefreshAllStatic(); }
        public void QuickMatch() => Multiplayer.QuickMatch(Profile.selectedTrackId, Profile.selectedRaceMode);
        public void CreateRoom() => Multiplayer.CreateRoom(Profile.selectedTrackId, Profile.selectedRaceMode);

        public void ToggleConnectionMode()
        {
            Profile.connectionMode = Profile.connectionMode == ConnectionMode.ONLINE ? ConnectionMode.OFFLINE : ConnectionMode.ONLINE;
            _repository.SaveProfile(Profile);
            if (Profile.connectionMode == ConnectionMode.ONLINE) Multiplayer.RefreshServerHealthAndPatch();
            uiManager.RefreshAllStatic();
        }

        public void ToggleSound()
        {
            Profile.soundEnabled = !Profile.soundEnabled;
            audioSynth.muted = !Profile.soundEnabled;
            _repository.SaveProfile(Profile);
            uiManager.RefreshAllStatic();
        }

        public void CycleControlMode()
        {
            Profile.controlMode = (ControlMode)(((int)Profile.controlMode + 1) % 3);
            _repository.SaveProfile(Profile);
            uiManager.RefreshAllStatic();
            audioSynth.PlayChirp(820f, 0.05f);
        }

        public void LaunchSoloRace()
        {
            ShowHomeSettings = false;
            _garagePreview = null;
            if (!Profile.IsCarUnlocked(Profile.selectedCarId))
                Profile.selectedCarId = SupercarId.VEKTOR_88_GT;
            if (_showroomRoot != null) _showroomRoot.SetActive(false);
            var track = TrackCatalog.Get(Profile.selectedTrackId);
            var up = Profile.GetUpgrade(Profile.selectedCarId);
            var custom = Profile.GetCustomization(Profile.selectedCarId);
            CurrentScreen = AppScreen.RACING;
            ProceduralTrackBuilder.ApplyBiomeEnvironment(track.biome);
            raceManager.StartRace(track, Profile.selectedRaceMode, Profile.selectedCarId, up, custom, Profile.badge, OnRaceFinished);
            uiManager.SetScreen(CurrentScreen);
            audioSynth.PlayChirp(980f, 0.12f);
        }

        public void NextTrackRace()
        {
            var all = TrackCatalog.AllTracks;
            int idx = all.FindIndex(t => t.id == Profile.selectedTrackId);
            Profile.selectedTrackId = all[(idx + 1) % all.Count].id;
            _repository.SaveProfile(Profile);
            LaunchSoloRace();
        }

        public void PauseRace() { if (CurrentScreen == AppScreen.RACING) { CurrentScreen = AppScreen.PAUSED; uiManager.SetScreen(CurrentScreen); } }
        public void ResumeOrCloseSettings()
        {
            if (CurrentScreen == AppScreen.PAUSED) CurrentScreen = AppScreen.RACING;
            else ShowHomeSettings = false;
            uiManager.SetScreen(CurrentScreen);
        }

        private void OnRaceFinished(RaceResult res)
        {
            Profile.credits += res.coinsEarned;
            Profile.completedMissions++;
            Profile.SetTrackStars(res.trackId, res.starsEarned);
            res.isNewBest = Profile.UpdateBestTime(res.trackId, res.totalTimeMs);
            _repository.SaveProfile(Profile);
            if (Profile.connectionMode == ConnectionMode.ONLINE) Multiplayer.SubmitScore(res.trackId, res.totalTimeMs);

            CurrentScreen = AppScreen.RESULTS;
            audioSynth.PlayRaceFinish(res.playerRank <= 3);
            uiManager.ShowResults(res);
            uiManager.SetScreen(CurrentScreen);
            // Post-race ad: 10s must watch, then can skip
            StartAd(AdPlacementType.POST_MISSION_INTERSTITIAL, AdRewardTarget.PostMission());
        }

        // ---------------------------------------------------------------------
        // Garage Customizer (Live 3D Preview + Mandatory 30s / 60s Ad Unlocks)
        // ---------------------------------------------------------------------

        public void SelectPaint(int argb)
        {
            string pid = CosmeticCatalog.PaintIdForArgb(argb);
            bool unlocked = pid == null || Profile.unlockedCosmetics.Contains(pid);
            var baseC = (_garagePreview ?? Profile.GetCustomization(BrowsingCarId)).Clone();
            baseC.paintArgb = argb;
            if (unlocked) { Profile.SetCustomization(BrowsingCarId, baseC); _repository.SaveProfile(Profile); _garagePreview = null; }
            else _garagePreview = baseC;
            RealCarAssembler.ApplyCustomization(_showroomRig, baseC);
        }

        public void SelectWheel(WheelStyle style)
        {
            string id = CosmeticCatalog.WheelItemId(style);
            bool unlocked = Profile.unlockedCosmetics.Contains(id);
            var baseC = (_garagePreview ?? Profile.GetCustomization(BrowsingCarId)).Clone();
            baseC.wheelStyle = style;
            if (unlocked) { Profile.SetCustomization(BrowsingCarId, baseC); _repository.SaveProfile(Profile); _garagePreview = null; }
            else _garagePreview = baseC;
            SyncShowroomCar();
        }

        public void SelectDiffuser(DiffuserStyle style)
        {
            string id = CosmeticCatalog.DiffuserItemId(style);
            bool unlocked = Profile.unlockedCosmetics.Contains(id);
            var baseC = (_garagePreview ?? Profile.GetCustomization(BrowsingCarId)).Clone();
            baseC.diffuserStyle = style;
            if (unlocked) { Profile.SetCustomization(BrowsingCarId, baseC); _repository.SaveProfile(Profile); _garagePreview = null; }
            else _garagePreview = baseC;
            RealCarAssembler.ApplyCustomization(_showroomRig, baseC);
        }

        public void SelectLightKit(LightKitStyle style)
        {
            string id = CosmeticCatalog.LightItemId(style);
            bool unlocked = Profile.unlockedCosmetics.Contains(id);
            var baseC = (_garagePreview ?? Profile.GetCustomization(BrowsingCarId)).Clone();
            baseC.lightKitStyle = style;
            baseC.underglowArgb = CosmeticCatalog.UnderglowArgb(style);
            if (unlocked) { Profile.SetCustomization(BrowsingCarId, baseC); _repository.SaveProfile(Profile); _garagePreview = null; }
            else _garagePreview = baseC;
            RealCarAssembler.ApplyCustomization(_showroomRig, baseC);
        }

        /// <summary>
        /// Car performance upgrade ad: 30s must watch, then can skip &amp; claim (1 ad per +1 upgrade).
        /// </summary>
        public void UpgradeCurrentCar(int statIndex)
        {
            if (_activeAd != null || !Profile.IsCarUnlocked(BrowsingCarId)) return;
            var spec = SupercarCatalog.Get(BrowsingCarId);
            var u = Profile.GetUpgrade(BrowsingCarId);
            int lv = statIndex == 0 ? u.speedLevel : statIndex == 1 ? u.accelLevel : statIndex == 2 ? u.handlingLevel : u.nitroLevel;
            if (lv >= 5) return;
            int reqSec = EconomyMath.UpgradeAdDurationSec(spec.carClass, lv);
            StartAd(AdPlacementType.REWARDED_PURCHASE_30S,
                AdRewardTarget.UpgradeCarStat(BrowsingCarId, statIndex, reqSec));
        }

        public void UnlockOrSelectCar()
        {
            var spec = SupercarCatalog.Get(BrowsingCarId);
            if (Profile.IsCarUnlocked(BrowsingCarId))
            {
                Profile.selectedCarId = BrowsingCarId;
                _repository.SaveProfile(Profile);
            }
            else if (Profile.credits >= spec.unlockPrice)
            {
                Profile.credits -= spec.unlockPrice;
                Profile.UnlockCar(BrowsingCarId);
                Profile.ResetCarAdsWatched(BrowsingCarId);
                Profile.selectedCarId = BrowsingCarId;
                _repository.SaveProfile(Profile);
                audioSynth.PlayCarPurchased();
            }
            uiManager.RefreshAllStatic();
        }

        public void WatchAdForCurrentLockedCosmetic(CosmeticCategory cat)
        {
            if (_activeAd != null) return;
            var c = ActiveGarageCustomization;
            string itemId = cat == CosmeticCategory.PAINT ? CosmeticCatalog.PaintIdForArgb(c.paintArgb)
                : cat == CosmeticCategory.WHEELS ? CosmeticCatalog.WheelItemId(c.wheelStyle)
                : cat == CosmeticCategory.DIFFUSER ? CosmeticCatalog.DiffuserItemId(c.diffuserStyle)
                : CosmeticCatalog.LightItemId(c.lightKitStyle);
            if (string.IsNullOrEmpty(itemId)) return;
            int req = CosmeticCatalog.RequiredAdSecondsForItem(itemId);
            if (req <= 0) return;
            StartAd(req >= 60 ? AdPlacementType.REWARDED_PURCHASE_60S : AdPlacementType.REWARDED_PURCHASE_30S,
                AdRewardTarget.UnlockCosmetic(BrowsingCarId, cat, itemId, req));
        }

        public void WatchAdForCurrentSupercar()
        {
            if (_activeAd != null || Profile.IsCarUnlocked(BrowsingCarId)) return;
            var spec = SupercarCatalog.Get(BrowsingCarId);
            int reqSec = spec.unlockAdDurationSec >= 60 ? 60 : 30;
            StartAd(reqSec >= 60 ? AdPlacementType.REWARDED_PURCHASE_60S : AdPlacementType.REWARDED_PURCHASE_30S,
                AdRewardTarget.UnlockSupercar(BrowsingCarId, reqSec));
        }

        // ---------------------------------------------------------------------
        // Ad Playback Hooks
        // ---------------------------------------------------------------------

        public void ResetAllLocalData()
        {
            if (_repository != null)
                Profile = _repository.DeleteAllLocalData();
            else
                Profile = SecurityVault.CreateDefaultProfile();
            _garagePreview = null;
            BrowsingCarId = Profile.selectedCarId;
            ActiveClassFilter = SupercarCatalog.Get(Profile.selectedCarId).carClass;
            SyncShowroomCar();
            uiManager?.RefreshAllStatic();
            audioSynth?.PlayChirp(620f, 0.08f);
        }

        private void StartAd(AdPlacementType placement, AdRewardTarget target)
        {
            audioSynth.muted = true;
            _adSkipChimePlayed = false;

            AdEngineProvider chosenProvider = AdEngineProvider.GOOGLE_ADMOB;
            if (_dualAdEngine != null && _dualAdEngine.TryShowMediated(placement, (completed, servedBy) =>
            {
                if (completed)
                {
                    ApplyAdReward(target);
                }
                audioSynth.muted = !Profile.soundEnabled;
                PlayOutcomeSoundFor(target, completed);
                uiManager.RefreshAllStatic();
            }, out chosenProvider))
            {
                return;
            }
#if UNITY_EDITOR || DEVELOPMENT_BUILD
            if (_dualAdEngine != null) chosenProvider = _dualAdEngine.SelectWinnerFor(placement);
            var creative = _adAdapter.NextCreative(placement, chosenProvider);
            _activeAd = _adMachine.StartSession(placement, target, creative);
            uiManager.UpdateAdOverlay(_activeAd);
#else
            audioSynth.muted = !Profile.soundEnabled;
            uiManager?.ShowAdUnavailableNotice();
#endif
        }

        public void OnAdActionPressed()
        {
            if (_activeAd == null) return;
            if (_activeAd.canClaimReward)
            {
                var served = _activeAd.provider;
                var reward = _adMachine.ClaimReward(_activeAd.sessionId);
                if (reward != null)
                {
                    _dualAdEngine?.RecordImpression(served);
                    _adAdapter.OnAdCompleted(_activeAd.sessionId, _activeAd.placement);
                    ApplyAdReward(reward);
                    CloseAd();
                    PlayOutcomeSoundFor(reward, true);
                    return;
                }
                CloseAd();
            }
            else if (_activeAd.canSkip && _adMachine.TrySkip())
            {
                _dualAdEngine?.RecordImpression(_activeAd.provider);
                Profile.adsWatchedCount++;
                _repository.SaveProfile(Profile);
                CloseAd();
            }
        }

        private void PlayOutcomeSoundFor(AdRewardTarget reward, bool succeeded)
        {
            if (!succeeded || reward == null || audioSynth == null) return;
            if (reward.isCarUpgrade) audioSynth.PlayUpgradeSuccess();
            else if (reward.isSupercarUnlock && Profile.IsCarUnlocked(reward.carId)) audioSynth.PlayCarPurchased();
            else if (!reward.isPostMissionContinue) audioSynth.PlayChirp(1046f, 0.10f);
        }

        private void ApplyAdReward(AdRewardTarget reward)
        {
            Profile.adsWatchedCount++;
            if (reward.isCarUpgrade)
            {
                var u = Profile.GetUpgrade(reward.carId);
                if (reward.upgradeStatIndex == 0 && u.speedLevel < 5) u.speedLevel++;
                else if (reward.upgradeStatIndex == 1 && u.accelLevel < 5) u.accelLevel++;
                else if (reward.upgradeStatIndex == 2 && u.handlingLevel < 5) u.handlingLevel++;
                else if (reward.upgradeStatIndex == 3 && u.nitroLevel < 5) u.nitroLevel++;
            }
            else if (reward.isSupercarUnlock)
            {
                var spec = SupercarCatalog.Get(reward.carId);
                int watched = Profile.IncrementCarAdsWatched(reward.carId);
                if (watched >= spec.unlockAdCount)
                {
                    Profile.UnlockCar(reward.carId);
                    Profile.selectedCarId = reward.carId;
                    Profile.ResetCarAdsWatched(reward.carId);
                }
            }
            else if (!reward.isPostMissionContinue && !string.IsNullOrEmpty(reward.itemId))
            {
                if (!Profile.unlockedCosmetics.Contains(reward.itemId)) Profile.unlockedCosmetics.Add(reward.itemId);
                var c = Profile.GetCustomization(reward.carId).Clone();
                if (reward.category == CosmeticCategory.PAINT) { var p = CosmeticCatalog.PaintById(reward.itemId); if (p != null) c.paintArgb = p.argb; }
                else if (reward.category == CosmeticCategory.WHEELS) { var w = CosmeticCatalog.WheelFromId(reward.itemId); if (w.HasValue) c.wheelStyle = w.Value; }
                else if (reward.category == CosmeticCategory.DIFFUSER) { var d = CosmeticCatalog.DiffuserFromId(reward.itemId); if (d.HasValue) c.diffuserStyle = d.Value; }
                else { var l = CosmeticCatalog.LightKitFromId(reward.itemId); if (l.HasValue) { c.lightKitStyle = l.Value; c.underglowArgb = CosmeticCatalog.UnderglowArgb(l.Value); } }
                Profile.SetCustomization(reward.carId, c);
                _garagePreview = null;
            }
            _repository.SaveProfile(Profile);
            SyncShowroomCar();
        }

        public void OnAdRequestAbandon() { _activeAd = _adMachine.RequestAbandon(); uiManager.UpdateAdOverlay(_activeAd); }
        public void OnAdCancelAbandon() { _activeAd = _adMachine.CancelAbandon(); uiManager.UpdateAdOverlay(_activeAd); }
        public void OnAdConfirmAbandon() { _adMachine.ConfirmAbandon(); CloseAd(); }

        private void CloseAd()
        {
            _adMachine.Clear();
            _activeAd = null;
            uiManager.UpdateAdOverlay(null);
            uiManager.RefreshAllStatic();
            audioSynth.muted = !Profile.soundEnabled;
        }

        private void OnApplicationPause(bool paused)
        {
            if (_activeAd != null)
            {
                _activeAd = paused ? _adMachine.Pause() : _adMachine.Resume();
                uiManager.UpdateAdOverlay(_activeAd);
            }
        }
    }
}
