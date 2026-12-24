using System;
using System.Collections.Generic;
using NitroApex.Ads;
using NitroApex.Core;
using NitroApex.Physics;
using NitroApex.Security;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.InputSystem;
using UnityEngine.UI;

namespace NitroApex.UI
{
    public enum GarageTab
    {
        UPGRADE,
        PAINT,
        WHEELS,
        DIFFUSER,
        LIGHTS
    }

    public class NitroUIManager : MonoBehaviour
    {
        public GameBootstrap bootstrap;
        private Canvas _canvas;
        private Font _font;
        private RectTransform _root;

        private GameObject _landingPanel;
        private GameObject _homePanel;
        private GameObject _garagePanel;
        private GameObject _tracksPanel;
        private GameObject _lobbyPanel;
        private GameObject _hudPanel;
        private GameObject _pausePanel;
        private GameObject _resultsPanel;
        private GameObject _adPanel;

        // Home dynamic refs
        private Text _homeCredits, _homeStars, _homeMissions, _homeOnlineLabel;
        private Image _homeOnlineDot;
        private readonly Button[] _homeClassBtns = new Button[4];
        private readonly Text[] _homeClassCounts = new Text[4];
        private readonly Image[] _homeClassBars = new Image[4];
        private Text _homeCarClass, _homeCarName, _homeCarRank, _homeCarStatus;
        private readonly Image[] _homeStatFills = new Image[4];
        private readonly Text[] _homeStatVals = new Text[4];
        private GameObject _homeUnlockCard;
        private Text _homeUnlockPtsText, _homeUnlockAdText, _homeUnlockAdSub;
        private Button _homeUnlockPtsBtn;

        // Garage dynamic refs
        private Text _garageCredits, _garageCarName, _garageClass, _garageRank;
        private readonly Button[] _garageClassBtns = new Button[4];
        private readonly Image[] _garageClassBars = new Image[4];
        private RectTransform _garageItemsRow;
        private GameObject _garageAdUnlockBtn;
        private Text _garageAdUnlockLabel;
        private GameObject _garageCarAdBtn;
        private Text _garageCarAdLabel;
        private Text _garageCarActionLabel;
        private Button _garageCarActionBtn;
        private GarageTab _garageTab = GarageTab.UPGRADE;

        // Race / Ad / Pause / Results refs
        private Text _hudSpeed, _hudGear, _hudRank, _hudLap, _hudTime, _hudCountdown, _hudModeBadge, _hudStatusPillText;
        private GameObject _hudStatusPill;
        private Image _hudNitroFill, _hudRpmFill, _hudSpeedStreakL, _hudSpeedStreakR;
        private GameObject _hudSteerBtns, _hudSteerWheel;
        private RectTransform _hudWheelGraphic;
        private Text _pausePatchLabel, _pauseControlLabel;
        private Image _pauseShieldIcon;
        private Text _resultsRank, _resultsTime, _resultsCoins, _resultsStars, _resultsStats;
        private Text _lobbyStatus;
        private Text _adTimerText, _adCodeText, _adContextText, _adActionLabel, _adBadgeText;
        private Image _adProgressFill;
        private Button _adActionBtn, _adAbandonBtn;
        private GameObject _adForfeitModal;
        private GameObject _privacyPanel;
        private GameObject _privacyDeleteConfirm;
        private GameObject _adNoticePanel;
        private float _adNoticeTimer;

        // Touch/press state read by GameBootstrap
        public bool touchLeftHeld;
        public bool touchRightHeld;
        public bool touchDriftHeld;
        public float wheelSteerValue;
        private bool _wheelHeld;

        private Vector2 _dragPrev;
        private bool _dragging;

        public void Initialize(GameBootstrap owner, Camera uiCamera)
        {
            bootstrap = owner;
            _font = Resources.GetBuiltinResource<Font>("LegacyRuntime.ttf");
            if (_font == null) _font = Font.CreateDynamicFontFromOSFont("Arial", 24);

            var canvasGo = new GameObject("NitroCanvas");
            canvasGo.transform.SetParent(transform, false);
            _canvas = canvasGo.AddComponent<Canvas>();
            _canvas.renderMode = RenderMode.ScreenSpaceCamera;
            _canvas.worldCamera = uiCamera;
            _canvas.planeDistance = 1.0f;
            _canvas.sortingOrder = 10;

            var scaler = canvasGo.AddComponent<CanvasScaler>();
            scaler.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize;
            scaler.referenceResolution = new Vector2(1920, 1080);
            scaler.matchWidthOrHeight = 0.5f;
            canvasGo.AddComponent<GraphicRaycaster>();
            _root = canvasGo.GetComponent<RectTransform>();

            BuildLandingPanel();
            BuildHomePanel();
            BuildGaragePanel();
            BuildTracksPanel();
            BuildLobbyPanel();
            BuildHudPanel();
            BuildPausePanel();
            BuildResultsPanel();
            BuildAdPanel();
            BuildPrivacyPanel();
            BuildAdNoticeBanner();
            SetScreen(AppScreen.LANDING);
        }

        public void SetGarageTab(GarageTab tab)
        {
            _garageTab = tab;
            if (_garageItemsRow != null) RebuildGarageItems();
        }

        private void Update()
        {
            if (bootstrap == null) return;
            if (_adNoticePanel != null && _adNoticePanel.activeSelf)
            {
                _adNoticeTimer -= Time.unscaledDeltaTime;
                if (_adNoticeTimer <= 0f) _adNoticePanel.SetActive(false);
            }
            var screen = bootstrap.CurrentScreen;
            if ((screen == AppScreen.HOME || screen == AppScreen.GARAGE) && bootstrap.ActiveAd == null)
            {
                var ptr = Pointer.current;
                if (ptr != null)
                {
                    if (ptr.press.wasPressedThisFrame)
                    {
                        _dragging = EventSystem.current == null || !EventSystem.current.IsPointerOverGameObject();
                        _dragPrev = ptr.position.ReadValue();
                    }
                    else if (ptr.press.isPressed && _dragging)
                    {
                        Vector2 cur = ptr.position.ReadValue();
                        Vector2 delta = cur - _dragPrev;
                        _dragPrev = cur;
                        bootstrap.OnShowroomDrag(delta.x, delta.y);
                    }
                    else if (ptr.press.wasReleasedThisFrame)
                    {
                        _dragging = false;
                    }
                }
            }
        }

        public void SetScreen(AppScreen screen)
        {
            _landingPanel.SetActive(screen == AppScreen.LANDING);
            _homePanel.SetActive(screen == AppScreen.HOME);
            _garagePanel.SetActive(screen == AppScreen.GARAGE);
            _tracksPanel.SetActive(screen == AppScreen.TRACK_SELECT);
            _lobbyPanel.SetActive(screen == AppScreen.MULTIPLAYER_LOBBY);
            _hudPanel.SetActive(screen == AppScreen.RACING);
            _pausePanel.SetActive(screen == AppScreen.PAUSED || (screen == AppScreen.HOME && bootstrap.ShowHomeSettings));
            _resultsPanel.SetActive(screen == AppScreen.RESULTS);
            RefreshAllStatic();
        }

        public void RefreshAllStatic()
        {
            if (bootstrap == null || bootstrap.Profile == null) return;
            var p = bootstrap.Profile;
            var car = SupercarCatalog.Get(bootstrap.BrowsingCarId);
            var up = p.GetUpgrade(car.id);
            Color clsCol = EconomyMath.ClassColor(car.carClass);
            bool unlocked = p.IsCarUnlocked(car.id);
            int watched = p.GetCarAdsWatched(car.id);

            // Top bar
            _homeCredits.text = p.credits.ToString("N0") + " PTS";
            _homeStars.text = p.TotalStars() + "/18";
            _homeMissions.text = p.completedMissions.ToString();
            bool online = p.connectionMode == ConnectionMode.ONLINE;
            _homeOnlineLabel.text = online ? "ON" : "OFF";
            _homeOnlineDot.color = online ? (bootstrap.ServerOnline ? NitroPalette.Emerald : NitroPalette.RaceRed) : NitroPalette.NitroAmber;

            // Update 4 Class tabs on Home & Garage
            for (int i = 0; i < 4; i++)
            {
                CarClass c = (CarClass)i;
                var list = SupercarCatalog.GetByClass(c);
                int owned = 0;
                for (int k = 0; k < list.Count; k++) if (p.IsCarUnlocked(list[k].id)) owned++;
                bool active = (bootstrap.ActiveClassFilter == c);
                Color cc = EconomyMath.ClassColor(c);

                if (_homeClassCounts[i] != null) _homeClassCounts[i].text = owned + "/" + list.Count;
                if (_homeClassBars[i] != null) _homeClassBars[i].color = active ? cc : new Color(cc.r, cc.g, cc.b, 0.25f);
                if (_homeClassBtns[i] != null) _homeClassBtns[i].GetComponent<Image>().color = active ? new Color(cc.r * 0.35f, cc.g * 0.35f, cc.b * 0.35f, 0.90f) : new Color(0.04f, 0.055f, 0.085f, 0.86f);

                if (_garageClassBars[i] != null) _garageClassBars[i].color = active ? cc : new Color(cc.r, cc.g, cc.b, 0.25f);
                if (_garageClassBtns[i] != null) _garageClassBtns[i].GetComponent<Image>().color = active ? new Color(cc.r * 0.35f, cc.g * 0.35f, cc.b * 0.35f, 0.90f) : new Color(0.04f, 0.055f, 0.085f, 0.86f);
            }

            // Home Performance Spec Card
            _homeCarClass.text = car.carClass.ToString();
            _homeCarClass.color = clsCol;
            _homeCarName.text = car.displayName.ToUpperInvariant();
            _homeCarRank.text = "RANK " + car.PerformanceRank(up);
            _homeCarStatus.text = unlocked ? (p.selectedCarId == car.id ? "EQUIPPED" : "OWNED") : "LOCKED";
            _homeCarStatus.color = unlocked ? (p.selectedCarId == car.id ? NitroPalette.Emerald : clsCol) : NitroPalette.NitroAmber;

            float spd = car.EffectiveTopSpeedKmh(up);
            float acc = car.EffectiveAccel(up);
            float hnd = car.EffectiveHandling(up);
            float nos = car.EffectiveNitro(up);
            _homeStatVals[0].text = Mathf.RoundToInt(spd) + " KM/H";
            _homeStatVals[1].text = Mathf.RoundToInt(acc).ToString();
            _homeStatVals[2].text = Mathf.RoundToInt(hnd).ToString();
            _homeStatVals[3].text = Mathf.RoundToInt(nos).ToString();
            _homeStatFills[0].fillAmount = Mathf.Clamp01(spd / 520f);
            _homeStatFills[1].fillAmount = Mathf.Clamp01(acc / 120f);
            _homeStatFills[2].fillAmount = Mathf.Clamp01(hnd / 120f);
            _homeStatFills[3].fillAmount = Mathf.Clamp01(nos / 120f);
            for (int i = 0; i < 4; i++) _homeStatFills[i].color = clsCol;

            // Home Unlock Card for locked cars (Points OR value-scaled non-skippable ads)
            _homeUnlockCard.SetActive(!unlocked);
            if (!unlocked)
            {
                bool canAfford = p.credits >= car.unlockPrice;
                _homeUnlockPtsText.text = car.unlockPrice.ToString("N0") + " PTS";
                _homeUnlockPtsBtn.interactable = canAfford;
                _homeUnlockPtsBtn.GetComponent<Image>().color = canAfford
                    ? new Color(NitroPalette.Emerald.r, NitroPalette.Emerald.g, NitroPalette.Emerald.b, 0.34f)
                    : new Color(0.18f, 0.20f, 0.25f, 0.72f);
                _homeUnlockAdText.text = "BUY • AD " + car.unlockAdDurationSec + "s";
                _homeUnlockAdSub.text = watched + " / " + car.unlockAdCount + (car.unlockAdCount == 1 ? " AD WATCHED" : " ADS WATCHED");
            }

            // Garage Header & Unlock/Equip row
            _garageCredits.text = p.credits.ToString("N0") + " PTS";
            _garageCarName.text = car.displayName.ToUpperInvariant();
            _garageClass.text = car.carClass.ToString();
            _garageClass.color = clsCol;
            _garageRank.text = "RANK " + car.PerformanceRank(up);
            _garageCarAdBtn.SetActive(!unlocked);
            if (!unlocked)
            {
                bool canAfford = p.credits >= car.unlockPrice;
                _garageCarActionLabel.text = car.unlockPrice.ToString("N0") + " PTS";
                _garageCarActionBtn.interactable = canAfford;
                _garageCarAdLabel.text = "BUY " + car.unlockAdDurationSec + "s (" + watched + "/" + car.unlockAdCount + ")";
            }
            else
            {
                _garageCarActionBtn.interactable = true;
                _garageCarActionLabel.text = p.selectedCarId == car.id ? "EQUIPPED" : "SELECT";
            }
            RebuildGarageItems();

            // Security Patch Badge & Control Mode label
            var sec = bootstrap.SecurityStatus;
            Color shieldCol = sec.updateRequired ? NitroPalette.RaceRed : sec.updateRecommended ? NitroPalette.NitroAmber : NitroPalette.Emerald;
            _pausePatchLabel.text = sec.localPatchLevel;
            _pausePatchLabel.color = shieldCol;
            _pauseShieldIcon.color = shieldCol;
            if (_pauseControlLabel != null)
            {
                _pauseControlLabel.text = p.controlMode == ControlMode.TILT_GYRO ? "GYRO"
                    : p.controlMode == ControlMode.STEERING_WHEEL ? "WHEEL"
                    : "TOUCH";
            }
            if (_hudSteerBtns != null) _hudSteerBtns.SetActive(p.controlMode == ControlMode.TOUCH_STEER);
            if (_hudSteerWheel != null) _hudSteerWheel.SetActive(p.controlMode == ControlMode.STEERING_WHEEL);

            if (bootstrap.Multiplayer != null)
                _lobbyStatus.text = bootstrap.Multiplayer.lobby.statusCode + "  |  " + (online ? "ONLINE" : "LAN");
        }

