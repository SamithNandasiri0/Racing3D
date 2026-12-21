using System;
using System.Collections.Generic;
using UnityEngine;

namespace NitroApex.Core
{
    public enum SupercarId
    {
        NISSAN_GTR_NISMO,
        PORSCHE_911_GT3_RS,
        LAMBORGHINI_HURACAN,
        MCLAREN_P1_GTR,
        FERRARI_SF90,
        BUGATTI_CHIRON_SS,
        KOENIGSEGG_JESKO,
        ASTON_MARTIN_VALKYRIE
    }

    public enum CarClass
    {
        D,
        C,
        B,
        A,
        S
    }

    public enum EngineType
    {
        V6_TT,
        FLAT_6,
        V8_HYBRID,
        V8_TT,
        V10,
        V12,
        W16
    }

    public enum TrackId
    {
        TOKYO_NEON,
        NEVADA_CANYON,
        ALPINE_SUMMIT,
        MIAMI_COAST,
        ICELAND_VOLCANO,
        MONACO_HARBOR
    }

    public enum RaceMode
    {
        CLASSIC,
        TIME_ATTACK,
        ELIMINATION
    }

    public enum ControlMode
    {
        TOUCH_STEER,
        TILT_GYRO,
        STEERING_WHEEL
    }

    public enum ConnectionMode
    {
        OFFLINE,
        ONLINE
    }

    public enum CameraMode
    {
        CHASE_CLOSE,
        CHASE_FAR,
        BUMPER
    }

    public enum NitroStage
    {
        NONE,
        NORMAL,
        PERFECT,
        SHOCKWAVE
    }

    public enum AppScreen
    {
        HOME,
        GARAGE,
        TRACK_SELECT,
        MULTIPLAYER_LOBBY,
        RACING,
        PAUSED,
        RESULTS
    }

    public enum RacePhase
    {
        COUNTDOWN,
        RACING,
        FINISHED
    }

    public enum SpoilerStyle
    {
        LOW_GT,
        SWAN_NECK,
        FORGED_WING,
        ACTIVE_PISTON,
        TWIN_FIN_HYPER,
        VENTURI_BLADE
    }

    public enum TaillightStyle
    {
        QUAD_RINGS,
        LIGHT_BAR,
        Y_BLADE,
        BOOMERANG_LED,
        TWIN_SQUARES,
        FULL_BLADE
    }

    public enum CosmeticTier
    {
        FREE = 0,
        STANDARD_30S = 30,
        PREMIUM_60S = 60
    }

    public enum CosmeticCategory
    {
        PAINT,
        WHEELS,
        DIFFUSER,
        LIGHTS
    }

    public enum WheelStyle
    {
        TWIN_5_SPOKE,
        TURBINE_AERO,
        FORGED_GOLD_MESH,
        NEON_RING_CARBON
    }

    public enum DiffuserStyle
    {
        STOCK_AERO,
        STREET_DIFFUSER,
        GT3_CARBON_DIFFUSER,
        HYPER_PLASMA_DIFFUSER
    }

    public enum LightKitStyle
    {
        XENON_WHITE,
        CYBER_CYAN,
        SOLAR_GOLD,
        DEMON_CRIMSON,
        HYPER_VIOLET
    }

    public enum RampType
    {
        BARREL_ROLL,
        FLAT_JUMP
    }

    public enum SceneryTheme
    {
        TOKYO_CYBER,
        NEVADA_MESA,
        ALPINE_PEAKS,
        MIAMI_PALMS,
        ICELAND_LAVA,
        MONACO_MARINA
    }

    [Serializable]
    public struct SupercarVisualParams
    {
        public float bodyLength;
        public float bodyWidth;
        public float bodyHeight;
        public float wheelbase;
        public float trackWidth;
        public float wheelRadius;
        public float wheelWidth;
        public float noseSlope;
        public float cabinWidthRatio;
        public float cabinApexOffsetZ;
        public SpoilerStyle spoilerStyle;
        public TaillightStyle taillightStyle;
        public bool dualExhaustSplit;
        public bool quadCenterExhaust;
    }

    [Serializable]
    public class SupercarSpec
    {
        public SupercarId id;
        public string shortCode;
        public string displayName;
        public CarClass carClass;
        public float topSpeedKmh;
        public float accelRating;
        public float handlingRating;
        public float nitroRating;
        public float massKg;
        public float downforceFactor;
        public float dragCoeff;
        public EngineType engineType;
        public int unlockPrice;
        public int defaultPaintArgb;
        public int defaultUnderglowArgb;
        public SupercarVisualParams visual;

        public float EffectiveTopSpeedKmh(CarUpgradeState up) => topSpeedKmh * (1f + up.speedLevel * 0.025f);
        public float EffectiveAccel(CarUpgradeState up) => accelRating * (1f + up.accelLevel * 0.04f);
        public float EffectiveHandling(CarUpgradeState up) => handlingRating * (1f + up.handlingLevel * 0.04f);
        public float EffectiveNitro(CarUpgradeState up) => nitroRating * (1f + up.nitroLevel * 0.05f);
    }

