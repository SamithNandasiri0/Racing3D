using System;
using System.Collections;
using System.Collections.Generic;
using System.Net.WebSockets;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using NitroApex.Core;
using NitroApex.Security;
using UnityEngine;
using UnityEngine.Networking;

namespace NitroApex.Network
{
    [Serializable]
    public class DailyChallengeResponse
    {
        public string trackId;
        public string raceMode;
    }

    /// <summary>
    /// Privacy-preserving client reusing the existing Node.js multiplayer backend (server/server.js).
    /// Sends generic User-Agent ("NitroApex3D/1.0") and enforces strict HTTPS/WSS validation in release.
    /// </summary>
    public class MultiplayerClient : MonoBehaviour
    {
        public LobbyState lobby = new LobbyState();
        public bool serverOnline;
        public List<LeaderboardEntry> leaderboard = new List<LeaderboardEntry>();

        private ClientWebSocket _ws;
        private CancellationTokenSource _cts;
        private string _baseUrl = "http://127.0.0.1:8080";
        private string _playerId = "apex_local";
        private string _badge = "APEX";
        private SupercarId _carId = SupercarId.NISSAN_GTR_NISMO;
        private Action<SecurityPatchInfo> _onPatchInfo;

        public void Configure(string serverUrl, string playerId, string badge, SupercarId carId, Action<SecurityPatchInfo> onPatchInfo)
        {
#if UNITY_EDITOR || DEVELOPMENT_BUILD
            bool allowCleartext = true;
#else
            bool allowCleartext = false;
#endif
            string safe = NetworkSecurityValidator.SanitizeServerUrl(serverUrl, allowCleartext);
            _baseUrl = safe ?? "http://127.0.0.1:8080";
            _playerId = playerId;
            _badge = SecurityVault.SanitizeBadge(badge);
            _carId = carId;
            _onPatchInfo = onPatchInfo;
        }

        public void RefreshServerHealthAndPatch()
        {
            StartCoroutine(FetchHealthAndPatchCoroutine());
        }

        private IEnumerator FetchHealthAndPatchCoroutine()
        {
            using (var req = UnityWebRequest.Get(_baseUrl + "/api/health"))
            {
                req.SetRequestHeader("User-Agent", NetworkSecurityValidator.PrivacyUserAgent);
                req.timeout = 3;
                yield return req.SendWebRequest();
                serverOnline = (req.result == UnityWebRequest.Result.Success && req.responseCode == 200);
                lobby.isConnected = serverOnline;
                lobby.statusCode = serverOnline ? "ONLINE" : "OFFLINE";
            }

            if (serverOnline)
            {
                using (var patchReq = UnityWebRequest.Get(_baseUrl + "/api/security/patch-info"))
                {
                    patchReq.SetRequestHeader("User-Agent", NetworkSecurityValidator.PrivacyUserAgent);
                    patchReq.timeout = 3;
                    yield return patchReq.SendWebRequest();
                    if (patchReq.result == UnityWebRequest.Result.Success && patchReq.responseCode == 200)
                    {
                        var info = SecurityPatchManager.DecodePatchInfoJson(patchReq.downloadHandler.text);
                        if (info != null) _onPatchInfo?.Invoke(info);
                    }
                }
            }
        }

        public void SubmitScore(TrackId trackId, long timeMs)
        {
            if (!serverOnline || timeMs < 15000L) return;
            StartCoroutine(PostScoreCoroutine(trackId, timeMs));
        }

        private IEnumerator PostScoreCoroutine(TrackId trackId, long timeMs)
        {
            string url = _baseUrl + "/api/leaderboards/" + trackId;
            string json = "{\"badge\":\"" + _badge + "\",\"carId\":\"" + _carId + "\",\"timeMs\":" + timeMs + "}";
            using (var req = new UnityWebRequest(url, "POST"))
            {
                req.uploadHandler = new UploadHandlerRaw(Encoding.UTF8.GetBytes(json));
                req.downloadHandler = new DownloadHandlerBuffer();
                req.SetRequestHeader("Content-Type", "application/json");
                req.SetRequestHeader("User-Agent", NetworkSecurityValidator.PrivacyUserAgent);
                req.timeout = 4;
                yield return req.SendWebRequest();
            }
        }

        public async void QuickMatch(TrackId trackId, RaceMode mode)
        {
            await EnsureWebSocketAndSend("{\"type\":\"quick_match\",\"playerId\":\"" + _playerId + "\",\"badge\":\"" + _badge + "\",\"carId\":\"" + _carId + "\",\"trackId\":\"" + trackId + "\",\"raceMode\":\"" + mode + "\"}");
            lobby.isSearching = true;
            lobby.statusCode = "SEARCH";
        }

        public async void CreateRoom(TrackId trackId, RaceMode mode)
        {
            await EnsureWebSocketAndSend("{\"type\":\"create_room\",\"playerId\":\"" + _playerId + "\",\"badge\":\"" + _badge + "\",\"carId\":\"" + _carId + "\",\"trackId\":\"" + trackId + "\",\"raceMode\":\"" + mode + "\",\"fillWithAi\":true}");
            lobby.statusCode = "CREATING";
        }

        public void LeaveRoom()
        {
            try
            {
                _cts?.Cancel();
                _ws?.Dispose();
            }
            catch { }
            _ws = null;
            _cts = null;
            lobby.inRoom = false;
            lobby.roomCode = "";
            lobby.isSearching = false;
            lobby.raceStarted = false;
            lobby.statusCode = serverOnline ? "ONLINE" : "IDLE";
        }

        private async Task EnsureWebSocketAndSend(string payload)
        {
            try
            {
                if (_ws == null || _ws.State != WebSocketState.Open)
                {
                    _ws?.Dispose();
                    _ws = new ClientWebSocket();
                    _ws.Options.SetRequestHeader("User-Agent", NetworkSecurityValidator.PrivacyUserAgent);
                    _cts = new CancellationTokenSource();
                    string wsUrl = _baseUrl.Replace("https://", "wss://").Replace("http://", "ws://");
                    await _ws.ConnectAsync(new Uri(wsUrl), _cts.Token);
                    lobby.isConnected = true;
                    _ = Task.Run(() => ReceiveLoop(_ws, _cts.Token));
                }
                byte[] bytes = Encoding.UTF8.GetBytes(payload);
                await _ws.SendAsync(new ArraySegment<byte>(bytes), WebSocketMessageType.Text, true, _cts.Token);
            }
            catch
            {
                lobby.statusCode = "ERR";
                serverOnline = false;
            }
        }

        private async Task ReceiveLoop(ClientWebSocket ws, CancellationToken ct)
        {
            var buf = new byte[8192];
            try
            {
                while (ws.State == WebSocketState.Open && !ct.IsCancellationRequested)
                {
                    var res = await ws.ReceiveAsync(new ArraySegment<byte>(buf), ct);
                    if (res.MessageType == WebSocketMessageType.Close) break;
                    string msg = Encoding.UTF8.GetString(buf, 0, res.Count);
                    if (msg.Contains("\"room_state\""))
                    {
                        lobby.inRoom = true;
                        lobby.isSearching = false;
                        lobby.statusCode = "ROOM";
                    }
                    else if (msg.Contains("\"race_started\""))
                    {
                        lobby.raceStarted = true;
                        lobby.statusCode = "RACE";
                    }
                }
            }
            catch { }
        }

        private void OnDestroy()
        {
            LeaveRoom();
        }
    }
}
