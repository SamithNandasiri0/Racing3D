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
                    var hero = SupercarCatalog.Get(SupercarId.KOENIGSEGG_JESKO);
                    return new CarCustomization
                    {
                        paintArgb = unchecked((int)0xFFDCE3EC),
                        underglowArgb = unchecked((int)0xFF38BDF8),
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
        private IAdNetworkAdapter _adAdapter;
        private SecurityPatchManager _patchManager;
        private AdSessionSnapshot _activeAd;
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
            BrowsingCarId = SupercarId.KOENIGSEGG_JESKO; // Hero showcase on Landing page
            ActiveClassFilter = SupercarCatalog.Get(Profile.selectedCarId).carClass;
            CurrentScreen = AppScreen.LANDING;

            _adMachine = new AdSessionStateMachine();
            _adAdapter = new ContextualPrivacyAdAdapter();
            _patchManager = new SecurityPatchManager(SecurityPatchManager.DefaultPatchLevel);
            SecurityStatus = _patchManager.InitialStatus();

            if (mainCamera == null) mainCamera = Camera.main;
            if (cameraRig == null) cameraRig = gameObject.AddComponent<NitroCameraRig>();
            cameraRig.targetCamera = mainCamera;

            if (raceManager == null) raceManager = gameObject.AddComponent<RaceManager>();
            if (audioSynth == null) audioSynth = gameObject.AddComponent<ProceduralAudioSynth>();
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
                _activeAd = _adMachine.Tick();
                uiManager.UpdateAdOverlay(_activeAd);
                audioSynth.muted = true;
                return;
            }

            if (CurrentScreen == AppScreen.LANDING)
            {
                if (_showroomRig != null)
                    cameraRig.UpdateLanding(_showroomRig.transform, dt);
                return;
            }

            if (CurrentScreen == AppScreen.HOME || CurrentScreen == AppScreen.GARAGE || CurrentScreen == AppScreen.TRACK_SELECT || CurrentScreen == AppScreen.MULTIPLAYER_LOBBY)
            {
                if (_showroomRig != null)
                    cameraRig.UpdateShowroom(_showroomRig.transform, CurrentScreen == AppScreen.GARAGE, dt);
                audioSynth.speedRatio = 0.08f;
                audioSynth.rpmNormalized = 0.22f;
                audioSynth.isDrifting = false;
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
                    audioSynth.engineType = pc.spec.engineType;
                    audioSynth.speedRatio = Mathf.Clamp01(pc.speedKmh / 420f);
                    audioSynth.rpmNormalized = Mathf.Repeat(pc.speedKmh / 75f, 1f) * 0.85f + 0.15f;
                    audioSynth.isDrifting = pc.isDrifting;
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

            // Honed dark architectural concrete floor
            Material floorMat = new Material(Shader.Find("Universal Render Pipeline/Lit"));
            floorMat.SetTexture("_BaseMap", ProceduralTextureLibrary.ShowroomFloorAlbedo());
            floorMat.SetTexture("_BumpMap", ProceduralTextureLibrary.ShowroomFloorNormal());
            floorMat.SetTexture("_MetallicGlossMap", ProceduralTextureLibrary.ShowroomFloorMetallicSmoothness());
            floorMat.EnableKeyword("_NORMALMAP");
            floorMat.EnableKeyword("_METALLICSPECGLOSSMAP");
            floorMat.SetTextureScale("_BaseMap", new Vector2(10f, 10f));
            floorMat.SetTextureScale("_BumpMap", new Vector2(10f, 10f));
            floorMat.SetTextureScale("_MetallicGlossMap", new Vector2(10f, 10f));
            floorMat.SetColor("_BaseColor", Color.white);
            floorMat.SetFloat("_Smoothness", 0.72f);

            var floor = GameObject.CreatePrimitive(PrimitiveType.Plane);
            Destroy(floor.GetComponent<Collider>());
            floor.name = "ShowroomFloor";
            floor.transform.SetParent(_showroomRoot.transform, false);
            floor.transform.localPosition = new Vector3(0f, -0.14f, 0f);
            floor.transform.localScale = new Vector3(6f, 1f, 6f);
            floor.GetComponent<Renderer>().sharedMaterial = floorMat;

            // Sleek brushed dark slate turntable with brushed aluminum trim & subtle warm-white LED edge
            Material slateMat = ProceduralSupercarBuilder.CreateLitMaterial(new Color(0.065f, 0.072f, 0.088f), 0.78f, 0.25f);
            Material alumMat = ProceduralSupercarBuilder.CreateLitMaterial(new Color(0.58f, 0.62f, 0.68f), 0.85f, 0.90f);
            Material studioLedMat = ProceduralSupercarBuilder.CreateEmissiveMaterial(new Color(0.96f, 0.96f, 1.0f), new Color(0.92f, 0.95f, 1.0f) * 2.1f);
            Material wallMat = ProceduralSupercarBuilder.CreateLitMaterial(new Color(0.055f, 0.062f, 0.076f), 0.28f, 0.12f);
            Material columnMat = ProceduralSupercarBuilder.CreateLitMaterial(new Color(0.095f, 0.105f, 0.125f), 0.42f, 0.28f);

            var pedestal = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
            Destroy(pedestal.GetComponent<Collider>());
            pedestal.name = "Turntable";
            pedestal.transform.SetParent(_showroomRoot.transform, false);
            pedestal.transform.localPosition = new Vector3(0f, -0.05f, 0f);
            pedestal.transform.localScale = new Vector3(6.6f, 0.05f, 6.6f);
            pedestal.GetComponent<Renderer>().sharedMaterial = slateMat;

            var trimRing = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
            Destroy(trimRing.GetComponent<Collider>());
            trimRing.name = "TurntableTrim";
            trimRing.transform.SetParent(_showroomRoot.transform, false);
            trimRing.transform.localPosition = new Vector3(0f, -0.08f, 0f);
            trimRing.transform.localScale = new Vector3(6.78f, 0.03f, 6.78f);
            trimRing.GetComponent<Renderer>().sharedMaterial = alumMat;

            var ledRing = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
            Destroy(ledRing.GetComponent<Collider>());
            ledRing.name = "TurntableLed";
            ledRing.transform.SetParent(_showroomRoot.transform, false);
            ledRing.transform.localPosition = new Vector3(0f, -0.115f, 0f);
            ledRing.transform.localScale = new Vector3(6.90f, 0.012f, 6.90f);
            ledRing.GetComponent<Renderer>().sharedMaterial = ProceduralSupercarBuilder.CreateEmissiveMaterial(new Color(0.68f, 0.74f, 0.84f), new Color(0.55f, 0.65f, 0.82f) * 0.85f);

            // Architectural circular studio backdrop pillars (leaves sky/ceiling clean and moody)
            int cols = 12;
            for (int i = 0; i < cols; i++)
            {
                float ang = (i / (float)cols) * Mathf.PI * 2f;
                float r = 13.5f;
                var col = GameObject.CreatePrimitive(PrimitiveType.Cube);
                Destroy(col.GetComponent<Collider>());
                col.name = "StudioColumn_" + i;
                col.transform.SetParent(_showroomRoot.transform, false);
                col.transform.localPosition = new Vector3(Mathf.Sin(ang) * r, 3.6f, Mathf.Cos(ang) * r);
                col.transform.localRotation = Quaternion.Euler(0f, ang * Mathf.Rad2Deg, 0f);
                col.transform.localScale = new Vector3(1.1f, 7.6f, 0.7f);
                col.GetComponent<Renderer>().sharedMaterial = columnMat;
            }

            // Solid enclosed architectural studio walls (no backface cull gap to skybox!)
            float wallDist = 17.5f;
            for (int side = 0; side < 4; side++)
            {
                float ang = side * 90f;
                var w = GameObject.CreatePrimitive(PrimitiveType.Cube);
                Destroy(w.GetComponent<Collider>());
                w.name = "StudioWall_" + side;
                w.transform.SetParent(_showroomRoot.transform, false);
                w.transform.localPosition = Quaternion.Euler(0f, ang, 0f) * new Vector3(0f, 4.2f, wallDist);
                w.transform.localRotation = Quaternion.Euler(0f, ang, 0f);
                w.transform.localScale = new Vector3(36f, 9.2f, 0.8f);
                var mr = w.GetComponent<Renderer>();
                mr.sharedMaterial = wallMat;
                mr.shadowCastingMode = ShadowCastingMode.Off;
            }

            // Studio ceiling slab so reflections & upper framing read as a true enclosed showroom
            var ceil = GameObject.CreatePrimitive(PrimitiveType.Cube);
            Destroy(ceil.GetComponent<Collider>());
            ceil.name = "StudioCeiling";
            ceil.transform.SetParent(_showroomRoot.transform, false);
            ceil.transform.localPosition = new Vector3(0f, 5.2f, 0f);
            ceil.transform.localScale = new Vector3(36f, 0.4f, 36f);
            ceil.GetComponent<Renderer>().sharedMaterial = wallMat;

            // 3 Overhead automotive softbox light strips (create gorgeous reflections on curved car paint!)
            for (int i = -1; i <= 1; i++)
            {
                var panel = GameObject.CreatePrimitive(PrimitiveType.Cube);
                Destroy(panel.GetComponent<Collider>());
                panel.name = "SoftboxPanel_" + i;
                panel.transform.SetParent(_showroomRoot.transform, false);
                panel.transform.localPosition = new Vector3(i * 2.8f, 4.65f, 0f);
                panel.transform.localScale = new Vector3(0.95f, 0.08f, 8.2f);
                panel.GetComponent<Renderer>().sharedMaterial = studioLedMat;
            }

            // Bright balanced studio key, fill & rim lights
            var pt1 = new GameObject("StudioKeyPoint");
            pt1.transform.SetParent(_showroomRoot.transform, false);
            pt1.transform.localPosition = new Vector3(-4.2f, 3.8f, 4.2f);
            var l1 = pt1.AddComponent<Light>();
            l1.type = LightType.Point;
            l1.color = new Color(1.0f, 0.96f, 0.92f);
            l1.intensity = 65f;
            l1.range = 20f;

            var pt2 = new GameObject("StudioRimPoint");
            pt2.transform.SetParent(_showroomRoot.transform, false);
            pt2.transform.localPosition = new Vector3(4.5f, 3.0f, -4.0f);
            var l2 = pt2.AddComponent<Light>();
            l2.type = LightType.Point;
            l2.color = new Color(0.80f, 0.90f, 1.0f);
            l2.intensity = 50f;
            l2.range = 18f;

            var pt3 = new GameObject("StudioFrontFill");
            pt3.transform.SetParent(_showroomRoot.transform, false);
            pt3.transform.localPosition = new Vector3(2.8f, 2.2f, 5.4f);
            var l3 = pt3.AddComponent<Light>();
            l3.type = LightType.Point;
            l3.color = new Color(0.94f, 0.96f, 1.0f);
            l3.intensity = 42f;
            l3.range = 16f;

            // Real-time ReflectionProbe capturing overhead softboxes & studio columns onto car clearcoat
            var probeGo = new GameObject("ShowroomReflectionProbe");
            probeGo.transform.SetParent(_showroomRoot.transform, false);
            probeGo.transform.localPosition = new Vector3(0f, 1.35f, 0f);
            _showroomProbe = probeGo.AddComponent<ReflectionProbe>();
            _showroomProbe.mode = ReflectionProbeMode.Realtime;
            _showroomProbe.refreshMode = ReflectionProbeRefreshMode.ViaScripting;
            _showroomProbe.timeSlicingMode = ReflectionProbeTimeSlicingMode.NoTimeSlicing;
            _showroomProbe.resolution = 256;
            _showroomProbe.boxProjection = true;
            _showroomProbe.size = new Vector3(26f, 10f, 26f);
            _showroomProbe.intensity = 1.25f;
        }

        private void SyncShowroomCar()
        {
            if (_showroomRig != null) Destroy(_showroomRig.gameObject);
            if (_showroomRoot == null) return;
            bool inStudio = CurrentScreen == AppScreen.LANDING || CurrentScreen == AppScreen.HOME || CurrentScreen == AppScreen.GARAGE || CurrentScreen == AppScreen.TRACK_SELECT || CurrentScreen == AppScreen.MULTIPLAYER_LOBBY;
            _showroomRoot.SetActive(inStudio);
            if (!inStudio) return;

            var custom = ActiveGarageCustomization;
            _showroomRig = ProceduralSupercarBuilder.BuildSupercar(BrowsingCarId, custom, _showroomRoot.transform);
            _showroomRig.transform.localPosition = Vector3.zero;
            ProceduralTrackBuilder.ApplyBiomeEnvironment(TrackCatalog.Get(Profile.selectedTrackId).biome);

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

        public void LaunchSoloRace()
        {
            ShowHomeSettings = false;
            _garagePreview = null;
            if (!Profile.IsCarUnlocked(Profile.selectedCarId))
                Profile.selectedCarId = SupercarId.NISSAN_370Z_NISMO;
            if (_showroomRoot != null) _showroomRoot.SetActive(false);
            var track = TrackCatalog.Get(Profile.selectedTrackId);
            var up = Profile.GetUpgrade(Profile.selectedCarId);
            var custom = Profile.GetCustomization(Profile.selectedCarId);
            CurrentScreen = AppScreen.RACING;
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
            uiManager.ShowResults(res);
            uiManager.SetScreen(CurrentScreen);
            // Mandatory post-mission ad: skippable strictly after 10s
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
            ProceduralSupercarBuilder.ApplyCustomization(_showroomRig, baseC);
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
            ProceduralSupercarBuilder.ApplyCustomization(_showroomRig, baseC);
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
            ProceduralSupercarBuilder.ApplyCustomization(_showroomRig, baseC);
        }

        /// <summary>
        /// Mandatory non-skippable ad upgrade: 30s for standard upgrades, 60s for high-value Pro/Max levels.
        /// No free or points-bypass upgrade path exists.
        /// </summary>
        public void UpgradeCurrentCar(int statIndex)
        {
            if (_activeAd != null || !Profile.IsCarUnlocked(BrowsingCarId)) return;
            var spec = SupercarCatalog.Get(BrowsingCarId);
            var u = Profile.GetUpgrade(BrowsingCarId);
            int lv = statIndex == 0 ? u.speedLevel : statIndex == 1 ? u.accelLevel : statIndex == 2 ? u.handlingLevel : u.nitroLevel;
            if (lv >= 5) return;
            int reqSec = EconomyMath.UpgradeAdDurationSec(spec.carClass, lv);
            StartAd(reqSec >= 60 ? AdPlacementType.REWARDED_PURCHASE_60S : AdPlacementType.REWARDED_PURCHASE_30S,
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
                audioSynth.PlayChirp(1120f, 0.10f);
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

        private void StartAd(AdPlacementType placement, AdRewardTarget target)
        {
            audioSynth.muted = true;
            _activeAd = _adMachine.StartSession(placement, target, _adAdapter.NextCreative(placement));
            uiManager.UpdateAdOverlay(_activeAd);
        }

        public void OnAdActionPressed()
        {
            if (_activeAd == null) return;
            if (_activeAd.canClaimReward)
            {
                var reward = _adMachine.ClaimReward(_activeAd.sessionId);
                if (reward != null)
                {
                    _adAdapter.OnAdCompleted(_activeAd.sessionId, _activeAd.placement);
                    ApplyAdReward(reward);
                }
                CloseAd();
            }
            else if (_activeAd.isSkippable && _adMachine.TrySkip())
            {
                Profile.adsWatchedCount++;
                _repository.SaveProfile(Profile);
                CloseAd();
            }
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
