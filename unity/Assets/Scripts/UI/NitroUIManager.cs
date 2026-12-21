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
    public class NitroUIManager : MonoBehaviour
    {
        public GameBootstrap bootstrap;
        private Canvas _canvas;
        private Font _font;
        private RectTransform _root;

        private GameObject _homePanel;
        private GameObject _garagePanel;
        private GameObject _tracksPanel;
        private GameObject _lobbyPanel;
        private GameObject _hudPanel;
        private GameObject _pausePanel;
        private GameObject _resultsPanel;
        private GameObject _adPanel;

        // Dynamic references updated per frame / state change
        private Text _homeCredits, _homeCarCode, _homeCarClass, _homeStars, _homeMissions, _homeOnlineLabel;
        private Image _homeOnlineDot;
        private Text _garageCredits, _garageCarCode, _garageClass;
        private RectTransform _garageItemsRow;
        private GameObject _garageAdUnlockBtn;
        private Text _garageAdUnlockLabel;
        private GameObject _garageCarAdBtn;
        private Text _garageCarActionLabel;
        private CosmeticCategory _garageTab = CosmeticCategory.PAINT;
        private Text _hudSpeed, _hudRank, _hudLap, _hudTime, _hudCountdown, _hudModeBadge;
        private Image _hudNitroFill;
        private Text _pausePatchLabel;
        private Image _pauseShieldIcon;
        private Text _resultsRank, _resultsTime, _resultsCoins, _resultsStars, _resultsStats;
        private Text _lobbyStatus;
        private Text _adTimerText, _adCodeText, _adActionLabel;
        private Image _adProgressFill;
        private Button _adActionBtn, _adAbandonBtn;
        private GameObject _adForfeitModal;

        // Touch/press state read by GameBootstrap
        public bool touchLeftHeld;
        public bool touchRightHeld;
        public bool touchDriftHeld;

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
            _canvas.renderMode = RenderMode.ScreenSpaceCamera; // Ensures GameView captures include UI
            _canvas.worldCamera = uiCamera;
            _canvas.planeDistance = 1.0f;
            _canvas.sortingOrder = 10;

            var scaler = canvasGo.AddComponent<CanvasScaler>();
            scaler.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize;
            scaler.referenceResolution = new Vector2(1920, 1080);
            scaler.matchWidthOrHeight = 0.5f;
            canvasGo.AddComponent<GraphicRaycaster>();
            _root = canvasGo.GetComponent<RectTransform>();

            BuildHomePanel();
            BuildGaragePanel();
            BuildTracksPanel();
            BuildLobbyPanel();
            BuildHudPanel();
            BuildPausePanel();
            BuildResultsPanel();
            BuildAdPanel();
            SetScreen(AppScreen.HOME);
        }

        private void Update()
        {
            // Orbit drag on showroom / garage when dragging outside buttons
            if (bootstrap == null) return;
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
            if (bootstrap == null) return;
            var p = bootstrap.Profile;
            var car = SupercarCatalog.Get(bootstrap.BrowsingCarId);
            Color clsCol = EconomyMath.ClassColor(car.carClass);

            _homeCredits.text = p.credits.ToString("N0");
            _homeCarCode.text = car.shortCode;
            _homeCarClass.text = car.carClass.ToString();
            _homeCarClass.color = clsCol;
            _homeStars.text = p.TotalStars() + "/18";
            _homeMissions.text = p.completedMissions.ToString();
            bool online = p.connectionMode == ConnectionMode.ONLINE;
            _homeOnlineLabel.text = online ? "ON" : "OFF";
            _homeOnlineDot.color = online ? (bootstrap.ServerOnline ? NitroPalette.Emerald : NitroPalette.RaceRed) : NitroPalette.NitroAmber;

            _garageCredits.text = p.credits.ToString("N0");
            _garageCarCode.text = car.shortCode;
            _garageClass.text = car.carClass.ToString();
            _garageClass.color = clsCol;
            bool carUnlocked = p.IsCarUnlocked(car.id);
            _garageCarAdBtn.SetActive(!carUnlocked);
            _garageCarActionLabel.text = carUnlocked ? (p.selectedCarId == car.id ? "EQP" : "USE") : car.unlockPrice.ToString("N0");
            RebuildGarageItems();

            var sec = bootstrap.SecurityStatus;
            Color shieldCol = sec.updateRequired ? NitroPalette.RaceRed : sec.updateRecommended ? NitroPalette.NitroAmber : NitroPalette.Emerald;
            _pausePatchLabel.text = sec.localPatchLevel;
            _pausePatchLabel.color = shieldCol;
            _pauseShieldIcon.color = shieldCol;

            if (bootstrap.Multiplayer != null)
                _lobbyStatus.text = bootstrap.Multiplayer.lobby.statusCode + "  |  " + (online ? "ONLINE" : "LAN");
        }

        public void UpdateHud(RaceManager race)
        {
            if (race == null || race.playerCar == null) return;
            var car = race.playerCar;
            _hudSpeed.text = Mathf.RoundToInt(car.speedKmh).ToString();
            _hudRank.text = "P" + car.rank + "/" + race.allCars.Count;
            _hudLap.text = "L" + Mathf.Min(car.lap, race.currentTrack.defaultLaps) + "/" + race.currentTrack.defaultLaps;
            _hudTime.text = FormatTime(race.raceTimeSec);
            _hudModeBadge.text = race.currentMode == RaceMode.ELIMINATION ? "ELIM" : race.currentMode == RaceMode.TIME_ATTACK ? "TIME" : race.currentTrack.code;
            _hudCountdown.text = race.phase == RacePhase.COUNTDOWN ? (race.countdownNumber > 0 ? race.countdownNumber.ToString() : "GO!") : "";
            _hudNitroFill.fillAmount = car.nitroLevel;
            _hudNitroFill.color = car.nitroStage == NitroStage.SHOCKWAVE ? NitroPalette.ShockwaveViolet
                : car.nitroStage == NitroStage.PERFECT ? NitroPalette.NitroAmber
                : car.inPerfectZone ? NitroPalette.AcidGreen
                : NitroPalette.NeonCyan;
        }

        public void ShowResults(RaceResult res)
        {
            if (res == null) return;
            _resultsRank.text = "P" + res.playerRank;
            _resultsRank.color = res.playerRank == 1 ? NitroPalette.GoldStar : res.playerRank <= 3 ? NitroPalette.Emerald : NitroPalette.PureWhite;
            _resultsTime.text = FormatTime(res.totalTimeMs / 1000f);
            _resultsCoins.text = "+" + res.coinsEarned.ToString("N0");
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
            float prog = snap.totalDurationMs > 0 ? Mathf.Clamp01(snap.watchedMs / (float)snap.totalDurationMs) : 0f;
            _adProgressFill.fillAmount = prog;
            _adProgressFill.color = snap.placement == AdPlacementType.REWARDED_PURCHASE_60S ? NitroPalette.ShockwaveViolet
                : snap.placement == AdPlacementType.REWARDED_PURCHASE_30S ? NitroPalette.NitroAmber
                : NitroPalette.NeonCyan;

            if (snap.canClaimReward)
            {
                _adTimerText.text = "DONE";
                _adActionLabel.text = "CLAIM";
                _adActionBtn.interactable = true;
                _adActionBtn.GetComponent<Image>().color = NitroPalette.Emerald;
            }
            else if (snap.isSkippable && snap.canSkip)
            {
                _adTimerText.text = snap.remainingTotalSec + "s";
                _adActionLabel.text = "SKIP";
                _adActionBtn.interactable = true;
                _adActionBtn.GetComponent<Image>().color = NitroPalette.Emerald;
            }
            else if (snap.isSkippable)
            {
                _adTimerText.text = snap.remainingTotalSec + "s";
                _adActionLabel.text = "SKIP " + snap.remainingToSkipSec + "s";
                _adActionBtn.interactable = false;
                _adActionBtn.GetComponent<Image>().color = NitroPalette.Curb;
            }
            else
            {
                _adTimerText.text = snap.remainingTotalSec + "s";
                _adActionLabel.text = snap.remainingTotalSec + "s LOCK";
                _adActionBtn.interactable = false;
                _adActionBtn.GetComponent<Image>().color = NitroPalette.Curb;
            }

            _adAbandonBtn.gameObject.SetActive(!snap.isSkippable && !snap.canClaimReward);
            _adForfeitModal.SetActive(snap.showForfeitConfirm);
        }

        private void BuildHomePanel()
        {
            _homePanel = CreateFullRect("HomePanel", _root);
            // Top bar
            var topLeft = CreateGlassBox("TopLeft", _homePanel.transform, new Vector2(0, 1), new Vector2(0, 1), new Vector2(28, -28), new Vector2(460, 74));
            AddIcon(topLeft.transform, NitroIconId.Coin, NitroPalette.NitroAmber, new Vector2(28, 0), new Vector2(36, 36), AnchorPresets.MiddleLeft);
            _homeCredits = CreateText(topLeft.transform, "6,000", 30, NitroPalette.NitroAmber, new Vector2(74, 0), new Vector2(180, 48), TextAnchor.MiddleLeft, AnchorPresets.MiddleLeft);
            AddIcon(topLeft.transform, NitroIconId.Star, NitroPalette.GoldStar, new Vector2(252, 0), new Vector2(28, 28), AnchorPresets.MiddleLeft);
            _homeStars = CreateText(topLeft.transform, "0/18", 24, NitroPalette.GoldStar, new Vector2(286, 0), new Vector2(76, 40), TextAnchor.MiddleLeft, AnchorPresets.MiddleLeft);
            _homeMissions = CreateText(topLeft.transform, "0", 24, NitroPalette.HeroCyan, new Vector2(372, 0), new Vector2(68, 40), TextAnchor.MiddleLeft, AnchorPresets.MiddleLeft);

            var topRight = CreateRow(_homePanel.transform, "TopRight", new Vector2(1, 1), new Vector2(1, 1), new Vector2(-28, -28), new Vector2(360, 74), 12);
            var netBtn = CreateIconButton(topRight.transform, NitroIconId.Online, NitroPalette.HeroCyan, "OFF", () => bootstrap.ToggleConnectionMode(), new Vector2(130, 68));
            _homeOnlineLabel = netBtn.GetComponentInChildren<Text>();
            _homeOnlineDot = AddDot(netBtn.transform, NitroPalette.NitroAmber, new Vector2(106, -16));
            CreateIconButton(topRight.transform, NitroIconId.SoundOn, NitroPalette.PureWhite, "", () => bootstrap.ToggleSound(), new Vector2(68, 68));
            CreateIconButton(topRight.transform, NitroIconId.Settings, NitroPalette.NeonCyan, "", () => bootstrap.ToggleHomeSettings(), new Vector2(68, 68));

            // Car badge
            var carBadge = CreateGlassBox("CarBadge", _homePanel.transform, new Vector2(0, 1), new Vector2(0, 1), new Vector2(28, -118), new Vector2(260, 68));
            _homeCarClass = CreateText(carBadge.transform, "D", 32, NitroPalette.HeroCyan, new Vector2(22, 0), new Vector2(44, 52), TextAnchor.MiddleCenter, AnchorPresets.MiddleLeft);
            _homeCarCode = CreateText(carBadge.transform, "GT-R", 28, NitroPalette.PureWhite, new Vector2(76, 0), new Vector2(170, 52), TextAnchor.MiddleLeft, AnchorPresets.MiddleLeft);

            // Carousel arrows
            CreateCircleButton(_homePanel.transform, NitroIconId.Left, new Vector2(0, 0.5f), new Vector2(42, 0), () => bootstrap.PrevCar());
            CreateCircleButton(_homePanel.transform, NitroIconId.Right, new Vector2(1, 0.5f), new Vector2(-42, 0), () => bootstrap.NextCar());

            // Bottom action dock
            var dock = CreateRow(_homePanel.transform, "BottomDock", new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 34), new Vector2(880, 108), 18);
            CreateIconButton(dock.transform, NitroIconId.Garage, NitroPalette.NitroAmber, "GARAGE", () => bootstrap.OpenGarage(), new Vector2(190, 88));
            CreateIconButton(dock.transform, NitroIconId.Track, NitroPalette.HeroCyan, "TRACKS", () => bootstrap.OpenTracks(), new Vector2(190, 88));
            CreateIconButton(dock.transform, NitroIconId.Multiplayer, NitroPalette.ShockwaveViolet, "MULTI", () => bootstrap.OpenLobby(), new Vector2(190, 88));
            var playBtn = CreateIconButton(dock.transform, NitroIconId.Play, NitroPalette.Emerald, "RACE", () => bootstrap.LaunchSoloRace(), new Vector2(250, 96));
            playBtn.GetComponent<Image>().color = new Color(NitroPalette.Emerald.r, NitroPalette.Emerald.g, NitroPalette.Emerald.b, 0.28f);
        }

        private void BuildGaragePanel()
        {
            _garagePanel = CreateFullRect("GaragePanel", _root);
            var topLeft = CreateRow(_garagePanel.transform, "GTopL", new Vector2(0, 1), new Vector2(0, 1), new Vector2(28, -28), new Vector2(360, 74), 12);
            CreateIconButton(topLeft.transform, NitroIconId.Left, NitroPalette.NeonCyan, "", () => bootstrap.ReturnHome(), new Vector2(72, 68));
            var badge = CreateGlassBox("GCar", topLeft.transform, new Vector2(0, 0.5f), new Vector2(0, 0.5f), Vector2.zero, new Vector2(240, 68));
            _garageClass = CreateText(badge.transform, "D", 30, NitroPalette.HeroCyan, new Vector2(16, 0), new Vector2(44, 48), TextAnchor.MiddleCenter, AnchorPresets.MiddleLeft);
            _garageCarCode = CreateText(badge.transform, "GT-R", 26, NitroPalette.PureWhite, new Vector2(68, 0), new Vector2(156, 48), TextAnchor.MiddleLeft, AnchorPresets.MiddleLeft);

            var topRight = CreateGlassBox("GTopR", _garagePanel.transform, new Vector2(1, 1), new Vector2(1, 1), new Vector2(-28, -28), new Vector2(210, 68));
            AddIcon(topRight.transform, NitroIconId.Coin, NitroPalette.NitroAmber, new Vector2(22, 0), new Vector2(32, 32), AnchorPresets.MiddleLeft);
            _garageCredits = CreateText(topRight.transform, "6,000", 28, NitroPalette.NitroAmber, new Vector2(64, 0), new Vector2(130, 48), TextAnchor.MiddleLeft, AnchorPresets.MiddleLeft);

            CreateCircleButton(_garagePanel.transform, NitroIconId.Left, new Vector2(0, 0.5f), new Vector2(42, 48), () => bootstrap.PrevCar());
            CreateCircleButton(_garagePanel.transform, NitroIconId.Right, new Vector2(1, 0.5f), new Vector2(-42, 48), () => bootstrap.NextCar());

            // Bottom dock
            var dock = CreateGlassBox("GDock", _garagePanel.transform, new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 24), new Vector2(1760, 212));
            var tabs = CreateRow(dock.transform, "Tabs", new Vector2(0, 1), new Vector2(0, 1), new Vector2(20, -16), new Vector2(328, 60), 8);
            tabs.GetComponent<HorizontalLayoutGroup>().childAlignment = TextAnchor.MiddleLeft;
            CreateIconButton(tabs.transform, NitroIconId.Garage, NitroPalette.HeroCyan, "", () => { _garageTab = CosmeticCategory.PAINT; RebuildGarageItems(); }, new Vector2(72, 58));
            CreateIconButton(tabs.transform, NitroIconId.Wheel, NitroPalette.NitroAmber, "", () => { _garageTab = CosmeticCategory.WHEELS; RebuildGarageItems(); }, new Vector2(72, 58));
            CreateIconButton(tabs.transform, NitroIconId.Diffuser, NitroPalette.ShockwaveViolet, "", () => { _garageTab = CosmeticCategory.DIFFUSER; RebuildGarageItems(); }, new Vector2(72, 58));
            CreateIconButton(tabs.transform, NitroIconId.LightKit, NitroPalette.Emerald, "", () => { _garageTab = CosmeticCategory.LIGHTS; RebuildGarageItems(); }, new Vector2(72, 58));

            _garageItemsRow = CreateRow(dock.transform, "Items", new Vector2(0, 1), new Vector2(0, 1), new Vector2(368, -16), new Vector2(1196, 60), 8).GetComponent<RectTransform>();
            _garageItemsRow.GetComponent<HorizontalLayoutGroup>().childAlignment = TextAnchor.MiddleLeft;

            var adBtn = CreateIconButton(dock.transform, NitroIconId.AdPlay, NitroPalette.NitroAmber, "30s", () => bootstrap.WatchAdForCurrentLockedCosmetic(_garageTab), new Vector2(150, 60));
            SetAnchored(adBtn.GetComponent<RectTransform>(), new Vector2(1, 1), new Vector2(1, 1), new Vector2(-22, -16), new Vector2(150, 60));
            _garageAdUnlockBtn = adBtn;
            _garageAdUnlockLabel = adBtn.GetComponentInChildren<Text>();

            // Upgrade + Car Unlock Row
            var row2 = CreateRow(dock.transform, "Upgrades", new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 18), new Vector2(1690, 92), 14);
            CreateIconButton(row2.transform, NitroIconId.Nitro, NitroPalette.HeroCyan, "SPD+", () => bootstrap.UpgradeCurrentCar(0), new Vector2(280, 82));
            CreateIconButton(row2.transform, NitroIconId.Play, NitroPalette.Emerald, "ACC+", () => bootstrap.UpgradeCurrentCar(1), new Vector2(280, 82));
            CreateIconButton(row2.transform, NitroIconId.Wheel, NitroPalette.PureWhite, "HND+", () => bootstrap.UpgradeCurrentCar(2), new Vector2(280, 82));
            CreateIconButton(row2.transform, NitroIconId.Nitro, NitroPalette.NitroAmber, "NOS+", () => bootstrap.UpgradeCurrentCar(3), new Vector2(280, 82));
            var carActionBtn = CreateIconButton(row2.transform, NitroIconId.Check, NitroPalette.Emerald, "USE", () => bootstrap.UnlockOrSelectCar(), new Vector2(240, 82));
            _garageCarActionLabel = carActionBtn.GetComponentInChildren<Text>();
            _garageCarAdBtn = CreateIconButton(row2.transform, NitroIconId.AdPlay, NitroPalette.ShockwaveViolet, "60s", () => bootstrap.WatchAdForCurrentSupercar(), new Vector2(170, 82));
        }

        private void RebuildGarageItems()
        {
            if (_garageItemsRow == null || bootstrap == null) return;
            for (int i = _garageItemsRow.childCount - 1; i >= 0; i--)
                Destroy(_garageItemsRow.GetChild(i).gameObject);

            var p = bootstrap.Profile;
            var custom = bootstrap.ActiveGarageCustomization;
            string lockedItemId = null;

            if (_garageTab == CosmeticCategory.PAINT)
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
                        paint.shortCode, () => { bootstrap.SelectPaint(paint.argb); RebuildGarageItems(); }, new Vector2(92, 54));
                    var txt = btn.GetComponentInChildren<Text>();
                    if (txt != null)
                    {
                        txt.fontSize = 15;
                        txt.horizontalOverflow = HorizontalWrapMode.Overflow;
                        txt.rectTransform.anchoredPosition = new Vector2(40, 0);
                        txt.rectTransform.sizeDelta = new Vector2(48, 48);
                    }
                    if (selected) btn.GetComponent<Image>().color = new Color(NitroPalette.HeroCyan.r, NitroPalette.HeroCyan.g, NitroPalette.HeroCyan.b, 0.34f);
                    else if (darkPaint) btn.GetComponent<Image>().color = new Color(0.24f, 0.28f, 0.36f, 0.72f);
                }
            }
            else if (_garageTab == CosmeticCategory.WHEELS)
            {
                for (int i = 0; i < CosmeticCatalog.AllWheels.Length; i++)
                {
                    var s = CosmeticCatalog.AllWheels[i];
                    string id = CosmeticCatalog.WheelItemId(s);
                    bool unlocked = p.unlockedCosmetics.Contains(id);
                    bool selected = custom.wheelStyle == s;
                    if (selected && !unlocked) lockedItemId = id;
                    string label = CosmeticCatalog.ShortCode(s) + (unlocked ? "" : " " + (int)CosmeticCatalog.TierOf(s) + "s");
                    CreateIconButton(_garageItemsRow, unlocked ? NitroIconId.Wheel : NitroIconId.Lock, selected ? NitroPalette.NeonCyan : NitroPalette.MutedSilver,
                        label, () => { bootstrap.SelectWheel(s); RebuildGarageItems(); }, new Vector2(160, 56));
                }
            }
            else if (_garageTab == CosmeticCategory.DIFFUSER)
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
                        label, () => { bootstrap.SelectDiffuser(s); RebuildGarageItems(); }, new Vector2(160, 56));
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
                        label, () => { bootstrap.SelectLightKit(s); RebuildGarageItems(); }, new Vector2(150, 56));
                }
            }

            bool showAd = !string.IsNullOrEmpty(lockedItemId);
            _garageAdUnlockBtn.SetActive(showAd);
            if (showAd)
            {
                int sec = CosmeticCatalog.RequiredAdSecondsForItem(lockedItemId);
                _garageAdUnlockLabel.text = sec + "s";
                _garageAdUnlockBtn.GetComponent<Image>().color = sec >= 60 ? NitroPalette.ShockwaveViolet : NitroPalette.NitroAmber;
            }
        }

        private void BuildTracksPanel()
        {
            _tracksPanel = CreateFullRect("TracksPanel", _root);
            CreateBoxImage(_tracksPanel.transform, NitroPalette.DimBackdrop, Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);
            CreateIconButton(_tracksPanel.transform, NitroIconId.Left, NitroPalette.NeonCyan, "", () => bootstrap.ReturnHome(), new Vector2(72, 68), AnchorPresets.TopLeft, new Vector2(28, -28));
            CreateText(_tracksPanel.transform, "CIRCUITS", 42, NitroPalette.PureWhite, new Vector2(0, -34), new Vector2(400, 64), TextAnchor.MiddleCenter, AnchorPresets.TopCenter);

            var grid = CreateRow(_tracksPanel.transform, "TrackRow", new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0, 20), new Vector2(1680, 240), 16);
            foreach (var tr in TrackCatalog.AllTracks)
            {
                var tid = tr.id;
                CreateIconButton(grid.transform, NitroIconId.Track, tr.biome.accentNeon, tr.code, () => bootstrap.SelectTrack(tid), new Vector2(256, 200));
            }

            var modes = CreateRow(_tracksPanel.transform, "Modes", new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 60), new Vector2(1060, 88), 16);
            CreateIconButton(modes.transform, NitroIconId.Star, NitroPalette.HeroCyan, "CLASSIC", () => bootstrap.SelectMode(RaceMode.CLASSIC), new Vector2(210, 76));
            CreateIconButton(modes.transform, NitroIconId.Nitro, NitroPalette.NitroAmber, "TIME", () => bootstrap.SelectMode(RaceMode.TIME_ATTACK), new Vector2(210, 76));
            CreateIconButton(modes.transform, NitroIconId.Shield, NitroPalette.RaceRed, "ELIM", () => bootstrap.SelectMode(RaceMode.ELIMINATION), new Vector2(210, 76));
            CreateIconButton(modes.transform, NitroIconId.Play, NitroPalette.Emerald, "RACE", () => bootstrap.LaunchSoloRace(), new Vector2(260, 84));
        }

        private void BuildLobbyPanel()
        {
            _lobbyPanel = CreateFullRect("LobbyPanel", _root);
            CreateBoxImage(_lobbyPanel.transform, NitroPalette.DimBackdrop, Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);
            CreateIconButton(_lobbyPanel.transform, NitroIconId.Left, NitroPalette.NeonCyan, "", () => bootstrap.ReturnHome(), new Vector2(72, 68), AnchorPresets.TopLeft, new Vector2(28, -28));
            var card = CreateGlassBox("LobbyCard", _lobbyPanel.transform, new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), Vector2.zero, new Vector2(820, 420));
            _lobbyStatus = CreateText(card.transform, "OFFLINE", 36, NitroPalette.NeonCyan, new Vector2(0, -40), new Vector2(700, 70), TextAnchor.MiddleCenter, AnchorPresets.TopCenter);
            var btns = CreateRow(card.transform, "LobbyBtns", new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 64), new Vector2(700, 96), 18);
            CreateIconButton(btns.transform, NitroIconId.Online, NitroPalette.HeroCyan, "MATCH", () => bootstrap.QuickMatch(), new Vector2(210, 84));
            CreateIconButton(btns.transform, NitroIconId.Multiplayer, NitroPalette.ShockwaveViolet, "ROOM", () => bootstrap.CreateRoom(), new Vector2(210, 84));
            CreateIconButton(btns.transform, NitroIconId.Play, NitroPalette.Emerald, "PLAY", () => bootstrap.LaunchSoloRace(), new Vector2(210, 84));
        }

        private void BuildHudPanel()
        {
            _hudPanel = CreateFullRect("HudPanel", _root);
            var tl = CreateGlassBox("HudTL", _hudPanel.transform, new Vector2(0, 1), new Vector2(0, 1), new Vector2(24, -24), new Vector2(360, 76));
            _hudRank = CreateText(tl.transform, "P1/6", 34, NitroPalette.GoldStar, new Vector2(20, 0), new Vector2(120, 56), TextAnchor.MiddleLeft, AnchorPresets.MiddleLeft);
            _hudLap = CreateText(tl.transform, "L1/2", 28, NitroPalette.PureWhite, new Vector2(146, 0), new Vector2(100, 56), TextAnchor.MiddleLeft, AnchorPresets.MiddleLeft);
            _hudModeBadge = CreateText(tl.transform, "TYO", 22, NitroPalette.HeroCyan, new Vector2(252, 0), new Vector2(90, 56), TextAnchor.MiddleCenter, AnchorPresets.MiddleLeft);

            var tc = CreateGlassBox("HudTC", _hudPanel.transform, new Vector2(0.5f, 1), new Vector2(0.5f, 1), new Vector2(0, -24), new Vector2(220, 64));
            _hudTime = CreateText(tc.transform, "00:00.0", 28, NitroPalette.PureWhite, Vector2.zero, new Vector2(200, 52), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);

            var tr = CreateRow(_hudPanel.transform, "HudTR", new Vector2(1, 1), new Vector2(1, 1), new Vector2(-24, -24), new Vector2(168, 72), 12);
            CreateIconButton(tr.transform, NitroIconId.Camera, NitroPalette.PureWhite, "", () => bootstrap.CycleCamera(), new Vector2(72, 68));
            CreateIconButton(tr.transform, NitroIconId.Pause, NitroPalette.NitroAmber, "", () => bootstrap.PauseRace(), new Vector2(72, 68));

            _hudCountdown = CreateText(_hudPanel.transform, "", 130, NitroPalette.NitroAmber, Vector2.zero, new Vector2(460, 180), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);

            // Speedometer & Nitro bar (raised cleanly above NOS button)
            var speedBox = CreateGlassBox("SpeedBox", _hudPanel.transform, new Vector2(1, 0), new Vector2(1, 0), new Vector2(-28, 166), new Vector2(260, 108));
            _hudSpeed = CreateText(speedBox.transform, "0", 62, NitroPalette.NeonCyan, new Vector2(0, 10), new Vector2(190, 74), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
            CreateText(speedBox.transform, "KM/H", 18, NitroPalette.MutedSilver, new Vector2(0, -34), new Vector2(120, 24), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);

            var nitroTrack = CreateBoxImage(_hudPanel.transform, NitroPalette.GlassPanel, new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 32), new Vector2(540, 26));
            var fillGo = new GameObject("NitroFill");
            fillGo.transform.SetParent(nitroTrack.transform, false);
            _hudNitroFill = fillGo.AddComponent<Image>();
            _hudNitroFill.sprite = ProceduralIconFactory.RoundedPanel();
            _hudNitroFill.type = Image.Type.Filled;
            _hudNitroFill.fillMethod = Image.FillMethod.Horizontal;
            _hudNitroFill.color = NitroPalette.NeonCyan;
            Stretch(fillGo.GetComponent<RectTransform>());

            // Touch racing controls
            CreateHoldButton(_hudPanel.transform, NitroIconId.Left, AnchorPresets.BottomLeft, new Vector2(28, 28), held => touchLeftHeld = held);
            CreateHoldButton(_hudPanel.transform, NitroIconId.Right, AnchorPresets.BottomLeft, new Vector2(168, 28), held => touchRightHeld = held);
            CreateHoldButton(_hudPanel.transform, NitroIconId.Wheel, AnchorPresets.BottomRight, new Vector2(-176, 28), held => touchDriftHeld = held);
            CreateIconButton(_hudPanel.transform, NitroIconId.Nitro, NitroPalette.NitroAmber, "NOS", () => bootstrap.TriggerNitro(), new Vector2(128, 112), AnchorPresets.BottomRight, new Vector2(-28, 28));
        }

        private void BuildPausePanel()
        {
            _pausePanel = CreateFullRect("PausePanel", _root);
            CreateBoxImage(_pausePanel.transform, NitroPalette.DimBackdrop, Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);
            var card = CreateGlassBox("PauseCard", _pausePanel.transform, new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), Vector2.zero, new Vector2(720, 420));

            var shieldRow = CreateRow(card.transform, "ShieldRow", new Vector2(0.5f, 1), new Vector2(0.5f, 1), new Vector2(0, -34), new Vector2(360, 52), 10);
            _pauseShieldIcon = AddIcon(shieldRow.transform, NitroIconId.Shield, NitroPalette.Emerald, Vector2.zero, new Vector2(34, 34), AnchorPresets.MiddleCenter);
            _pausePatchLabel = CreateText(shieldRow.transform, SecurityPatchManager.DefaultPatchLevel, 26, NitroPalette.Emerald, Vector2.zero, new Vector2(200, 40), TextAnchor.MiddleLeft, AnchorPresets.MiddleCenter);

            var acts = CreateRow(card.transform, "PauseActs", new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0, 10), new Vector2(620, 96), 18);
            CreateIconButton(acts.transform, NitroIconId.SoundOn, NitroPalette.PureWhite, "SFX", () => bootstrap.ToggleSound(), new Vector2(180, 82));
            CreateIconButton(acts.transform, NitroIconId.Play, NitroPalette.Emerald, "GO", () => bootstrap.ResumeOrCloseSettings(), new Vector2(180, 82));
            CreateIconButton(acts.transform, NitroIconId.Garage, NitroPalette.NitroAmber, "HOME", () => bootstrap.ReturnHome(), new Vector2(180, 82));
        }

        private void BuildResultsPanel()
        {
            _resultsPanel = CreateFullRect("ResultsPanel", _root);
            CreateBoxImage(_resultsPanel.transform, NitroPalette.DimBackdrop, Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);
            var card = CreateGlassBox("ResCard", _resultsPanel.transform, new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), Vector2.zero, new Vector2(760, 480));
            _resultsRank = CreateText(card.transform, "P1", 86, NitroPalette.GoldStar, new Vector2(0, 130), new Vector2(400, 100), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
            _resultsStars = CreateText(card.transform, "3/3 ★", 36, NitroPalette.GoldStar, new Vector2(0, 56), new Vector2(300, 50), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
            _resultsTime = CreateText(card.transform, "00:45.2", 34, NitroPalette.PureWhite, new Vector2(-140, -6), new Vector2(240, 48), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
            _resultsCoins = CreateText(card.transform, "+2,500", 34, NitroPalette.NitroAmber, new Vector2(140, -6), new Vector2(240, 48), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);
            _resultsStats = CreateText(card.transform, "KO 0 • STUNT 0", 24, NitroPalette.HeroCyan, new Vector2(0, -58), new Vector2(460, 38), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);

            var btns = CreateRow(card.transform, "ResBtns", new Vector2(0.5f, 0), new Vector2(0.5f, 0), new Vector2(0, 44), new Vector2(640, 90), 18);
            CreateIconButton(btns.transform, NitroIconId.Garage, NitroPalette.MutedSilver, "HOME", () => bootstrap.ReturnHome(), new Vector2(180, 78));
            CreateIconButton(btns.transform, NitroIconId.Track, NitroPalette.HeroCyan, "AGAIN", () => bootstrap.LaunchSoloRace(), new Vector2(180, 78));
            CreateIconButton(btns.transform, NitroIconId.Play, NitroPalette.Emerald, "NEXT", () => bootstrap.NextTrackRace(), new Vector2(180, 78));
        }

        private void BuildAdPanel()
        {
            _adPanel = CreateFullRect("AdPanel", _root);
            CreateBoxImage(_adPanel.transform, NitroPalette.DeepVoid, Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);

            var card = CreateGlassBox("AdStage", _adPanel.transform, new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0, 20), new Vector2(1180, 560));
            CreateText(card.transform, "AD", 22, NitroPalette.MutedSilver, new Vector2(28, -24), new Vector2(60, 32), TextAnchor.MiddleLeft, AnchorPresets.TopLeft);
            _adTimerText = CreateText(card.transform, "30s", 34, NitroPalette.PureWhite, new Vector2(-34, -24), new Vector2(110, 44), TextAnchor.MiddleRight, AnchorPresets.TopRight);
            _adCodeText = CreateText(card.transform, "APEX-GT", 78, NitroPalette.NeonCyan, Vector2.zero, new Vector2(820, 120), TextAnchor.MiddleCenter, AnchorPresets.MiddleCenter);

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

            // Forfeit confirm modal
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
        // Layout & Control Builders (100% NitroPalette-sourced)
        // ---------------------------------------------------------------------

        private enum AnchorPresets { TopLeft, TopCenter, TopRight, MiddleLeft, MiddleCenter, BottomLeft, BottomRight }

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
            img.color = NitroPalette.GlassPanel;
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
            img.color = new Color(accent.r, accent.g, accent.b, 0.22f);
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
                AddIcon(go.transform, icon, accent, new Vector2(16, 0), new Vector2(Mathf.Min(34f, size.y * 0.45f), Mathf.Min(34f, size.y * 0.45f)), AnchorPresets.MiddleLeft);
                CreateText(go.transform, label, size.y > 70 ? 24 : 18, NitroPalette.PureWhite, new Vector2(54, 0), new Vector2(size.x - 62, size.y), TextAnchor.MiddleCenter, AnchorPresets.MiddleLeft);
            }
            return go;
        }

        private void CreateCircleButton(Transform parent, NitroIconId icon, Vector2 anchor, Vector2 pos, Action onClick)
        {
            var go = CreateIconButton(parent, icon, NitroPalette.PureWhite, "", onClick, new Vector2(72, 72));
            SetAnchored(go.GetComponent<RectTransform>(), anchor, anchor, pos, new Vector2(72, 72));
        }

        private void CreateHoldButton(Transform parent, NitroIconId icon, AnchorPresets anchor, Vector2 pos, Action<bool> onHold)
        {
            var go = CreateIconButton(parent, icon, NitroPalette.HeroCyan, "", null, new Vector2(124, 112), anchor, pos);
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
