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
        public AppScreen CurrentScreen { get; private set; } = AppScreen.HOME;
        public SupercarId BrowsingCarId { get; private set; }
        public bool ShowHomeSettings { get; private set; }
        public bool ServerOnline => Multiplayer != null && Multiplayer.serverOnline;
        public SecurityStatus SecurityStatus { get; private set; }
        public AdSessionSnapshot ActiveAd => _activeAd;

        public CarCustomization ActiveGarageCustomization
        {
            get
            {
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
        private SupercarRigRefs _showroomRig;
        private int _nitroTapSeq;

        private void Awake()
        {
            Application.targetFrameRate = 60;
            _repository = new ProfileRepository();
            Profile = _repository.LoadProfile();
            BrowsingCarId = Profile.selectedCarId;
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
            var pedestal = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
            Destroy(pedestal.GetComponent<Collider>());
            pedestal.name = "Turntable";
            pedestal.transform.SetParent(_showroomRoot.transform, false);
            pedestal.transform.localPosition = new Vector3(0f, -0.15f, 0f);
            pedestal.transform.localScale = new Vector3(7.6f, 0.15f, 7.6f);
            pedestal.GetComponent<Renderer>().sharedMaterial = ProceduralSupercarBuilder.CreateCarMaterial(NitroPalette.Asphalt, NitroPalette.HeroCyan, 0, 0.72f, 0.50f);

            var floor = GameObject.CreatePrimitive(PrimitiveType.Plane);
            Destroy(floor.GetComponent<Collider>());
            floor.name = "ShowroomFloor";
            floor.transform.SetParent(_showroomRoot.transform, false);
            floor.transform.localPosition = new Vector3(0f, -0.32f, 0f);
            floor.transform.localScale = new Vector3(18f, 1f, 18f);
            floor.GetComponent<Renderer>().sharedMaterial = ProceduralSupercarBuilder.CreateCarMaterial(NitroPalette.DeepShadow, NitroPalette.Curb, 0, 0.65f, 0.35f);

            var ring = GameObject.CreatePrimitive(PrimitiveType.Cylinder);
            Destroy(ring.GetComponent<Collider>());
            ring.name = "ShowroomNeonRing";
            ring.transform.SetParent(_showroomRoot.transform, false);
            ring.transform.localPosition = new Vector3(0f, -0.22f, 0f);
            ring.transform.localScale = new Vector3(8.1f, 0.04f, 8.1f);
            ring.GetComponent<Renderer>().sharedMaterial = ProceduralSupercarBuilder.CreateEmissiveMaterial(NitroPalette.HeroCyan, NitroPalette.HeroCyan * 2.2f);
        }

        private void SyncShowroomCar()
        {
            if (_showroomRig != null) Destroy(_showroomRig.gameObject);
            if (_showroomRoot == null) return;
            _showroomRoot.SetActive(CurrentScreen == AppScreen.HOME || CurrentScreen == AppScreen.GARAGE || CurrentScreen == AppScreen.TRACK_SELECT || CurrentScreen == AppScreen.MULTIPLAYER_LOBBY);
            var custom = ActiveGarageCustomization;
            _showroomRig = ProceduralSupercarBuilder.BuildSupercar(BrowsingCarId, custom, _showroomRoot.transform);
            _showroomRig.transform.localPosition = Vector3.zero;
            ProceduralTrackBuilder.ApplyBiomeEnvironment(TrackCatalog.Get(Profile.selectedTrackId).biome);
        }

        // ---------------------------------------------------------------------
        // Public UI Hooks
        // ---------------------------------------------------------------------

        public void OnShowroomDrag(float dx, float dy) => cameraRig.SetShowroomDrag(dx, dy);
        public void TriggerNitro() { _nitroTapSeq++; audioSynth.PlayChirp(1180f, 0.07f); }
        public void CycleCamera() { cameraRig.CycleMode(); audioSynth.PlayChirp(680f, 0.05f); }

        public void PrevCar()
        {
            _garagePreview = null;
            BrowsingCarId = SupercarCatalog.Previous(BrowsingCarId);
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
            BrowsingCarId = SupercarCatalog.Next(BrowsingCarId);
            if (CurrentScreen == AppScreen.HOME && Profile.IsCarUnlocked(BrowsingCarId))
            {
                Profile.selectedCarId = BrowsingCarId;
                _repository.SaveProfile(Profile);
            }
            SyncShowroomCar();
            uiManager.RefreshAllStatic();
            audioSynth.PlayChirp(740f, 0.05f);
        }

        public void OpenGarage() { ShowHomeSettings = false; _garagePreview = null; CurrentScreen = AppScreen.GARAGE; uiManager.SetScreen(CurrentScreen); SyncShowroomCar(); }
        public void OpenTracks() { ShowHomeSettings = false; CurrentScreen = AppScreen.TRACK_SELECT; uiManager.SetScreen(CurrentScreen); }
        public void OpenLobby() { ShowHomeSettings = false; CurrentScreen = AppScreen.MULTIPLAYER_LOBBY; uiManager.SetScreen(CurrentScreen); if (Profile.connectionMode == ConnectionMode.ONLINE) Multiplayer.RefreshServerHealthAndPatch(); }
        public void ToggleHomeSettings() { ShowHomeSettings = !ShowHomeSettings; uiManager.SetScreen(CurrentScreen); }
        public void ReturnHome() { ShowHomeSettings = false; _garagePreview = null; raceManager.Cleanup(); BrowsingCarId = Profile.selectedCarId; CurrentScreen = AppScreen.HOME; SyncShowroomCar(); uiManager.SetScreen(CurrentScreen); }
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
        // Garage Customizer (Live 3D Preview + 30s / 60s Ad Unlocks)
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

        public void UpgradeCurrentCar(int statIndex)
        {
            if (!Profile.IsCarUnlocked(BrowsingCarId)) return;
            var spec = SupercarCatalog.Get(BrowsingCarId);
            var u = Profile.GetUpgrade(BrowsingCarId);
            int lv = statIndex == 0 ? u.speedLevel : statIndex == 1 ? u.accelLevel : statIndex == 2 ? u.handlingLevel : u.nitroLevel;
            if (lv >= 5) return;
            int cost = EconomyMath.UpgradeCost(spec.carClass, lv);
            if (Profile.credits < cost) return;
            Profile.credits -= cost;
            if (statIndex == 0) u.speedLevel++; else if (statIndex == 1) u.accelLevel++; else if (statIndex == 2) u.handlingLevel++; else u.nitroLevel++;
            _repository.SaveProfile(Profile);
            uiManager.RefreshAllStatic();
            audioSynth.PlayChirp(1050f, 0.08f);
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
                Profile.selectedCarId = BrowsingCarId;
                _repository.SaveProfile(Profile);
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
            StartAd(AdPlacementType.REWARDED_PURCHASE_60S, AdRewardTarget.UnlockSupercar(BrowsingCarId));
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
            if (reward.isSupercarUnlock)
            {
                Profile.UnlockCar(reward.carId);
                Profile.selectedCarId = reward.carId;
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
