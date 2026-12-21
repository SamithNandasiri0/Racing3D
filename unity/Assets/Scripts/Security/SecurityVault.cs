using System;
using System.Collections.Generic;
using System.IO;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
using NitroApex.Core;
using UnityEngine;

namespace NitroApex.Security
{
    /// <summary>
    /// Portable Encrypt-then-MAC (AES-256-CBC + HMAC-SHA256) integrity vault for PlayerProfile.
    /// Compiles and runs identically on Unity Editor, Windows, Android IL2CPP, and WebGL.
    /// Stores zero hardware or device identifiers.
    /// </summary>
    public class SecurityVault
    {
        public const string PrefixV2 = "v2:";
        private const int IvBytes = 16;
        private const int MacBytes = 32;
        private static readonly byte[] AadBytes = Encoding.UTF8.GetBytes("NitroApexUnityVaultV2");
        private static readonly Regex BadgeCleanRegex = new Regex("[^A-Z0-9_\\- ]");

        private readonly byte[] _encKey;
        private readonly byte[] _macKey;

        public SecurityVault(string appNamespace = "com.nitroapex.racing3d.unity")
        {
            using (var sha = SHA256.Create())
            {
                _encKey = sha.ComputeHash(Encoding.UTF8.GetBytes(appNamespace + "|enc_v2"));
                _macKey = sha.ComputeHash(Encoding.UTF8.GetBytes(appNamespace + "|mac_v2"));
            }
        }

        public bool IsEncryptedPayload(string raw) => !string.IsNullOrEmpty(raw) && raw.StartsWith(PrefixV2, StringComparison.Ordinal);

        public string Encrypt(string plainJson)
        {
            byte[] plainBytes = Encoding.UTF8.GetBytes(plainJson ?? string.Empty);
            byte[] iv = new byte[IvBytes];
            using (var rng = RandomNumberGenerator.Create()) rng.GetBytes(iv);

            byte[] cipherBytes;
            using (var aes = Aes.Create())
            {
                aes.KeySize = 256;
                aes.Mode = CipherMode.CBC;
                aes.Padding = PaddingMode.PKCS7;
                aes.Key = _encKey;
                aes.IV = iv;
                using (var ms = new MemoryStream())
                using (var cs = new CryptoStream(ms, aes.CreateEncryptor(), CryptoStreamMode.Write))
                {
                    cs.Write(plainBytes, 0, plainBytes.Length);
                    cs.FlushFinalBlock();
                    cipherBytes = ms.ToArray();
                }
            }

            byte[] mac = ComputeMac(iv, cipherBytes);
            return PrefixV2 + Convert.ToBase64String(iv) + ":" + Convert.ToBase64String(cipherBytes) + ":" + Convert.ToBase64String(mac);
        }

        public string DecryptOrMigrate(string raw)
        {
            if (string.IsNullOrWhiteSpace(raw)) return null;
            string trimmed = raw.Trim();
            if (trimmed.StartsWith("{", StringComparison.Ordinal)) return trimmed; // seamless legacy migration
            if (!trimmed.StartsWith(PrefixV2, StringComparison.Ordinal)) return null;

            string[] parts = trimmed.Substring(PrefixV2.Length).Split(':');
            if (parts.Length != 3) return null;

            try
            {
                byte[] iv = Convert.FromBase64String(parts[0]);
                byte[] cipherBytes = Convert.FromBase64String(parts[1]);
                byte[] storedMac = Convert.FromBase64String(parts[2]);
                if (iv.Length != IvBytes || storedMac.Length != MacBytes || cipherBytes.Length == 0) return null;

                byte[] expectedMac = ComputeMac(iv, cipherBytes);
                if (!ConstantTimeEquals(expectedMac, storedMac)) return null;

                using (var aes = Aes.Create())
                {
                    aes.KeySize = 256;
                    aes.Mode = CipherMode.CBC;
                    aes.Padding = PaddingMode.PKCS7;
                    aes.Key = _encKey;
                    aes.IV = iv;
                    using (var ms = new MemoryStream())
                    using (var cs = new CryptoStream(ms, aes.CreateDecryptor(), CryptoStreamMode.Write))
                    {
                        cs.Write(cipherBytes, 0, cipherBytes.Length);
                        cs.FlushFinalBlock();
                        return Encoding.UTF8.GetString(ms.ToArray());
                    }
                }
            }
            catch
            {
                return null;
            }
        }

        private byte[] ComputeMac(byte[] iv, byte[] cipherBytes)
        {
            using (var hmac = new HMACSHA256(_macKey))
            {
                hmac.TransformBlock(AadBytes, 0, AadBytes.Length, null, 0);
                hmac.TransformBlock(iv, 0, iv.Length, null, 0);
                hmac.TransformFinalBlock(cipherBytes, 0, cipherBytes.Length);
                return hmac.Hash;
            }
        }