        public void UpdateHud(RaceManager race)
        {
            if (race == null || race.playerCar == null) return;
            var car = race.playerCar;
            _hudSpeed.text = Mathf.RoundToInt(car.speedKmh).ToString();
            if (_hudGear != null) _hudGear.text = "G" + car.currentGear;
            if (_hudRpmFill != null)
            {
                _hudRpmFill.fillAmount = Mathf.Lerp(_hudRpmFill.fillAmount, Mathf.Clamp01(car.rpmNormalized), Time.unscaledDeltaTime * 14f);
                _hudRpmFill.color = car.rpmNormalized > 0.85f ? NitroPalette.RaceRed : car.rpmNormalized > 0.65f ? NitroPalette.NitroAmber : NitroPalette.Emerald;
            }
            if (_hudWheelGraphic != null)
                _hudWheelGraphic.localRotation = Quaternion.Euler(0f, 0f, -wheelSteerValue * 72f);
            _hudRank.text = "P" + car.rank + "/" + race.allCars.Count;
            _hudLap.text = "L" + Mathf.Min(car.lap, race.currentTrack.defaultLaps) + "/" + race.currentTrack.defaultLaps;
            _hudTime.text = FormatTime(race.raceTimeSec);
            _hudModeBadge.text = race.currentMode == RaceMode.ELIMINATION ? "ELIM" : race.currentMode == RaceMode.TIME_ATTACK ? "TIME" : race.currentTrack.code;
            _hudCountdown.text = race.phase == RacePhase.COUNTDOWN ? (race.countdownNumber > 0 ? race.countdownNumber.ToString() : "GO!") : "";
            _hudNitroFill.fillAmount = Mathf.Lerp(_hudNitroFill.fillAmount, car.nitroLevel, Time.unscaledDeltaTime * 12f);
            _hudNitroFill.color = car.nitroStage == NitroStage.SHOCKWAVE ? NitroPalette.ShockwaveViolet
                : car.nitroStage == NitroStage.PERFECT ? NitroPalette.NitroAmber
                : car.inPerfectZone ? NitroPalette.AcidGreen
                : NitroPalette.NeonCyan;

            // Contextual status pill (STUNT / SHOCKWAVE / SLIPSTREAM / DRIFT)
            if (_hudStatusPill != null && _hudStatusPillText != null)
            {
                string label = null;
                Color pillCol = NitroPalette.NeonCyan;
                if (car.activeStunt360) { label = "360° AIR STUNT"; pillCol = NitroPalette.NitroAmber; }
                else if (car.nitroStage == NitroStage.SHOCKWAVE) { label = "SHOCKWAVE"; pillCol = NitroPalette.ShockwaveViolet; }
                else if (car.slipstreamFactor > 0.16f) { label = "SLIPSTREAM"; pillCol = NitroPalette.Emerald; }
                else if (car.isDrifting) { label = "DRIFT"; pillCol = NitroPalette.FromHex(0x38BDF8); }

                _hudStatusPill.SetActive(label != null);
                if (label != null)
                {
                    _hudStatusPillText.text = label;
                    _hudStatusPillText.color = pillCol;
                }
            }

            // Peripheral speed-streak edge glow bars above 260 km/h or during Nitro
            float streakAlpha = Mathf.Clamp01((car.speedKmh - 260f) / 160f) * 0.18f
                + (car.nitroStage != NitroStage.NONE ? 0.14f : 0f);
            Color sc = car.nitroStage == NitroStage.SHOCKWAVE ? NitroPalette.ShockwaveViolet
                : car.nitroStage == NitroStage.PERFECT ? NitroPalette.NitroAmber
                : NitroPalette.NeonCyan;
            if (_hudSpeedStreakL != null) _hudSpeedStreakL.color = new Color(sc.r, sc.g, sc.b, streakAlpha);
            if (_hudSpeedStreakR != null) _hudSpeedStreakR.color = new Color(sc.r, sc.g, sc.b, streakAlpha);
        }

        public void ShowResults(RaceResult res)
        {
            if (res == null) return;
            _resultsRank.text = "P" + res.playerRank;
            _resultsRank.color = res.playerRank == 1 ? NitroPalette.GoldStar : res.playerRank <= 3 ? NitroPalette.Emerald : NitroPalette.PureWhite;
            _resultsTime.text = FormatTime(res.totalTimeMs / 1000f);
            _resultsCoins.text = "+" + res.coinsEarned.ToString("N0") + " PTS";
            _resultsStars.text = res.starsEarned + "/3 ★";
            _resultsStats.text = "KO " + res.takedowns + "  •  STUNT " + res.stunts;
        }

        public void UpdateAdOverlay(AdSessionSnapshot snap)
        {
            if (snap == null)
            {
                _adPanel.SetActive(false);
                return;
            }
            _adPanel.SetActive(true);
            _adCodeText.text = snap.creative != null ? snap.creative.code : "NITRO-AD";
            _adCodeText.color = snap.creative != null ? snap.creative.accent : NitroPalette.NeonCyan;

            string engineLabel = DualAdMediationEngine.DisplayLabel(snap.provider);
            if (snap.target != null && snap.target.isCarUpgrade)
            {
                string[] names = { "TOP SPEED", "ACCELERATION", "HANDLING", "NITRO BOOST" };
                string nm = names[Mathf.Clamp(snap.target.upgradeStatIndex, 0, 3)];
                _adContextText.text = "UPGRADE: " + SupercarCatalog.Get(snap.target.carId).shortCode + " " + nm + "  (1 AD = +1 LV)";
                _adBadgeText.text = engineLabel + " • 30s WATCH THEN SKIP";
            }
            else if (snap.target != null && snap.target.isSupercarUnlock)
            {
                var spec = SupercarCatalog.Get(snap.target.carId);
                int w = bootstrap.Profile.GetCarAdsWatched(snap.target.carId) + 1;
                _adContextText.text = "BUY " + spec.displayName.ToUpperInvariant() + "  (" + w + " / " + spec.unlockAdCount + ")";
                _adBadgeText.text = engineLabel + " • 60s WATCH THEN SKIP";
            }
            else if (snap.target != null && snap.target.isPostMissionContinue)
            {
                _adContextText.text = "POST-RACE SPONSOR";
                _adBadgeText.text = engineLabel + " • 10s WATCH THEN SKIP";
            }
            else
            {
                _adContextText.text = "CUSTOMIZATION UNLOCK";
                _adBadgeText.text = engineLabel + " • " + snap.target.requiredSeconds + "s WATCH THEN SKIP";
            }

            long mustWatch = snap.skipUnlockMs > 0 ? snap.skipUnlockMs : snap.totalDurationMs;
            float prog = mustWatch > 0 ? Mathf.Clamp01(snap.watchedMs / (float)mustWatch) : 0f;
            _adProgressFill.fillAmount = prog;
            _adProgressFill.color = snap.placement == AdPlacementType.REWARDED_PURCHASE_60S ? NitroPalette.ShockwaveViolet
                : snap.placement == AdPlacementType.REWARDED_PURCHASE_30S ? NitroPalette.NitroAmber
                : NitroPalette.HeroCyan;

            if (snap.canClaimReward)
            {
                _adTimerText.text = "READY";
                _adActionLabel.text = snap.remainingTotalSec > 0 ? "SKIP & CLAIM ▸" : "CLAIM";
                _adActionBtn.interactable = true;
                _adActionBtn.GetComponent<Image>().color = NitroPalette.Emerald;
            }
            else if (snap.canSkip)
            {
                _adTimerText.text = "READY";
                _adActionLabel.text = "SKIP ▸";
                _adActionBtn.interactable = true;
                _adActionBtn.GetComponent<Image>().color = NitroPalette.Emerald;
            }
            else
            {
                int secLeft = Mathf.Max(1, snap.remainingToSkipSec);
                _adTimerText.text = secLeft + "s";
                _adActionLabel.text = "SKIP IN " + secLeft + "s";
                _adActionBtn.interactable = false;
                _adActionBtn.GetComponent<Image>().color = NitroPalette.Curb;
            }

            bool isRewarded = snap.target != null && !snap.target.isPostMissionContinue;
            _adAbandonBtn.gameObject.SetActive(isRewarded && !snap.canSkip && !snap.canClaimReward);
            _adForfeitModal.SetActive(snap.showForfeitConfirm);
        }

