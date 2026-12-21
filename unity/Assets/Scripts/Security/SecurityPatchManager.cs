using System;
using UnityEngine;

namespace NitroApex.Security
{
    [Serializable]
    public class SecurityPatchInfo
    {
        public string securityPatchLevel;
        public string minSupportedPatchLevel;
        public int patchCadenceDays = 60;
        public bool forceUpdate;
    }

    public class SecurityStatus
    {
        public string localPatchLevel;
        public string minSupportedPatchLevel;
        public string serverPatchLevel;
        public bool updateRecommended;
        public bool updateRequired;
        public bool privacyShieldActive = true;
    }

    public class SecurityPatchManager
    {
        public const string DefaultPatchLevel = "2026.12.1";
        public const int PatchCycleDays = 60;

        private readonly string _localPatchLevel;

        public SecurityPatchManager(string localPatchLevel = DefaultPatchLevel)
        {
            _localPatchLevel = string.IsNullOrWhiteSpace(localPatchLevel) ? DefaultPatchLevel : localPatchLevel.Trim();
        }

        public SecurityStatus InitialStatus() => new SecurityStatus
        {
            localPatchLevel = _localPatchLevel,
            minSupportedPatchLevel = _localPatchLevel,
            serverPatchLevel = _localPatchLevel,
            updateRecommended = false,
            updateRequired = false,
            privacyShieldActive = true
        };

        public SecurityStatus Evaluate(SecurityPatchInfo info)
        {
            if (info == null || string.IsNullOrWhiteSpace(info.securityPatchLevel)) return InitialStatus();
            string minSup = string.IsNullOrWhiteSpace(info.minSupportedPatchLevel) ? info.securityPatchLevel : info.minSupportedPatchLevel;
            bool belowMin = ComparePatchLevels(_localPatchLevel, minSup) < 0;
            bool behind = ComparePatchLevels(_localPatchLevel, info.securityPatchLevel) < 0;
            return new SecurityStatus
            {
                localPatchLevel = _localPatchLevel,
                minSupportedPatchLevel = minSup,
                serverPatchLevel = info.securityPatchLevel,
                updateRecommended = behind || belowMin,
                updateRequired = info.forceUpdate && belowMin,
                privacyShieldActive = true
            };
        }

        public static int ComparePatchLevels(string a, string b)
        {
            string[] pa = (a ?? "").Trim().Split('.');
            string[] pb = (b ?? "").Trim().Split('.');
            int max = Math.Max(pa.Length, pb.Length);
            for (int i = 0; i < max; i++)
            {
                int va = (i < pa.Length && int.TryParse(pa[i], out int xa)) ? xa : 0;
                int vb = (i < pb.Length && int.TryParse(pb[i], out int xb)) ? xb : 0;
                if (va != vb) return va.CompareTo(vb);
            }
            return 0;
        }

        public static SecurityPatchInfo DecodePatchInfoJson(string json)
        {
            if (string.IsNullOrWhiteSpace(json)) return null;
            try
            {
                var info = JsonUtility.FromJson<SecurityPatchInfo>(json);
                if (info == null || string.IsNullOrWhiteSpace(info.securityPatchLevel)) return null;
                if (info.patchCadenceDays <= 0) info.patchCadenceDays = PatchCycleDays;
                return info;
            }
            catch
            {
                return null;
            }
        }
    }
}
