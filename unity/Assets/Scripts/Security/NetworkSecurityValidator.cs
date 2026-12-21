using System;
using System.Collections.Generic;

namespace NitroApex.Security
{
    /// <summary>
    /// Enforces privacy-safe User-Agent, strict HTTPS/WSS transport in release builds,
    /// scheme/credential filtering, and RFC 1918 private LAN validation.
    /// </summary>
    public static class NetworkSecurityValidator
    {
        public const string PrivacyUserAgent = "NitroApex3D/1.0";
        private const int MaxUrlLength = 256;
        private static readonly HashSet<string> LoopbackHosts = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
        {
            "10.0.2.2", "127.0.0.1", "localhost"
        };

        public static string SanitizeServerUrl(string raw, bool allowCleartextNonLoopback)
        {
            if (string.IsNullOrWhiteSpace(raw)) return null;
            string trimmed = raw.Trim().TrimEnd('/');
            if (trimmed.Length == 0 || trimmed.Length > MaxUrlLength) return null;
            if (trimmed.Contains("@")) return null;
            for (int i = 0; i < trimmed.Length; i++)
            {
                char ch = trimmed[i];
                if (char.IsWhiteSpace(ch) || ch < 0x20 || ch == 0x7F) return null;
            }

            string withScheme;
            if (trimmed.StartsWith("http://", StringComparison.OrdinalIgnoreCase) ||
                trimmed.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
            {
                withScheme = trimmed;
            }
            else if (trimmed.StartsWith("ws://", StringComparison.OrdinalIgnoreCase))
            {
                withScheme = "http://" + trimmed.Substring(5);
            }
            else if (trimmed.StartsWith("wss://", StringComparison.OrdinalIgnoreCase))
            {
                withScheme = "https://" + trimmed.Substring(6);
            }
            else if (trimmed.Contains("://"))
            {
                return null;
            }
            else
            {
                string hostPart = trimmed.Split('/')[0].Split(':')[0].ToLowerInvariant();
                bool useHttp = LoopbackHosts.Contains(hostPart) || (allowCleartextNonLoopback && IsPrivateLanIpv4(hostPart));
                withScheme = (useHttp ? "http://" : "https://") + trimmed;
            }

            if (!Uri.TryCreate(withScheme, UriKind.Absolute, out Uri uri)) return null;
            string scheme = uri.Scheme.ToLowerInvariant();
            if (scheme != "http" && scheme != "https") return null;
            if (string.IsNullOrEmpty(uri.Host) || !string.IsNullOrEmpty(uri.UserInfo)) return null;

            bool isLoopback = LoopbackHosts.Contains(uri.Host);
            if (scheme == "http" && !isLoopback && !allowCleartextNonLoopback) return null;

            string portSuffix = uri.IsDefaultPort ? "" : ":" + uri.Port;
            string path = uri.AbsolutePath.TrimEnd('/');
            return scheme + "://" + uri.Host.ToLowerInvariant() + portSuffix + path;
        }

        public static bool IsPrivateLanIpv4(string ip)
        {
            if (string.IsNullOrWhiteSpace(ip)) return false;
            string[] parts = ip.Trim().Split('.');
            if (parts.Length != 4) return false;
            int[] octets = new int[4];
            for (int i = 0; i < 4; i++)
            {
                if (parts[i].Length == 0 || parts[i].Length > 3) return false;
                if (!int.TryParse(parts[i], out int v) || v < 0 || v > 255) return false;
                octets[i] = v;
            }
            int a = octets[0], b = octets[1];
            return a == 10
                || (a == 172 && b >= 16 && b <= 31)
                || (a == 192 && b == 168)
                || (a == 127 && b == 0 && octets[2] == 0 && octets[3] == 1);
        }
    }
}