        // ---------------------------------------------------------------------
        // Cinematic Landing Page
        // ---------------------------------------------------------------------

        private void BuildLandingPanel()
        {
            _landingPanel = CreateFullRect("LandingPanel", _root);

            // Clean bottom dark scrim so lower typography pops while hero 3D supercar shines unobstructed
            var scrim = CreateBoxImage(_landingPanel.transform, new Color(0.015f, 0.02f, 0.032f, 0.86f),
                new Vector2(0f, 0f), new Vector2(1f, 0f), Vector2.zero, new Vector2(0f, 250f));
            scrim.GetComponent<RectTransform>().offsetMin = Vector2.zero;
            scrim.GetComponent<RectTransform>().offsetMax = new Vector2(0f, 250f);

            // Top-left minimal motorsport badge
            var topTag = CreateGlassBox("LandingTag", _landingPanel.transform, new Vector2(0, 1), new Vector2(0, 1), new Vector2(44, -36), new Vector2(280, 48));
            CreateText(topTag.transform, "APEX MOTORSPORT", 18, new Color(0.84f, 0.88f, 0.94f), Vector2.zero, new Vector2(260, 40), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);

            // Hero Title & crimson accent bar bottom-left
            CreateText(_landingPanel.transform, "NITRO APEX 3D", 78, Color.white, new Vector2(56, 134), new Vector2(920, 96), TextAnchor.MiddleLeft, AnchorPresets.BottomLeft);
            CreateBoxImage(_landingPanel.transform, NitroPalette.FromHex(0xEF4444), new Vector2(0, 0), new Vector2(0, 0), new Vector2(58, 122), new Vector2(220, 6));
            CreateText(_landingPanel.transform, "4 CLASSES  •  16 SUPERCARS  •  6 GLOBAL CIRCUITS", 22, new Color(0.76f, 0.82f, 0.90f), new Vector2(58, 66), new Vector2(760, 40), TextAnchor.MiddleLeft, AnchorPresets.BottomLeft);

            // Privacy shield pill bottom-left edge
            var shield = CreateRow(_landingPanel.transform, "LandingShield", new Vector2(0, 0), new Vector2(0, 0), new Vector2(56, 22), new Vector2(560, 32), 8);
            shield.GetComponent<HorizontalLayoutGroup>().childAlignment = TextAnchor.MiddleLeft;
            AddIcon(shield.transform, NitroIconId.Shield, NitroPalette.Emerald, Vector2.zero, new Vector2(20, 20), AnchorPresets.MiddleLeft);
            CreateText(shield.transform, "GOOGLE ADMOB + UNITY ADS  •  ZERO TRACKING  •  " + SecurityPatchManager.DefaultPatchLevel, 15, new Color(0.68f, 0.78f, 0.86f), Vector2.zero, new Vector2(560, 28), TextAnchor.MiddleLeft, AnchorPresets.MiddleLeft);

            // Primary high-contrast CTA button bottom-right
            var enterBtn = CreateIconButton(_landingPanel.transform, NitroIconId.Play, Color.white, "ENTER SHOWROOM", () => bootstrap.EnterHomeFromLanding(),
                new Vector2(390, 92), AnchorPresets.BottomRight, new Vector2(-56, 92));
            enterBtn.GetComponent<Image>().color = NitroPalette.FromHex(0xDC2626);
            var enterTxt = enterBtn.GetComponentInChildren<Text>();
            if (enterTxt != null) { enterTxt.fontSize = 24; enterTxt.color = Color.white; }
        }

        // ---------------------------------------------------------------------
        // Upgraded Class-Segmented Home Screen
        // ---------------------------------------------------------------------

        private void BuildHomePanel()
        {
            _homePanel = CreateFullRect("HomePanel", _root);

            // Top Left: Points / Stars / Missions
            var topLeft = CreateGlassBox("TopLeft", _homePanel.transform, new Vector2(0, 1), new Vector2(0, 1), new Vector2(24, -22), new Vector2(440, 66));
            AddIcon(topLeft.transform, NitroIconId.Coin, NitroPalette.NitroAmber, new Vector2(18, 0), new Vector2(30, 30), AnchorPresets.MiddleLeft);
            _homeCredits = CreateText(topLeft.transform, "500 PTS", 24, NitroPalette.NitroAmber, new Vector2(56, 0), new Vector2(185, 44), TextAnchor.MiddleLeft, AnchorPresets.MiddleLeft);
            AddIcon(topLeft.transform, NitroIconId.Star, NitroPalette.GoldStar, new Vector2(246, 0), new Vector2(24, 24), AnchorPresets.MiddleLeft);
            _homeStars = CreateText(topLeft.transform, "0/18", 20, NitroPalette.GoldStar, new Vector2(276, 0), new Vector2(76, 38), TextAnchor.MiddleLeft, AnchorPresets.MiddleLeft);
            _homeMissions = CreateText(topLeft.transform, "0", 20, NitroPalette.FromHex(0x38BDF8), new Vector2(360, 0), new Vector2(56, 38), TextAnchor.MiddleLeft, AnchorPresets.MiddleLeft);

            // Top Center: 4 Class Selector Tabs (CLASS D, C, B, A)
            var classRow = CreateRow(_homePanel.transform, "ClassTabs", new Vector2(0.5f, 1), new Vector2(0.5f, 1), new Vector2(0, -22), new Vector2(640, 66), 10);
            for (int i = 0; i < 4; i++)
            {
                CarClass cls = (CarClass)i;
                Color cc = EconomyMath.ClassColor(cls);
                var go = new GameObject("Class_" + cls);
                go.transform.SetParent(classRow.transform, false);
                var img = go.AddComponent<Image>();
                img.sprite = ProceduralIconFactory.RoundedPanel();
                img.type = Image.Type.Sliced;
                img.color = new Color(0.06f, 0.08f, 0.11f, 0.72f);
                var btn = go.AddComponent<Button>();
                btn.targetGraphic = img;
                btn.onClick.AddListener(() => bootstrap.SelectCarClass(cls));
                go.GetComponent<RectTransform>().sizeDelta = new Vector2(150, 64);

                CreateText(go.transform, "CLASS " + cls, 18, cc, new Vector2(0, 10), new Vector2(140, 28), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
                _homeClassCounts[i] = CreateText(go.transform, "0/4", 15, new Color(0.80f, 0.85f, 0.92f), new Vector2(0, -14), new Vector2(140, 22), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
                _homeClassBars[i] = CreateBoxImage(go.transform, cc, new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 4), new Vector2(118, 4)).GetComponent<Image>();
                _homeClassBtns[i] = btn;
            }

            // Top Right: Connection / Audio / Settings
            var topRight = CreateRow(_homePanel.transform, "TopRight", new Vector2(1, 1), new Vector2(1, 1), new Vector2(-24, -22), new Vector2(300, 66), 10);
            var netBtn = CreateIconButton(topRight.transform, NitroIconId.Online, NitroPalette.FromHex(0x38BDF8), "OFF", () => bootstrap.ToggleConnectionMode(), new Vector2(124, 62));
            _homeOnlineLabel = netBtn.GetComponentInChildren<Text>();
            _homeOnlineDot = AddDot(netBtn.transform, NitroPalette.NitroAmber, new Vector2(102, -14));
            CreateIconButton(topRight.transform, NitroIconId.SoundOn, NitroPalette.PureWhite, "", () => bootstrap.ToggleSound(), new Vector2(62, 62));
            CreateIconButton(topRight.transform, NitroIconId.Settings, NitroPalette.FromHex(0x38BDF8), "", () => bootstrap.ToggleHomeSettings(), new Vector2(62, 62));

            // Left Performance Spec Card
            var specCard = CreateGlassBox("SpecCard", _homePanel.transform, new Vector2(0, 0.5f), new Vector2(0, 0.5f), new Vector2(24, 24), new Vector2(348, 326));
            _homeCarClass = CreateText(specCard.transform, "D", 44, NitroPalette.FromHex(0x38BDF8), new Vector2(20, -18), new Vector2(54, 52), TextAnchor.MiddleCenter, AnchorPresets.TopLeft);
            _homeCarName = CreateText(specCard.transform, "VEKTOR 88 GT", 19, Color.white, new Vector2(82, -20), new Vector2(246, 30), TextAnchor.MiddleLeft, AnchorPresets.TopLeft);
            _homeCarRank = CreateText(specCard.transform, "RANK 1180", 16, new Color(0.75f, 0.82f, 0.90f), new Vector2(82, -48), new Vector2(150, 22), TextAnchor.MiddleLeft, AnchorPresets.TopLeft);
            _homeCarStatus = CreateText(specCard.transform, "EQUIPPED", 14, NitroPalette.Emerald, new Vector2(218, -48), new Vector2(110, 22), TextAnchor.MiddleRight, AnchorPresets.TopLeft);

            string[] sLabels = { "SPEED", "ACCEL", "HANDLING", "NITRO" };
            for (int i = 0; i < 4; i++)
            {
                float y = -98f - i * 54f;
                CreateText(specCard.transform, sLabels[i], 14, new Color(0.74f, 0.80f, 0.88f), new Vector2(22, y), new Vector2(120, 20), TextAnchor.MiddleLeft, AnchorPresets.TopLeft);
                _homeStatVals[i] = CreateText(specCard.transform, "0", 15, Color.white, new Vector2(170, y), new Vector2(154, 20), TextAnchor.MiddleRight, AnchorPresets.TopLeft);
                var track = CreateBoxImage(specCard.transform, new Color(0.14f, 0.17f, 0.22f, 0.95f), new Vector2(0, 1), new Vector2(0, 1), new Vector2(22, y - 24f), new Vector2(302, 12));
                var fillGo = new GameObject("Fill_" + i);
                fillGo.transform.SetParent(track.transform, false);
                var fi = fillGo.AddComponent<Image>();
                fi.sprite = ProceduralIconFactory.RoundedPanel();
                fi.type = Image.Type.Filled;
                fi.fillMethod = Image.FillMethod.Horizontal;
                fi.color = NitroPalette.FromHex(0x38BDF8);
                Stretch(fillGo.GetComponent<RectTransform>());
                _homeStatFills[i] = fi;
            }

            // Right Unlock Card (Points OR value-scaled non-skippable ads — shown when browsing a locked car)
            _homeUnlockCard = CreateGlassBox("UnlockCard", _homePanel.transform, new Vector2(1, 0.5f), new Vector2(1, 0.5f), new Vector2(-24, 24), new Vector2(328, 224));
            CreateText(_homeUnlockCard.transform, "UNLOCK VEHICLE", 16, new Color(0.78f, 0.84f, 0.92f), new Vector2(0, -18), new Vector2(290, 26), TextAnchor.MiddleCenter, AnchorPresets.TopCenter);
            var ptsObj = CreateIconButton(_homeUnlockCard.transform, NitroIconId.Coin, NitroPalette.Emerald, "3,500 PTS", () => bootstrap.UnlockOrSelectCar(), new Vector2(280, 62), AnchorPresets.TopCenter, new Vector2(0, -56));
            _homeUnlockPtsBtn = ptsObj.GetComponent<Button>();
            _homeUnlockPtsText = ptsObj.GetComponentInChildren<Text>();

            var adObj = CreateIconButton(_homeUnlockCard.transform, NitroIconId.AdPlay, NitroPalette.NitroAmber, "AD 30s", () => bootstrap.WatchAdForCurrentSupercar(), new Vector2(280, 64), AnchorPresets.TopCenter, new Vector2(0, -128));
            adObj.GetComponent<Image>().color = new Color(NitroPalette.NitroAmber.r, NitroPalette.NitroAmber.g, NitroPalette.NitroAmber.b, 0.28f);
            _homeUnlockAdText = adObj.GetComponentInChildren<Text>();
            _homeUnlockAdSub = CreateText(_homeUnlockCard.transform, "0 / 2 WATCHED", 14, new Color(0.84f, 0.88f, 0.94f), new Vector2(0, -196), new Vector2(280, 22), TextAnchor.MiddleCenter, AnchorPresets.TopCenter);
            _homeUnlockCard.SetActive(false);

            // Carousel arrows flanking the car
            CreateCircleButton(_homePanel.transform, NitroIconId.Left, new Vector2(0, 0.5f), new Vector2(392, 0), () => bootstrap.PrevCar());
            CreateCircleButton(_homePanel.transform, NitroIconId.Right, new Vector2(1, 0.5f), new Vector2(-372, 0), () => bootstrap.NextCar());

            // Bottom Action Dock
            var dock = CreateRow(_homePanel.transform, "BottomDock", new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 24), new Vector2(1090, 96), 14);
            CreateIconButton(dock.transform, NitroIconId.Garage, NitroPalette.NitroAmber, "STYLE", () => bootstrap.OpenGarage(), new Vector2(180, 82));
            CreateIconButton(dock.transform, NitroIconId.Nitro, NitroPalette.FromHex(0x38BDF8), "UPGRADE", () => bootstrap.OpenUpgradeGarage(), new Vector2(195, 82));
            CreateIconButton(dock.transform, NitroIconId.Track, NitroPalette.FromHex(0x10B981), "TRACKS", () => bootstrap.OpenTracks(), new Vector2(180, 82));
            CreateIconButton(dock.transform, NitroIconId.Multiplayer, NitroPalette.ShockwaveViolet, "MULTI", () => bootstrap.OpenLobby(), new Vector2(175, 82));
            var playBtn = CreateIconButton(dock.transform, NitroIconId.Play, Color.white, "RACE", () => bootstrap.LaunchSoloRace(), new Vector2(256, 88));
            playBtn.GetComponent<Image>().color = NitroPalette.FromHex(0xDC2626);
        }