        private static bool ConstantTimeEquals(byte[] a, byte[] b)
        {
            if (a == null || b == null || a.Length != b.Length) return false;
            int diff = 0;
            for (int i = 0; i < a.Length; i++) diff |= a[i] ^ b[i];
            return diff == 0;
        }

        public static string SanitizeBadge(string raw)
        {
            if (string.IsNullOrWhiteSpace(raw)) return "APEX";
            string upper = raw.Trim().ToUpperInvariant();
            string cleaned = BadgeCleanRegex.Replace(upper, string.Empty);
            if (cleaned.Length > 12) cleaned = cleaned.Substring(0, 12);
            cleaned = cleaned.Trim();
            return string.IsNullOrEmpty(cleaned) ? "APEX" : cleaned;
        }

        public static PlayerProfile SanitizeProfileInvariants(PlayerProfile profile)
        {
            if (profile == null) return CreateDefaultProfile();
            profile.badge = SanitizeBadge(profile.badge);
            profile.credits = Mathf.Clamp(profile.credits, 0, 999999999);
            profile.tiltSensitivity = float.IsNaN(profile.tiltSensitivity) || float.IsInfinity(profile.tiltSensitivity)
                ? 1.0f : Mathf.Clamp(profile.tiltSensitivity, 0.4f, 2.2f);
            profile.completedMissions = Mathf.Max(0, profile.completedMissions);
            profile.adsWatchedCount = Mathf.Max(0, profile.adsWatchedCount);

            if (profile.unlockedCars == null) profile.unlockedCars = new List<string>();
            for (int i = 0; i < SupercarCatalog.StarterUnlocked.Length; i++)
                profile.UnlockCar(SupercarCatalog.StarterUnlocked[i]);

            if (!profile.IsCarUnlocked(profile.selectedCarId))
                profile.selectedCarId = SupercarId.NISSAN_370Z_NISMO;

            if (profile.carAdProgress == null) profile.carAdProgress = new List<CarAdProgressEntry>();
            for (int i = profile.carAdProgress.Count - 1; i >= 0; i--)
            {
                var entry = profile.carAdProgress[i];
                if (entry == null || string.IsNullOrEmpty(entry.carId))
                {
                    profile.carAdProgress.RemoveAt(i);
                    continue;
                }
                if (Enum.TryParse(entry.carId, out SupercarId cid))
                {
                    var spec = SupercarCatalog.Get(cid);
                    entry.watchedCount = Mathf.Clamp(entry.watchedCount, 0, Math.Max(0, spec.unlockAdCount));
                }
                else
                {
                    profile.carAdProgress.RemoveAt(i);
                }
            }

            if (profile.upgrades == null) profile.upgrades = new List<CarUpgradeEntry>();
            for (int i = 0; i < profile.upgrades.Count; i++)
            {
                var u = profile.upgrades[i].state;
                u.speedLevel = Mathf.Clamp(u.speedLevel, 0, 5);
                u.accelLevel = Mathf.Clamp(u.accelLevel, 0, 5);
                u.handlingLevel = Mathf.Clamp(u.handlingLevel, 0, 5);
                u.nitroLevel = Mathf.Clamp(u.nitroLevel, 0, 5);
            }

            if (profile.trackStars == null) profile.trackStars = new List<TrackIntEntry>();
            for (int i = 0; i < profile.trackStars.Count; i++)
                profile.trackStars[i].value = Mathf.Clamp(profile.trackStars[i].value, 0, 3);

            if (profile.bestTimesMs == null) profile.bestTimesMs = new List<TrackLongEntry>();
            profile.bestTimesMs.RemoveAll(e => e == null || e.value <= 0L);

            if (profile.unlockedCosmetics == null) profile.unlockedCosmetics = new List<string>();
            var defaults = CosmeticCatalog.DefaultUnlockedIds();
            for (int i = 0; i < defaults.Count; i++)
            {
                if (!profile.unlockedCosmetics.Contains(defaults[i]))
                    profile.unlockedCosmetics.Add(defaults[i]);
            }

            return profile;
        }

        public static PlayerProfile CreateDefaultProfile()
        {
            var p = new PlayerProfile
            {
                playerId = "apex_" + Guid.NewGuid().ToString("N").Substring(0, 8),
                badge = "APEX",
                credits = 500,
                selectedCarId = SupercarId.NISSAN_370Z_NISMO,
                selectedTrackId = TrackId.TOKYO_NEON,
                selectedRaceMode = RaceMode.CLASSIC,
                unlockedCosmetics = CosmeticCatalog.DefaultUnlockedIds(),
                carAdProgress = new List<CarAdProgressEntry>()
            };
            for (int i = 0; i < SupercarCatalog.StarterUnlocked.Length; i++)
                p.UnlockCar(SupercarCatalog.StarterUnlocked[i]);
            return p;
        }
    }
}