    [Serializable]
    public class CarUpgradeState
    {
        public int speedLevel;
        public int accelLevel;
        public int handlingLevel;
        public int nitroLevel;

        public CarUpgradeState Clone() => new CarUpgradeState
        {
            speedLevel = speedLevel,
            accelLevel = accelLevel,
            handlingLevel = handlingLevel,
            nitroLevel = nitroLevel
        };
    }

    [Serializable]
    public class CarCustomization
    {
        public int paintArgb;
        public int underglowArgb;
        public WheelStyle wheelStyle = WheelStyle.TWIN_5_SPOKE;
        public DiffuserStyle diffuserStyle = DiffuserStyle.STOCK_AERO;
        public LightKitStyle lightKitStyle = LightKitStyle.XENON_WHITE;

        public CarCustomization Clone() => new CarCustomization
        {
            paintArgb = paintArgb,
            underglowArgb = underglowArgb,
            wheelStyle = wheelStyle,
            diffuserStyle = diffuserStyle,
            lightKitStyle = lightKitStyle
        };
    }

    [Serializable]
    public struct TrackWaypoint
    {
        public Vector3 pos;
        public float bankRad;
        public float halfWidth;
    }

    [Serializable]
    public struct RampSpec
    {
        public float distanceS;
        public float lateralOffset;
        public float halfWidth;
        public float length;
        public float height;
        public RampType type;
    }

    [Serializable]
    public struct BoostPadSpec
    {
        public float distanceS;
        public float lateralOffset;
        public float width;
        public float length;
    }

    [Serializable]
    public struct NitroBottleSpec
    {
        public int id;
        public float distanceS;
        public float lateralOffset;
        public bool isGold;
    }

    [Serializable]
    public struct BiomeVisuals
    {
        public Color skyZenith;
        public Color skyHorizon;
        public Color sunColor;
        public Vector3 sunDirection;
        public Color asphaltTint;
        public float asphaltWetness;
        public Color fogColor;
        public float fogDensity;
        public Color accentNeon;
        public SceneryTheme sceneryTheme;
    }

    [Serializable]
    public class TrackSpec
    {
        public TrackId id;
        public string code;
        public string displayName;
        public int defaultLaps;
        public int difficulty;
        public List<TrackWaypoint> waypoints;
        public List<RampSpec> ramps;
        public List<BoostPadSpec> boostPads;
        public List<NitroBottleSpec> nitroBottles;
        public BiomeVisuals biome;
    }

    [Serializable]
    public class RacerResultRow
    {
        public int rank;
        public string badge;
        public SupercarId carId;
        public long finishTimeMs;
        public bool isPlayer;
        public bool eliminated;
    }

    [Serializable]
    public class RaceResult
    {
        public TrackId trackId;
        public RaceMode raceMode;
        public int playerRank;
        public long totalTimeMs;
        public bool isNewBest;
        public int starsEarned;
        public int coinsEarned;
        public int takedowns;
        public int stunts;
        public List<RacerResultRow> standings = new List<RacerResultRow>();
    }

    [Serializable]
    public class LeaderboardEntry
    {
        public int rank;
        public string badge;
        public string carId;
        public long timeMs;
    }

    [Serializable]
    public class DiscoveredLanRoom
    {
        public string roomCode;
        public string hostIp;
        public int port;
        public int playerCount;
        public string trackCode;
    }

    [Serializable]
    public class LobbyState
    {
        public ConnectionMode connectionMode = ConnectionMode.OFFLINE;
        public bool isConnected;
        public bool isSearching;
        public bool inRoom;
        public string roomCode = "";
        public bool isHost;
        public TrackId trackId = TrackId.TOKYO_NEON;
        public RaceMode raceMode = RaceMode.CLASSIC;
        public bool fillWithAi = true;
        public int playerCount = 1;
        public bool raceStarted;
        public int pingMs = -1;
        public string statusCode = "IDLE";
    }

    [Serializable]
    public class CarUpgradeEntry
    {
        public string carId;
        public CarUpgradeState state = new CarUpgradeState();
    }

    [Serializable]
    public class CarCustomEntry
    {
        public string carId;
        public CarCustomization customization = new CarCustomization();
    }

    [Serializable]
    public class TrackIntEntry
    {
        public string trackId;
        public int value;
    }

    [Serializable]
    public class TrackLongEntry
    {
        public string trackId;
        public long value;
    }