        // ---------------------------------------------------------------------
        // Upgraded Garage & Mandatory Ad-Upgrade Studio
        // ---------------------------------------------------------------------

        private void BuildGaragePanel()
        {
            _garagePanel = CreateFullRect("GaragePanel", _root);

            var topLeft = CreateRow(_garagePanel.transform, "GTopL", new Vector2(0, 1), new Vector2(0, 1), new Vector2(24, -22), new Vector2(460, 68), 10);
            topLeft.GetComponent<HorizontalLayoutGroup>().childAlignment = TextAnchor.MiddleLeft;
            CreateIconButton(topLeft.transform, NitroIconId.Left, NitroPalette.PureWhite, "", () => bootstrap.ReturnHome(), new Vector2(66, 62));
            var badge = CreateGlassBox("GCar", topLeft.transform, new Vector2(0, 0.5f), new Vector2(0, 0.5f), Vector2.zero, new Vector2(368, 62));
            _garageClass = CreateText(badge.transform, "D", 32, NitroPalette.FromHex(0x38BDF8), new Vector2(14, 0), new Vector2(44, 48), TextAnchor.MiddleCenter, AnchorPresets.MiddleLeft);
            _garageCarName = CreateText(badge.transform, "VEKTOR 88 GT", 18, Color.white, new Vector2(64, 10), new Vector2(290, 26), TextAnchor.MiddleLeft, AnchorPresets.MiddleLeft);
            _garageRank = CreateText(badge.transform, "RANK 1180", 14, new Color(0.75f, 0.82f, 0.90f), new Vector2(64, -14), new Vector2(180, 20), TextAnchor.MiddleLeft, AnchorPresets.MiddleLeft);

            // Top Center Class Filter Tabs in Garage too
            var classRow = CreateRow(_garagePanel.transform, "GClassTabs", new Vector2(0.5f, 1), new Vector2(0.5f, 1), new Vector2(0, -22), new Vector2(480, 62), 8);
            for (int i = 0; i < 4; i++)
            {
                CarClass cls = (CarClass)i;
                Color cc = EconomyMath.ClassColor(cls);
                var go = new GameObject("GClass_" + cls);
                go.transform.SetParent(classRow.transform, false);
                var img = go.AddComponent<Image>();
                img.sprite = ProceduralIconFactory.RoundedPanel();
                img.type = Image.Type.Sliced;
                img.color = new Color(0.06f, 0.08f, 0.11f, 0.72f);
                var btn = go.AddComponent<Button>();
                btn.targetGraphic = img;
                btn.onClick.AddListener(() => bootstrap.SelectCarClass(cls));
                go.GetComponent<RectTransform>().sizeDelta = new Vector2(110, 58);
                CreateText(go.transform, "CLS " + cls, 18, cc, Vector2.zero, new Vector2(100, 34), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
                _garageClassBars[i] = CreateBoxImage(go.transform, cc, new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 4), new Vector2(88, 4)).GetComponent<Image>();
                _garageClassBtns[i] = btn;
            }

            var topRight = CreateGlassBox("GTopR", _garagePanel.transform, new Vector2(1, 1), new Vector2(1, 1), new Vector2(-24, -22), new Vector2(236, 62));
            AddIcon(topRight.transform, NitroIconId.Coin, NitroPalette.NitroAmber, new Vector2(18, 0), new Vector2(28, 28), AnchorPresets.MiddleLeft);
            _garageCredits = CreateText(topRight.transform, "500 PTS", 22, NitroPalette.NitroAmber, new Vector2(54, 0), new Vector2(168, 44), TextAnchor.MiddleLeft, AnchorPresets.MiddleLeft);

            CreateCircleButton(_garagePanel.transform, NitroIconId.Left, new Vector2(0, 0.5f), new Vector2(28, 56), () => bootstrap.PrevCar());
            CreateCircleButton(_garagePanel.transform, NitroIconId.Right, new Vector2(1, 0.5f), new Vector2(-28, 56), () => bootstrap.NextCar());

            // Bottom Studio Dock
            var dock = CreateGlassBox("GDock", _garagePanel.transform, new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 20), new Vector2(1800, 236));

            // Row 1: 5 Tabs + unlock cosmetic CTA + unlock/select car CTA
            var tabs = CreateRow(dock.transform, "Tabs", new Vector2(0, 1), new Vector2(0, 1), new Vector2(20, -14), new Vector2(760, 56), 8);
            tabs.GetComponent<HorizontalLayoutGroup>().childAlignment = TextAnchor.MiddleLeft;
            CreateIconButton(tabs.transform, NitroIconId.Nitro, NitroPalette.FromHex(0x38BDF8), "UPGRADE", () => SetGarageTab(GarageTab.UPGRADE), new Vector2(168, 54));
            CreateIconButton(tabs.transform, NitroIconId.Garage, NitroPalette.FromHex(0x10B981), "PAINT", () => SetGarageTab(GarageTab.PAINT), new Vector2(142, 54));
            CreateIconButton(tabs.transform, NitroIconId.Wheel, NitroPalette.NitroAmber, "RIMS", () => SetGarageTab(GarageTab.WHEELS), new Vector2(132, 54));
            CreateIconButton(tabs.transform, NitroIconId.Diffuser, NitroPalette.ShockwaveViolet, "AERO", () => SetGarageTab(GarageTab.DIFFUSER), new Vector2(132, 54));
            CreateIconButton(tabs.transform, NitroIconId.LightKit, NitroPalette.PureWhite, "LIGHTS", () => SetGarageTab(GarageTab.LIGHTS), new Vector2(142, 54));

            var adBtn = CreateIconButton(dock.transform, NitroIconId.AdPlay, NitroPalette.NitroAmber, "30s", () => {
                if (_garageTab == GarageTab.PAINT) bootstrap.WatchAdForCurrentLockedCosmetic(CosmeticCategory.PAINT);
                else if (_garageTab == GarageTab.WHEELS) bootstrap.WatchAdForCurrentLockedCosmetic(CosmeticCategory.WHEELS);
                else if (_garageTab == GarageTab.DIFFUSER) bootstrap.WatchAdForCurrentLockedCosmetic(CosmeticCategory.DIFFUSER);
                else if (_garageTab == GarageTab.LIGHTS) bootstrap.WatchAdForCurrentLockedCosmetic(CosmeticCategory.LIGHTS);
            }, new Vector2(170, 54));
            SetAnchored(adBtn.GetComponent<RectTransform>(), new Vector2(1, 1), new Vector2(1, 1), new Vector2(-560, -14), new Vector2(170, 54));
            _garageAdUnlockBtn = adBtn;
            _garageAdUnlockLabel = adBtn.GetComponentInChildren<Text>();

