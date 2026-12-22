using System.IO;
using NitroApex.Core;
using NitroApex.Security;
using UnityEngine;

namespace NitroApex.Data
{
    public class ProfileRepository
    {
        private const string FileName = "nitro_profile_v2.enc";
        private readonly string _filePath;
        private readonly SecurityVault _vault;

        public ProfileRepository()
        {
            _vault = new SecurityVault(Application.identifier);
            _filePath = Path.Combine(Application.persistentDataPath, FileName);
        }

        public PlayerProfile LoadProfile()
        {
            try
            {
                if (!File.Exists(_filePath))
                {
                    var created = SecurityVault.CreateDefaultProfile();
                    SaveProfile(created);
                    return created;
                }
                string raw = File.ReadAllText(_filePath);
                string plain = _vault.DecryptOrMigrate(raw);
                if (string.IsNullOrEmpty(plain))
                {
                    // Tampered or corrupted ciphertext: reset safely
                    var reset = SecurityVault.CreateDefaultProfile();
                    SaveProfile(reset);
                    return reset;
                }
                var parsed = JsonUtility.FromJson<PlayerProfile>(plain);
                var clean = SecurityVault.SanitizeProfileInvariants(parsed);
                if (!_vault.IsEncryptedPayload(raw)) SaveProfile(clean);
                return clean;
            }
            catch
            {
                return SecurityVault.CreateDefaultProfile();
            }
        }

        public void SaveProfile(PlayerProfile profile)
        {
            try
            {
                var clean = SecurityVault.SanitizeProfileInvariants(profile);
                string json = JsonUtility.ToJson(clean);
                string encrypted = _vault.Encrypt(json);
                string tmp = _filePath + ".tmp";
                File.WriteAllText(tmp, encrypted);
                if (File.Exists(_filePath)) File.Delete(_filePath);
                File.Move(tmp, _filePath);
            }
            catch
            {
                // Ignore transient I/O errors without leaking sensitive details
            }
        }

        public PlayerProfile DeleteAllLocalData()
        {
            try
            {
                if (File.Exists(_filePath)) File.Delete(_filePath);
                string tmp = _filePath + ".tmp";
                if (File.Exists(tmp)) File.Delete(tmp);
            }
            catch
            {
                // Ignore transient I/O errors
            }
            var fresh = SecurityVault.CreateDefaultProfile();
            SaveProfile(fresh);
            return fresh;
        }
    }
}