    /// <summary>
    /// JsonUtility-compatible encrypted profile container. Zero device identifiers stored.
    /// </summary>
    [Serializable]
    public class PlayerProfile
    {
        public string playerId = "apex_local";
        public string badge = "APEX";
        public int credits = 6000;
        public SupercarId selectedCarId = SupercarId.NISSAN_GTR_NISMO;
        public TrackId selectedTrackId = TrackId.TOKYO_NEON;
        public RaceMode selectedRaceMode = RaceMode.CLASSIC;
        public List<string> unlockedCars = new List<string>();
        public List<CarUpgradeEntry> upgrades = new List<CarUpgradeEntry>();
        public List<CarCustomEntry> customizations = new List<CarCustomEntry>();
        public List<TrackLongEntry> bestTimesMs = new List<TrackLongEntry>();
        public List<TrackIntEntry> trackStars = new List<TrackIntEntry>();
        public ControlMode controlMode = ControlMode.TOUCH_STEER;
        public bool autoAccel = true;
        public float tiltSensitivity = 1.0f;
        public bool soundEnabled = true;
        public ConnectionMode connectionMode = ConnectionMode.OFFLINE;
        public string serverUrl = "http://127.0.0.1:8080";
        public List<string> unlockedCosmetics = new List<string>();
        public int completedMissions;
        public int adsWatchedCount;

        public bool IsCarUnlocked(SupercarId carId) => unlockedCars.Contains(carId.ToString());

        public void UnlockCar(SupercarId carId)
        {
            string key = carId.ToString();
            if (!unlockedCars.Contains(key)) unlockedCars.Add(key);
        }

        public CarUpgradeState GetUpgrade(SupercarId carId)
        {
            string key = carId.ToString();
            for (int i = 0; i < upgrades.Count; i++)
            {
                if (upgrades[i].carId == key) return upgrades[i].state;
            }
            var s = new CarUpgradeState();
            upgrades.Add(new CarUpgradeEntry { carId = key, state = s });
            return s;
        }

        public CarCustomization GetCustomization(SupercarId carId)
        {
            string key = carId.ToString();
            for (int i = 0; i < customizations.Count; i++)
            {
                if (customizations[i].carId == key) return customizations[i].customization;
            }
            var spec = SupercarCatalog.Get(carId);
            var c = new CarCustomization
            {
                paintArgb = spec.defaultPaintArgb,
                underglowArgb = spec.defaultUnderglowArgb,
                wheelStyle = WheelStyle.TWIN_5_SPOKE,
                diffuserStyle = DiffuserStyle.STOCK_AERO,
                lightKitStyle = LightKitStyle.XENON_WHITE
            };
            customizations.Add(new CarCustomEntry { carId = key, customization = c });
            return c;
        }

        public void SetCustomization(SupercarId carId, CarCustomization c)
        {
            string key = carId.ToString();
            for (int i = 0; i < customizations.Count; i++)
            {
                if (customizations[i].carId == key)
                {
                    customizations[i].customization = c.Clone();
                    return;
                }
            }
            customizations.Add(new CarCustomEntry { carId = key, customization = c.Clone() });
        }

        public int GetTrackStars(TrackId trackId)
        {
            string key = trackId.ToString();
            for (int i = 0; i < trackStars.Count; i++)
                if (trackStars[i].trackId == key) return trackStars[i].value;
            return 0;
        }

        public void SetTrackStars(TrackId trackId, int stars)
        {
            string key = trackId.ToString();
            int clamped = Mathf.Clamp(stars, 0, 3);
            for (int i = 0; i < trackStars.Count; i++)
            {
                if (trackStars[i].trackId == key)
                {
                    if (clamped > trackStars[i].value) trackStars[i].value = clamped;
                    return;
                }
            }
            trackStars.Add(new TrackIntEntry { trackId = key, value = clamped });
        }

        public int TotalStars()
        {
            int sum = 0;
            for (int i = 0; i < trackStars.Count; i++) sum += trackStars[i].value;
            return sum;
        }

        public long GetBestTime(TrackId trackId)
        {
            string key = trackId.ToString();
            for (int i = 0; i < bestTimesMs.Count; i++)
                if (bestTimesMs[i].trackId == key) return bestTimesMs[i].value;
            return 0L;
        }

        public bool UpdateBestTime(TrackId trackId, long timeMs)
        {
            if (timeMs <= 0L) return false;
            string key = trackId.ToString();
            for (int i = 0; i < bestTimesMs.Count; i++)
            {
                if (bestTimesMs[i].trackId == key)
                {
                    if (timeMs < bestTimesMs[i].value)
                    {
                        bestTimesMs[i].value = timeMs;
                        return true;
                    }
                    return false;
                }
            }
            bestTimesMs.Add(new TrackLongEntry { trackId = key, value = timeMs });
            return true;
        }
    }

    public static class EconomyMath
    {
        public static int UpgradeCost(CarClass carClass, int currentLevel)
        {
            int baseCost;
            switch (carClass)
            {
                case CarClass.D: baseCost = 500; break;
                case CarClass.C: baseCost = 900; break;
                case CarClass.B: baseCost = 1400; break;
                case CarClass.A: baseCost = 2200; break;
                default: baseCost = 3400; break;
            }
            return baseCost + currentLevel * (baseCost / 2);
        }

        public static Color ClassColor(CarClass carClass)
        {
            switch (carClass)
            {
                case CarClass.D: return NitroPalette.HeroCyan;
                case CarClass.C: return NitroPalette.Emerald;
                case CarClass.B: return NitroPalette.NitroAmber;
                case CarClass.A: return NitroPalette.RaceRed;
                default: return NitroPalette.ShockwaveViolet;
            }
        }
    }
}