            var carActionObj = CreateIconButton(dock.transform, NitroIconId.Check, NitroPalette.Emerald, "EQUIPPED", () => bootstrap.UnlockOrSelectCar(), new Vector2(236, 54));
            SetAnchored(carActionObj.GetComponent<RectTransform>(), new Vector2(1, 1), new Vector2(1, 1), new Vector2(-280, -14), new Vector2(236, 54));
            _garageCarActionBtn = carActionObj.GetComponent<Button>();
            _garageCarActionLabel = carActionObj.GetComponentInChildren<Text>();

            var carAdObj = CreateIconButton(dock.transform, NitroIconId.AdPlay, NitroPalette.ShockwaveViolet, "60s (0/4)", () => bootstrap.WatchAdForCurrentSupercar(), new Vector2(242, 54));
            SetAnchored(carAdObj.GetComponent<RectTransform>(), new Vector2(1, 1), new Vector2(1, 1), new Vector2(-22, -14), new Vector2(242, 54));
            _garageCarAdBtn = carAdObj;
            _garageCarAdLabel = carAdObj.GetComponentInChildren<Text>();

            // Row 2: Dynamic content (4 Upgrade Cards OR Cosmetic Chips)
            _garageItemsRow = CreateRow(dock.transform, "Items", new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 18), new Vector2(1752, 134), 14).GetComponent<RectTransform>();
        }

        private void RebuildGarageItems()
        {
            if (_garageItemsRow == null || bootstrap == null) return;
            for (int i = _garageItemsRow.childCount - 1; i >= 0; i--)
                Destroy(_garageItemsRow.GetChild(i).gameObject);

            var p = bootstrap.Profile;
            var spec = SupercarCatalog.Get(bootstrap.BrowsingCarId);
            var up = p.GetUpgrade(spec.id);
            bool carUnlocked = p.IsCarUnlocked(spec.id);
            var custom = bootstrap.ActiveGarageCustomization;
            string lockedItemId = null;

            if (_garageTab == GarageTab.UPGRADE)
            {
                _garageAdUnlockBtn.SetActive(false);
                string[] titles = { "TOP SPEED", "ACCELERATION", "HANDLING", "NITRO SYSTEM" };
                int[] levels = { up.speedLevel, up.accelLevel, up.handlingLevel, up.nitroLevel };
                string[] curVals = {
                    Mathf.RoundToInt(spec.EffectiveTopSpeedKmh(up)) + " KM/H",
                    Mathf.RoundToInt(spec.EffectiveAccel(up)).ToString(),
                    Mathf.RoundToInt(spec.EffectiveHandling(up)).ToString(),
                    Mathf.RoundToInt(spec.EffectiveNitro(up)).ToString()
                };
                Color clsCol = EconomyMath.ClassColor(spec.carClass);

                for (int i = 0; i < 4; i++)
                {
                    int statIdx = i;
                    int lv = levels[i];
                    var card = CreateGlassBox("UpgCard_" + i, _garageItemsRow, new Vector2(0, 0.5f), new Vector2(0, 0.5f), Vector2.zero, new Vector2(420, 128));
                    card.GetComponent<Image>().color = new Color(0.08f, 0.10f, 0.14f, 0.88f);
                    CreateText(card.transform, titles[i], 16, new Color(0.76f, 0.82f, 0.90f), new Vector2(20, -14), new Vector2(210, 24), TextAnchor.MiddleLeft, AnchorPresets.TopLeft);
                    CreateText(card.transform, curVals[i], 20, Color.white, new Vector2(220, -14), new Vector2(180, 24), TextAnchor.MiddleRight, AnchorPresets.TopLeft);

                    // 5 level pips
                    for (int pip = 0; pip < 5; pip++)
                    {
                        Color pc = pip < lv ? clsCol : new Color(0.20f, 0.24f, 0.30f, 0.9f);
                        CreateBoxImage(card.transform, pc, new Vector2(0, 1), new Vector2(0, 1), new Vector2(20 + pip * 42, -52), new Vector2(36, 10));
                    }
                    CreateText(card.transform, "LV " + lv + "/5", 14, new Color(0.70f, 0.78f, 0.86f), new Vector2(246, -46), new Vector2(80, 22), TextAnchor.MiddleLeft, AnchorPresets.TopLeft);

                    // Mandatory Ad Upgrade Button
                    if (!carUnlocked)
                    {
                        var lockBtn = CreateIconButton(card.transform, NitroIconId.Lock, NitroPalette.MutedSilver, "UNLOCK CAR FIRST", () => { }, new Vector2(380, 44), AnchorPresets.BottomLeft, new Vector2(20, 14));
                        lockBtn.GetComponent<Button>().interactable = false;
                        lockBtn.GetComponent<Image>().color = new Color(0.16f, 0.18f, 0.22f, 0.85f);
                    }
                    else if (lv >= 5)
                    {
                        var maxBtn = CreateIconButton(card.transform, NitroIconId.Check, NitroPalette.Emerald, "MAX LEVEL", () => { }, new Vector2(380, 44), AnchorPresets.BottomLeft, new Vector2(20, 14));
                        maxBtn.GetComponent<Button>().interactable = false;
                        maxBtn.GetComponent<Image>().color = new Color(NitroPalette.Emerald.r, NitroPalette.Emerald.g, NitroPalette.Emerald.b, 0.26f);
                    }
                    else
                    {
                        int reqSec = EconomyMath.UpgradeAdDurationSec(spec.carClass, lv);
                        Color btnCol = NitroPalette.NitroAmber;
                        var b = CreateIconButton(card.transform, NitroIconId.AdPlay, btnCol, "UPGRADE  •  1 AD (" + reqSec + "s)", () => bootstrap.UpgradeCurrentCar(statIdx), new Vector2(380, 44), AnchorPresets.BottomLeft, new Vector2(20, 14));
                        b.GetComponent<Image>().color = new Color(btnCol.r, btnCol.g, btnCol.b, 0.30f);
                        var bt = b.GetComponentInChildren<Text>();
                        if (bt != null) bt.fontSize = 16;
                    }
                }
                return;
            }

            if (_garageTab == GarageTab.PAINT)
            {
                for (int i = 0; i < CosmeticCatalog.AllPaints.Length; i++)
                {
                    var paint = CosmeticCatalog.AllPaints[i];
                    bool unlocked = p.unlockedCosmetics.Contains(paint.id);
                    bool selected = custom.paintArgb == paint.argb;
                    if (selected && !unlocked) lockedItemId = paint.id;
                    var paintCol = NitroPalette.FromArgb(paint.argb);
                    bool darkPaint = paintCol.grayscale < 0.14f;
                    var iconTint = darkPaint ? NitroPalette.MutedSilver : paintCol;
                    var btn = CreateIconButton(_garageItemsRow, unlocked ? NitroIconId.Star : NitroIconId.Lock, iconTint,
                        paint.shortCode, () => { bootstrap.SelectPaint(paint.argb); RebuildGarageItems(); }, new Vector2(132, 68));
                    var txt = btn.GetComponentInChildren<Text>();
                    if (txt != null)
                    {
                        txt.fontSize = 16;
                        txt.horizontalOverflow = HorizontalWrapMode.Overflow;
                        txt.rectTransform.anchoredPosition = new Vector2(46, 0);
                        txt.rectTransform.sizeDelta = new Vector2(76, 52);
                    }
                    if (selected) btn.GetComponent<Image>().color = new Color(NitroPalette.FromHex(0x38BDF8).r, NitroPalette.FromHex(0x38BDF8).g, NitroPalette.FromHex(0x38BDF8).b, 0.36f);
                    else if (darkPaint) btn.GetComponent<Image>().color = new Color(0.24f, 0.28f, 0.36f, 0.78f);
                }
            }
            else if (_garageTab == GarageTab.WHEELS)
            {
                for (int i = 0; i < CosmeticCatalog.AllWheels.Length; i++)
                {
                    var s = CosmeticCatalog.AllWheels[i];
                    string id = CosmeticCatalog.WheelItemId(s);
                    bool unlocked = p.unlockedCosmetics.Contains(id);
                    bool selected = custom.wheelStyle == s;
                    if (selected && !unlocked) lockedItemId = id;
                    string label = CosmeticCatalog.ShortCode(s) + (unlocked ? "" : " " + (int)CosmeticCatalog.TierOf(s) + "s");
                    CreateIconButton(_garageItemsRow, unlocked ? NitroIconId.Wheel : NitroIconId.Lock, selected ? NitroPalette.FromHex(0x38BDF8) : NitroPalette.MutedSilver,
                        label, () => { bootstrap.SelectWheel(s); RebuildGarageItems(); }, new Vector2(260, 68));
                }
            }
            else if (_garageTab == GarageTab.DIFFUSER)
            {
                for (int i = 0; i < CosmeticCatalog.AllDiffusers.Length; i++)
                {
                    var s = CosmeticCatalog.AllDiffusers[i];
                    string id = CosmeticCatalog.DiffuserItemId(s);
                    bool unlocked = p.unlockedCosmetics.Contains(id);
                    bool selected = custom.diffuserStyle == s;
                    if (selected && !unlocked) lockedItemId = id;
                    string label = CosmeticCatalog.ShortCode(s) + (unlocked ? "" : " " + (int)CosmeticCatalog.TierOf(s) + "s");
                    CreateIconButton(_garageItemsRow, unlocked ? NitroIconId.Diffuser : NitroIconId.Lock, selected ? NitroPalette.ShockwaveViolet : NitroPalette.MutedSilver,
                        label, () => { bootstrap.SelectDiffuser(s); RebuildGarageItems(); }, new Vector2(260, 68));
                }
            }
            else
            {
                for (int i = 0; i < CosmeticCatalog.AllLightKits.Length; i++)
                {
                    var s = CosmeticCatalog.AllLightKits[i];
                    string id = CosmeticCatalog.LightItemId(s);
                    bool unlocked = p.unlockedCosmetics.Contains(id);
                    bool selected = custom.lightKitStyle == s;
                    if (selected && !unlocked) lockedItemId = id;
                    string label = CosmeticCatalog.ShortCode(s) + (unlocked ? "" : " " + (int)CosmeticCatalog.TierOf(s) + "s");
                    CreateIconButton(_garageItemsRow, unlocked ? NitroIconId.LightKit : NitroIconId.Lock, CosmeticCatalog.HeadlightColor(s),
                        label, () => { bootstrap.SelectLightKit(s); RebuildGarageItems(); }, new Vector2(220, 68));
                }
            }

            bool showAd = !string.IsNullOrEmpty(lockedItemId);
            _garageAdUnlockBtn.SetActive(showAd);
            if (showAd)
            {
                int sec = CosmeticCatalog.RequiredAdSecondsForItem(lockedItemId);
                _garageAdUnlockLabel.text = "AD " + sec + "s";
                _garageAdUnlockBtn.GetComponent<Image>().color = sec >= 60 ? NitroPalette.ShockwaveViolet : NitroPalette.NitroAmber;
            }
        }

        private void BuildTracksPanel()
        {
            _tracksPanel = CreateFullRect("TracksPanel", _root);
            CreateBoxImage(_tracksPanel.transform, NitroPalette.DimBackdrop, Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);
            CreateIconButton(_tracksPanel.transform, NitroIconId.Left, NitroPalette.PureWhite, "", () => bootstrap.ReturnHome(), new Vector2(72, 68), AnchorPresets.TopLeft, new Vector2(28, -28));
            CreateText(_tracksPanel.transform, "CIRCUITS", 42, Color.white, new Vector2(0, -34), new Vector2(400, 64), TextAnchor.MiddleCenter, AnchorPresets.TopCenter);

            var grid = CreateRow(_tracksPanel.transform, "TrackRow", new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0, 20), new Vector2(1680, 240), 16);
            foreach (var tr in TrackCatalog.AllTracks)
            {
                var tid = tr.id;
                CreateIconButton(grid.transform, NitroIconId.Track, tr.biome.accentNeon, tr.code, () => bootstrap.SelectTrack(tid), new Vector2(256, 200));
            }

            var modes = CreateRow(_tracksPanel.transform, "Modes", new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 60), new Vector2(1060, 88), 16);
            CreateIconButton(modes.transform, NitroIconId.Star, NitroPalette.FromHex(0x38BDF8), "CLASSIC", () => bootstrap.SelectMode(RaceMode.CLASSIC), new Vector2(210, 76));
            CreateIconButton(modes.transform, NitroIconId.Nitro, NitroPalette.NitroAmber, "TIME", () => bootstrap.SelectMode(RaceMode.TIME_ATTACK), new Vector2(210, 76));
            CreateIconButton(modes.transform, NitroIconId.Shield, NitroPalette.RaceRed, "ELIM", () => bootstrap.SelectMode(RaceMode.ELIMINATION), new Vector2(210, 76));
            CreateIconButton(modes.transform, NitroIconId.Play, NitroPalette.Emerald, "RACE", () => bootstrap.LaunchSoloRace(), new Vector2(260, 84));
        }

        private void BuildLobbyPanel()
        {
            _lobbyPanel = CreateFullRect("LobbyPanel", _root);
            CreateBoxImage(_lobbyPanel.transform, NitroPalette.DimBackdrop, Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);
            CreateIconButton(_lobbyPanel.transform, NitroIconId.Left, NitroPalette.PureWhite, "", () => bootstrap.ReturnHome(), new Vector2(72, 68), AnchorPresets.TopLeft, new Vector2(28, -28));
            var card = CreateGlassBox("LobbyCard", _lobbyPanel.transform, new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), Vector2.zero, new Vector2(820, 420));
            _lobbyStatus = CreateText(card.transform, "OFFLINE", 36, NitroPalette.FromHex(0x38BDF8), new Vector2(0, -40), new Vector2(700, 70), TextAnchor.MiddleCenter, AnchorPresets.TopCenter);
            var btns = CreateRow(card.transform, "LobbyBtns", new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 64), new Vector2(700, 96), 18);
            CreateIconButton(btns.transform, NitroIconId.Online, NitroPalette.FromHex(0x38BDF8), "MATCH", () => bootstrap.QuickMatch(), new Vector2(210, 84));
            CreateIconButton(btns.transform, NitroIconId.Multiplayer, NitroPalette.ShockwaveViolet, "ROOM", () => bootstrap.CreateRoom(), new Vector2(210, 84));
            CreateIconButton(btns.transform, NitroIconId.Play, NitroPalette.Emerald, "PLAY", () => bootstrap.LaunchSoloRace(), new Vector2(210, 84));
        }

        private void BuildHudPanel()
        {
            _hudPanel = CreateFullRect("HudPanel", _root);
            var tl = CreateGlassBox("HudTL", _hudPanel.transform, new Vector2(0, 1), new Vector2(0, 1), new Vector2(24, -24), new Vector2(360, 76));
            _hudRank = CreateText(tl.transform, "P1/6", 34, NitroPalette.GoldStar, new Vector2(20, 0), new Vector2(120, 56), TextAnchor.MiddleLeft, AnchorPresets.MiddleLeft);
            _hudLap = CreateText(tl.transform, "L1/2", 28, Color.white, new Vector2(146, 0), new Vector2(100, 56), TextAnchor.MiddleLeft, AnchorPresets.MiddleLeft);
            _hudModeBadge = CreateText(tl.transform, "TYO", 22, NitroPalette.FromHex(0x38BDF8), new Vector2(252, 0), new Vector2(90, 56), TextAnchor.MiddleCenter, AnchorPresets.MiddleLeft);

            var tc = CreateGlassBox("HudTC", _hudPanel.transform, new Vector2(0.5f, 1), new Vector2(0.5f, 1), new Vector2(0, -24), new Vector2(220, 64));
            _hudTime = CreateText(tc.transform, "00:00.0", 28, Color.white, Vector2.zero, new Vector2(200, 52), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);

            var tr = CreateRow(_hudPanel.transform, "HudTR", new Vector2(1, 1), new Vector2(1, 1), new Vector2(-24, -24), new Vector2(168, 72), 12);
            CreateIconButton(tr.transform, NitroIconId.Camera, Color.white, "", () => bootstrap.CycleCamera(), new Vector2(72, 68));
            CreateIconButton(tr.transform, NitroIconId.Pause, NitroPalette.NitroAmber, "", () => bootstrap.PauseRace(), new Vector2(72, 68));

            _hudCountdown = CreateText(_hudPanel.transform, "", 130, NitroPalette.NitroAmber, Vector2.zero, new Vector2(460, 180), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);

            var speedBox = CreateGlassBox("SpeedBox", _hudPanel.transform, new Vector2(1, 0), new Vector2(1, 0), new Vector2(-28, 166), new Vector2(290, 128));
            _hudSpeed = CreateText(speedBox.transform, "0", 62, NitroPalette.FromHex(0x38BDF8), new Vector2(-22, 16), new Vector2(190, 74), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
            _hudGear = CreateText(speedBox.transform, "G1", 28, NitroPalette.NitroAmber, new Vector2(96, 18), new Vector2(72, 42), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
            CreateText(speedBox.transform, "KM/H", 16, NitroPalette.MutedSilver, new Vector2(-22, -26), new Vector2(120, 22), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
            var rpmTrack = CreateBoxImage(speedBox.transform, new Color(0.12f, 0.15f, 0.20f, 0.92f), new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 12), new Vector2(246, 10));
            var rpmGo = new GameObject("RpmFill");
            rpmGo.transform.SetParent(rpmTrack.transform, false);
            _hudRpmFill = rpmGo.AddComponent<Image>();
            _hudRpmFill.sprite = ProceduralIconFactory.RoundedPanel();
            _hudRpmFill.type = Image.Type.Filled;
            _hudRpmFill.fillMethod = Image.FillMethod.Horizontal;
            _hudRpmFill.color = NitroPalette.Emerald;
            Stretch(rpmGo.GetComponent<RectTransform>());

            var nitroTrack = CreateBoxImage(_hudPanel.transform, NitroPalette.GlassPanel, new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 32), new Vector2(540, 26));
            var fillGo = new GameObject("NitroFill");
            fillGo.transform.SetParent(nitroTrack.transform, false);
            _hudNitroFill = fillGo.AddComponent<Image>();
            _hudNitroFill.sprite = ProceduralIconFactory.RoundedPanel();
            _hudNitroFill.type = Image.Type.Filled;
            _hudNitroFill.fillMethod = Image.FillMethod.Horizontal;
            _hudNitroFill.color = NitroPalette.FromHex(0x38BDF8);
            Stretch(fillGo.GetComponent<RectTransform>());

            // Contextual status pill above nitro bar
            _hudStatusPill = CreateGlassBox("StatusPill", _hudPanel.transform, new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 68), new Vector2(248, 36));
            _hudStatusPill.GetComponent<Image>().color = new Color(0.04f, 0.06f, 0.09f, 0.84f);
            _hudStatusPillText = CreateText(_hudStatusPill.transform, "SLIPSTREAM", 17, NitroPalette.Emerald, Vector2.zero, new Vector2(236, 32), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
            _hudStatusPill.SetActive(false);

            // Subtle peripheral speed-streak edge glow bars (>260 km/h or Nitro)
            var stL = CreateBoxImage(_hudPanel.transform, new Color(0.22f, 0.74f, 0.97f, 0f), new Vector2(0, 0), new Vector2(0, 1), Vector2.zero, new Vector2(18, 0));
            _hudSpeedStreakL = stL.GetComponent<Image>();
            _hudSpeedStreakL.raycastTarget = false;
            var stR = CreateBoxImage(_hudPanel.transform, new Color(0.22f, 0.74f, 0.97f, 0f), new Vector2(1, 0), new Vector2(1, 1), new Vector2(-18, 0), new Vector2(18, 0));
            _hudSpeedStreakR = stR.GetComponent<Image>();
            _hudSpeedStreakR.raycastTarget = false;

            _hudSteerBtns = CreateFullRect("TouchSteerBtns", _hudPanel.transform);
            CreateHoldButton(_hudSteerBtns.transform, NitroIconId.Left, AnchorPresets.BottomLeft, new Vector2(28, 28), held => touchLeftHeld = held);
            CreateHoldButton(_hudSteerBtns.transform, NitroIconId.Right, AnchorPresets.BottomLeft, new Vector2(168, 28), held => touchRightHeld = held);

            _hudSteerWheel = CreateFullRect("VirtualWheelGroup", _hudPanel.transform);
            var wheelGo = CreateIconButton(_hudSteerWheel.transform, NitroIconId.Wheel, NitroPalette.FromHex(0x38BDF8), "", null, new Vector2(168, 168), AnchorPresets.BottomLeft, new Vector2(40, 32));
            _hudWheelGraphic = wheelGo.GetComponent<RectTransform>();
            var wTrig = wheelGo.AddComponent<EventTrigger>();
            var wDown = new EventTrigger.Entry { eventID = EventTriggerType.PointerDown };
            wDown.callback.AddListener(_ => _wheelHeld = true);
            var wUp = new EventTrigger.Entry { eventID = EventTriggerType.PointerUp };
            wUp.callback.AddListener(_ => { _wheelHeld = false; wheelSteerValue = 0f; });
            var wDrag = new EventTrigger.Entry { eventID = EventTriggerType.Drag };
            wDrag.callback.AddListener(ev => {
                if (_wheelHeld && ev is PointerEventData ped)
                    wheelSteerValue = Mathf.Clamp((ped.position.x - 160f) / 140f, -1f, 1f);
            });
            wTrig.triggers.Add(wDown); wTrig.triggers.Add(wUp); wTrig.triggers.Add(wDrag);
            _hudSteerWheel.SetActive(false);

            CreateHoldButton(_hudPanel.transform, NitroIconId.Wheel, AnchorPresets.BottomRight, new Vector2(-176, 28), held => touchDriftHeld = held);
            CreateIconButton(_hudPanel.transform, NitroIconId.Nitro, NitroPalette.NitroAmber, "NOS", () => bootstrap.TriggerNitro(), new Vector2(128, 112), AnchorPresets.BottomRight, new Vector2(-28, 28));
        }

        private void BuildPausePanel()
        {
            _pausePanel = CreateFullRect("PausePanel", _root);
            CreateBoxImage(_pausePanel.transform, NitroPalette.DimBackdrop, Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);
            var card = CreateGlassBox("PauseCard", _pausePanel.transform, new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), Vector2.zero, new Vector2(780, 440));

            var shieldRow = CreateRow(card.transform, "ShieldRow", new Vector2(0.5f, 1), new Vector2(0.5f, 1), new Vector2(0, -34), new Vector2(400, 52), 10);
            _pauseShieldIcon = AddIcon(shieldRow.transform, NitroIconId.Shield, NitroPalette.Emerald, Vector2.zero, new Vector2(34, 34), AnchorPresets.MiddleCenter);
            _pausePatchLabel = CreateText(shieldRow.transform, SecurityPatchManager.DefaultPatchLevel, 26, NitroPalette.Emerald, Vector2.zero, new Vector2(220, 40), TextAnchor.MiddleLeft, AnchorPresets.MiddleCenter);

            var acts = CreateRow(card.transform, "PauseActs", new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0, 24), new Vector2(710, 96), 14);
            CreateIconButton(acts.transform, NitroIconId.SoundOn, Color.white, "SFX", () => bootstrap.ToggleSound(), new Vector2(158, 82));
            var ctrlBtn = CreateIconButton(acts.transform, NitroIconId.Wheel, NitroPalette.FromHex(0x38BDF8), "TOUCH", () => bootstrap.CycleControlMode(), new Vector2(174, 82));
            _pauseControlLabel = ctrlBtn.GetComponentInChildren<Text>();
            CreateIconButton(acts.transform, NitroIconId.Play, NitroPalette.Emerald, "GO", () => bootstrap.ResumeOrCloseSettings(), new Vector2(158, 82));
            CreateIconButton(acts.transform, NitroIconId.Garage, NitroPalette.NitroAmber, "HOME", () => bootstrap.ReturnHome(), new Vector2(158, 82));

            CreateIconButton(card.transform, NitroIconId.Shield, NitroPalette.Emerald, "PRIVACY & CREDITS", () => {
                if (_privacyDeleteConfirm != null) _privacyDeleteConfirm.SetActive(false);
                if (_privacyPanel != null) _privacyPanel.SetActive(true);
            }, new Vector2(360, 62), AnchorPresets.BottomCenter, new Vector2(0, 34));
        }

        public void ShowAdUnavailableNotice()
        {
            if (_adNoticePanel == null) return;
            _adNoticePanel.SetActive(true);
            _adNoticeTimer = 2.8f;
        }

        private void BuildPrivacyPanel()
        {
            _privacyPanel = CreateFullRect("PrivacyPanel", _root);
            CreateBoxImage(_privacyPanel.transform, NitroPalette.DimBackdrop, Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);
            var card = CreateGlassBox("PrivacyCard", _privacyPanel.transform, new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), Vector2.zero, new Vector2(1060, 600));

            CreateText(card.transform, "PRIVACY, DATA & CREDITS", 32, NitroPalette.Emerald, new Vector2(0, -34), new Vector2(960, 48), TextAnchor.MiddleCenter, AnchorPresets.TopCenter);
            string body =
                "• ZERO PERSONAL DATA: No name, email, location, contacts, or device IDs are collected.\n" +
                "• ADVERTISING ID REMOVED: AD_ID permission is stripped in AndroidManifest.xml.\n" +
                "• NON-PERSONALIZED ADS: Google AdMob + Unity Ads dual mediation with non-behavioral metadata.\n" +
                "• LOCAL ENCRYPTED SAVE: Progress is stored only on this device (AES-256 + HMAC).\n" +
                "• SECURITY PATCH: " + SecurityPatchManager.DefaultPatchLevel + " (60-day maintenance cycle).\n\n" +
                "3D ASSET CREDITS\n" +
                "• Multi-part Concept Cars: drcollect/collect-cars — CC BY 4.0 (github.com/drcollect/collect-cars)\n" +
                "• Additional Cars & Scenery: mint.gg / mintdotgg/free-3d-models — CC0 1.0 Public Domain\n" +
                "• HDRIs & PBR Textures: Poly Haven (polyhaven.com) — CC0 1.0 Public Domain";
            var txt = CreateText(card.transform, body, 18, new Color(0.86f, 0.90f, 0.96f), new Vector2(0, 12), new Vector2(960, 340), TextAnchor.MiddleLeft, AnchorPresets.MiddleCenter);
            txt.fontStyle = FontStyle.Normal;
            txt.lineSpacing = 1.25f;

            var row = CreateRow(card.transform, "PrivacyBtns", new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 34), new Vector2(720, 74), 20);
            CreateIconButton(row.transform, NitroIconId.Lock, NitroPalette.RaceRed, "DELETE SAVE DATA", () => {
                if (_privacyDeleteConfirm != null) _privacyDeleteConfirm.SetActive(true);
            }, new Vector2(320, 64));
            CreateIconButton(row.transform, NitroIconId.Check, NitroPalette.Emerald, "CLOSE", () => {
                if (_privacyDeleteConfirm != null) _privacyDeleteConfirm.SetActive(false);
                _privacyPanel.SetActive(false);
            }, new Vector2(220, 64));

            _privacyDeleteConfirm = CreateFullRect("DeleteConfirm", _privacyPanel.transform);
            CreateBoxImage(_privacyDeleteConfirm.transform, NitroPalette.DimBackdrop, Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);
            var dc = CreateGlassBox("DeleteCard", _privacyDeleteConfirm.transform, new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), Vector2.zero, new Vector2(580, 250));
            CreateText(dc.transform, "DELETE ALL LOCAL PROGRESS?", 28, NitroPalette.RaceRed, new Vector2(0, 44), new Vector2(520, 56), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
            var dBtns = CreateRow(dc.transform, "DBtns", new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 30), new Vector2(440, 72), 18);
            CreateIconButton(dBtns.transform, NitroIconId.Check, NitroPalette.Emerald, "CANCEL", () => _privacyDeleteConfirm.SetActive(false), new Vector2(190, 64));
            CreateIconButton(dBtns.transform, NitroIconId.Lock, NitroPalette.RaceRed, "DELETE", () => {
                bootstrap.ResetAllLocalData();
                _privacyDeleteConfirm.SetActive(false);
                _privacyPanel.SetActive(false);
            }, new Vector2(190, 64));
            _privacyDeleteConfirm.SetActive(false);
            _privacyPanel.SetActive(false);
        }

        private void BuildAdNoticeBanner()
        {
            _adNoticePanel = CreateGlassBox("AdNoticeBanner", _root, new Vector2(0.5f, 1), new Vector2(0.5f, 1), new Vector2(0, -104), new Vector2(560, 56));
            _adNoticePanel.GetComponent<Image>().color = new Color(0.08f, 0.06f, 0.04f, 0.94f);
            CreateText(_adNoticePanel.transform, "AD UNAVAILABLE • TRY AGAIN WHEN ONLINE", 18, NitroPalette.NitroAmber, Vector2.zero, new Vector2(520, 44), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
            _adNoticePanel.SetActive(false);
        }

        private void BuildResultsPanel()
        {
            _resultsPanel = CreateFullRect("ResultsPanel", _root);
            CreateBoxImage(_resultsPanel.transform, NitroPalette.DimBackdrop, Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);
            var card = CreateGlassBox("ResCard", _resultsPanel.transform, new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), Vector2.zero, new Vector2(760, 480));
            _resultsRank = CreateText(card.transform, "P1", 86, NitroPalette.GoldStar, new Vector2(0, 130), new Vector2(400, 100), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
            _resultsStars = CreateText(card.transform, "3/3 ★", 36, NitroPalette.GoldStar, new Vector2(0, 56), new Vector2(300, 50), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
            _resultsTime = CreateText(card.transform, "00:45.2", 34, Color.white, new Vector2(-150, -6), new Vector2(240, 48), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
            _resultsCoins = CreateText(card.transform, "+2,500 PTS", 32, NitroPalette.NitroAmber, new Vector2(150, -6), new Vector2(260, 48), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
            _resultsStats = CreateText(card.transform, "KO 0 • STUNT 0", 24, NitroPalette.FromHex(0x38BDF8), new Vector2(0, -58), new Vector2(460, 38), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);

            var btns = CreateRow(card.transform, "ResBtns", new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 44), new Vector2(640, 90), 18);
            CreateIconButton(btns.transform, NitroIconId.Garage, NitroPalette.MutedSilver, "HOME", () => bootstrap.ReturnHome(), new Vector2(180, 78));
            CreateIconButton(btns.transform, NitroIconId.Track, NitroPalette.FromHex(0x38BDF8), "AGAIN", () => bootstrap.LaunchSoloRace(), new Vector2(180, 78));
            CreateIconButton(btns.transform, NitroIconId.Play, NitroPalette.Emerald, "NEXT", () => bootstrap.NextTrackRace(), new Vector2(180, 78));
        }

        private void BuildAdPanel()
        {
            _adPanel = CreateFullRect("AdPanel", _root);
            CreateBoxImage(_adPanel.transform, NitroPalette.DeepVoid, Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);

            var card = CreateGlassBox("AdStage", _adPanel.transform, new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0, 20), new Vector2(1180, 560));
            _adBadgeText = CreateText(card.transform, "DEV TEST AD • 30s NO SKIP", 20, NitroPalette.MutedSilver, new Vector2(28, -24), new Vector2(460, 32), TextAnchor.MiddleLeft, AnchorPresets.TopLeft);
            _adTimerText = CreateText(card.transform, "30s", 34, Color.white, new Vector2(-34, -24), new Vector2(140, 44), TextAnchor.MiddleRight, AnchorPresets.TopRight);
            _adCodeText = CreateText(card.transform, "APEX-GT", 76, NitroPalette.FromHex(0x38BDF8), new Vector2(0, 22), new Vector2(820, 110), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
            _adContextText = CreateText(card.transform, "", 24, Color.white, new Vector2(0, -64), new Vector2(920, 42), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);

            var bar = CreateBoxImage(card.transform, NitroPalette.DeepShadow, new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 38), new Vector2(1040, 24));
            var fillGo = new GameObject("AdFill");
            fillGo.transform.SetParent(bar.transform, false);
            _adProgressFill = fillGo.AddComponent<Image>();
            _adProgressFill.sprite = ProceduralIconFactory.RoundedPanel();
            _adProgressFill.type = Image.Type.Filled;
            _adProgressFill.fillMethod = Image.FillMethod.Horizontal;
            _adProgressFill.color = NitroPalette.NitroAmber;
            Stretch(fillGo.GetComponent<RectTransform>());

            var actionObj = CreateIconButton(_adPanel.transform, NitroIconId.Skip, NitroPalette.Emerald, "SKIP 10s", () => bootstrap.OnAdActionPressed(), new Vector2(260, 80), AnchorPresets.BottomRight, new Vector2(-42, 36));
            _adActionBtn = actionObj.GetComponent<Button>();
            _adActionLabel = actionObj.GetComponentInChildren<Text>();

            var abandonObj = CreateIconButton(_adPanel.transform, NitroIconId.Lock, NitroPalette.RaceRed, "X", () => bootstrap.OnAdRequestAbandon(), new Vector2(72, 72), AnchorPresets.TopLeft, new Vector2(36, -36));
            _adAbandonBtn = abandonObj.GetComponent<Button>();

            _adForfeitModal = CreateFullRect("ForfeitModal", _adPanel.transform);
            CreateBoxImage(_adForfeitModal.transform, NitroPalette.DimBackdrop, Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);
            var mCard = CreateGlassBox("MCard", _adForfeitModal.transform, new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), Vector2.zero, new Vector2(540, 240));
            CreateText(mCard.transform, "LOSE REWARD?", 32, NitroPalette.RaceRed, new Vector2(0, 44), new Vector2(440, 56), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
            var mBtns = CreateRow(mCard.transform, "MBtns", new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 28), new Vector2(420, 74), 16);
            CreateIconButton(mBtns.transform, NitroIconId.Play, NitroPalette.Emerald, "STAY", () => bootstrap.OnAdCancelAbandon(), new Vector2(180, 66));
            CreateIconButton(mBtns.transform, NitroIconId.Lock, NitroPalette.RaceRed, "EXIT", () => bootstrap.OnAdConfirmAbandon(), new Vector2(180, 66));
            _adForfeitModal.SetActive(false);
            _adPanel.SetActive(false);
        }

        private static string FormatTime(float sec)
        {
            int m = Mathf.FloorToInt(sec / 60f);
            float s = sec - m * 60f;
            return string.Format("{0:00}:{1:00.0}", m, s);
        }

        // ---------------------------------------------------------------------
        // Layout & Control Builders
        // ---------------------------------------------------------------------

        private enum AnchorPresets { TopLeft, TopCenter, TopRight, MiddleLeft, MiddleCenter, BottomLeft, BottomCenter, BottomRight }

        private static void ApplyAnchor(RectTransform rt, AnchorPresets p, Vector2 pos, Vector2 size)
        {
            Vector2 a = Vector2.zero;
            switch (p)
            {
                case AnchorPresets.TopLeft: a = new Vector2(0, 1); break;
                case AnchorPresets.TopCenter: a = new Vector2(0.5f, 1); break;
                case AnchorPresets.TopRight: a = new Vector2(1, 1); break;
                case AnchorPresets.MiddleLeft: a = new Vector2(0, 0.5f); break;
                case AnchorPresets.MiddleCenter: a = new Vector2(0.5f, 0.5f); break;
                case AnchorPresets.BottomLeft: a = new Vector2(0, 0); break;
                case AnchorPresets.BottomCenter: a = new Vector2(0.5f, 0); break;
                case AnchorPresets.BottomRight: a = new Vector2(1, 0); break;
            }
            SetAnchored(rt, a, a, pos, size);
        }

        private static void SetAnchored(RectTransform rt, Vector2 min, Vector2 max, Vector2 pos, Vector2 size)
        {
            rt.anchorMin = min;
            rt.anchorMax = max;
            rt.pivot = min;
            rt.anchoredPosition = pos;
            rt.sizeDelta = size;
        }

        private static void Stretch(RectTransform rt)
        {
            rt.anchorMin = Vector2.zero;
            rt.anchorMax = Vector2.one;
            rt.offsetMin = Vector2.zero;
            rt.offsetMax = Vector2.zero;
        }

        private GameObject CreateFullRect(string name, Transform parent)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            Stretch(go.AddComponent<RectTransform>());
            return go;
        }

        private GameObject CreateGlassBox(string name, Transform parent, Vector2 anchorMin, Vector2 anchorMax, Vector2 pos, Vector2 size)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            var img = go.AddComponent<Image>();
            img.sprite = ProceduralIconFactory.RoundedPanel();
            img.type = Image.Type.Sliced;
            img.color = new Color(0.04f, 0.055f, 0.085f, 0.86f);
            SetAnchored(go.GetComponent<RectTransform>(), anchorMin, anchorMax, pos, size);
            return go;
        }

        private GameObject CreateBoxImage(Transform parent, Color color, Vector2 anchorMin, Vector2 anchorMax, Vector2 pos, Vector2 size)
        {
            var go = new GameObject("Box");
            go.transform.SetParent(parent, false);
            var img = go.AddComponent<Image>();
            img.sprite = ProceduralIconFactory.RoundedPanel();
            img.type = Image.Type.Sliced;
            img.color = color;
            var rt = go.GetComponent<RectTransform>();
            if (anchorMin == Vector2.zero && anchorMax == Vector2.one) Stretch(rt);
            else SetAnchored(rt, anchorMin, anchorMax, pos, size);
            return go;
        }

        private GameObject CreateRow(Transform parent, string name, Vector2 anchorMin, Vector2 anchorMax, Vector2 pos, Vector2 size, float spacing)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            var h = go.AddComponent<HorizontalLayoutGroup>();
            h.spacing = spacing;
            h.childAlignment = TextAnchor.MiddleCenter;
            h.childControlWidth = false;
            h.childControlHeight = false;
            h.childForceExpandWidth = false;
            h.childForceExpandHeight = false;
            SetAnchored(go.GetComponent<RectTransform>(), anchorMin, anchorMax, pos, size);
            return go;
        }

        private Text CreateText(Transform parent, string text, int size, Color color, Vector2 pos, Vector2 box, TextAnchor align, AnchorPresets anchor)
        {
            var go = new GameObject("Txt");
            go.transform.SetParent(parent, false);
            var t = go.AddComponent<Text>();
            t.font = _font;
            t.text = text;
            t.fontSize = size;
            t.fontStyle = FontStyle.Bold;
            t.color = color;
            t.alignment = align;
            t.raycastTarget = false;
            ApplyAnchor(go.GetComponent<RectTransform>(), anchor, pos, box);
            return t;
        }

        private Image AddIcon(Transform parent, NitroIconId id, Color tint, Vector2 pos, Vector2 size, AnchorPresets anchor)
        {
            var go = new GameObject("Icon_" + id);
            go.transform.SetParent(parent, false);
            var img = go.AddComponent<Image>();
            img.sprite = ProceduralIconFactory.Get(id);
            img.color = tint;
            img.raycastTarget = false;
            ApplyAnchor(go.GetComponent<RectTransform>(), anchor, pos, size);
            return img;
        }

        private Image AddDot(Transform parent, Color tint, Vector2 pos)
        {
            var go = new GameObject("Dot");
            go.transform.SetParent(parent, false);
            var img = go.AddComponent<Image>();
            img.sprite = ProceduralIconFactory.Get(NitroIconId.Coin);
            img.color = tint;
            SetAnchored(go.GetComponent<RectTransform>(), new Vector2(0, 1), new Vector2(0, 1), pos, new Vector2(14, 14));
            return img;
        }

        private GameObject CreateIconButton(Transform parent, NitroIconId icon, Color accent, string label, Action onClick, Vector2 size, AnchorPresets? preset = null, Vector2? pos = null)
        {
            var go = new GameObject("Btn_" + (string.IsNullOrEmpty(label) ? icon.ToString() : label));
            go.transform.SetParent(parent, false);
            var img = go.AddComponent<Image>();
            img.sprite = ProceduralIconFactory.RoundedPanel();
            img.type = Image.Type.Sliced;
            img.color = new Color(accent.r * 0.26f + 0.03f, accent.g * 0.26f + 0.04f, accent.b * 0.26f + 0.06f, 0.86f);
            var btn = go.AddComponent<Button>();
            btn.targetGraphic = img;
            btn.onClick.AddListener(() => onClick?.Invoke());
            var rt = go.GetComponent<RectTransform>();
            if (preset.HasValue) ApplyAnchor(rt, preset.Value, pos ?? Vector2.zero, size);
            else rt.sizeDelta = size;

            if (string.IsNullOrEmpty(label))
            {
                AddIcon(go.transform, icon, accent, Vector2.zero, new Vector2(Mathf.Min(size.x, size.y) * 0.56f, Mathf.Min(size.x, size.y) * 0.56f), AnchorPresets.MiddleCenter);
            }
            else
            {
                float icSz = Mathf.Min(30f, size.y * 0.44f);
                AddIcon(go.transform, icon, accent, new Vector2(14, 0), new Vector2(icSz, icSz), AnchorPresets.MiddleLeft);
                CreateText(go.transform, label, size.y > 70 ? 22 : 16, Color.white, new Vector2(48, 0), new Vector2(size.x - 56, size.y), TextAnchor.MiddleCenter, AnchorPresets.MiddleLeft);
            }
            return go;
        }

        private void CreateCircleButton(Transform parent, NitroIconId icon, Vector2 anchor, Vector2 pos, Action onClick)
        {
            var go = CreateIconButton(parent, icon, Color.white, "", onClick, new Vector2(68, 68));
            SetAnchored(go.GetComponent<RectTransform>(), anchor, anchor, pos, new Vector2(68, 68));
        }

        private void CreateHoldButton(Transform parent, NitroIconId icon, AnchorPresets anchor, Vector2 pos, Action<bool> onHold)
        {
            var go = CreateIconButton(parent, icon, NitroPalette.FromHex(0x38BDF8), "", null, new Vector2(124, 112), anchor, pos);
            var trigger = go.AddComponent<EventTrigger>();
            var down = new EventTrigger.Entry { eventID = EventTriggerType.PointerDown };
            down.callback.AddListener(_ => onHold(true));
            var up = new EventTrigger.Entry { eventID = EventTriggerType.PointerUp };
            up.callback.AddListener(_ => onHold(false));
            var exit = new EventTrigger.Entry { eventID = EventTriggerType.PointerExit };
            exit.callback.AddListener(_ => onHold(false));
            trigger.triggers.Add(down);
            trigger.triggers.Add(up);
            trigger.triggers.Add(exit);
        }
    }
}
