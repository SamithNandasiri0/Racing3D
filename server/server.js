'use strict';

const http = require('http');
const crypto = require('crypto');
const { URL } = require('url');

const WS_GUID = '258EAFA5-E914-47DA-95CA-C5AB0DC85B11';
const MAX_HTTP_BODY_BYTES = 2 * 1024 * 1024;
const MAX_WS_FRAME_BYTES = 128 * 1024;
const MAX_CLIENTS = 1000;
const MAX_ROOMS = 500;
const MAX_LEADERBOARD_ENTRIES = 20;
const MAX_ROOM_PLAYERS = 6;
const MAX_GHOST_FRAMES = 6000;
const SECURITY_PATCH_LEVEL = '2026.12.1';
const MIN_SUPPORTED_PATCH_LEVEL = '2026.12.1';

const TRACK_IDS = [
  'TOKYO_NEON',
  'NEVADA_CANYON',
  'ALPINE_SUMMIT',
  'MIAMI_COAST',
  'ICELAND_VOLCANO',
  'MONACO_HARBOR'
];

const CAR_IDS = [
  'NISSAN_GTR_NISMO',
  'PORSCHE_911_GT3_RS',
  'LAMBORGHINI_HURACAN',
  'MCLAREN_P1_GTR',
  'FERRARI_SF90',
  'BUGATTI_CHIRON_SS',
  'KOENIGSEGG_JESKO',
  'ASTON_MARTIN_VALKYRIE'
];

const RACE_MODES = ['CLASSIC', 'TIME_ATTACK', 'ELIMINATION'];

const AI_PAINT_COLORS = [
  0xFF00E5FF | 0,
  0xFFFF1E42 | 0,
  0xFFFF9E00 | 0,
  0xFF00E676 | 0,
  0xFFE100FF | 0,
  0xFF2962FF | 0
];

const AI_UNDERGLOW_COLORS = [
  0xFF00F0FF | 0,
  0xFFFF006E | 0,
  0xFFFFAA00 | 0,
  0xFF00FF87 | 0
];

function createSeedLeaderboards() {
  return {
    TOKYO_NEON: [
      { badge: 'RYU', carId: 'KOENIGSEGG_JESKO', timeMs: 54280 },
      { badge: 'KAI', carId: 'BUGATTI_CHIRON_SS', timeMs: 55640 },
      { badge: 'NOVA', carId: 'ASTON_MARTIN_VALKYRIE', timeMs: 56910 },
      { badge: 'VEX', carId: 'FERRARI_SF90', timeMs: 58350 },
      { badge: 'ZED', carId: 'MCLAREN_P1_GTR', timeMs: 59820 },
      { badge: 'ACE', carId: 'LAMBORGHINI_HURACAN', timeMs: 61490 },
      { badge: 'LUX', carId: 'PORSCHE_911_GT3_RS', timeMs: 63110 },
      { badge: 'JAX', carId: 'NISSAN_GTR_NISMO', timeMs: 64980 }
    ],
    NEVADA_CANYON: [
      { badge: 'APEX', carId: 'BUGATTI_CHIRON_SS', timeMs: 58120 },
      { badge: 'DUST', carId: 'KOENIGSEGG_JESKO', timeMs: 59440 },
      { badge: 'VEX', carId: 'ASTON_MARTIN_VALKYRIE', timeMs: 60890 },
      { badge: 'SOL', carId: 'FERRARI_SF90', timeMs: 62170 },
      { badge: 'KAI', carId: 'MCLAREN_P1_GTR', timeMs: 63650 },
      { badge: 'NEO', carId: 'LAMBORGHINI_HURACAN', timeMs: 65420 },
      { badge: 'RUSH', carId: 'PORSCHE_911_GT3_RS', timeMs: 67290 },
      { badge: 'MAX', carId: 'NISSAN_GTR_NISMO', timeMs: 69150 }
    ],
    ALPINE_SUMMIT: [
      { badge: 'KAI', carId: 'ASTON_MARTIN_VALKYRIE', timeMs: 61340 },
      { badge: 'ICE', carId: 'KOENIGSEGG_JESKO', timeMs: 62780 },
      { badge: 'ZED', carId: 'MCLAREN_P1_GTR', timeMs: 64150 },
      { badge: 'NOVA', carId: 'FERRARI_SF90', timeMs: 65620 },
      { badge: 'RYU', carId: 'BUGATTI_CHIRON_SS', timeMs: 67010 },
      { badge: 'BLITZ', carId: 'PORSCHE_911_GT3_RS', timeMs: 68840 },
      { badge: 'FOX', carId: 'LAMBORGHINI_HURACAN', timeMs: 70620 },
      { badge: 'JET', carId: 'NISSAN_GTR_NISMO', timeMs: 72540 }
    ],
    MIAMI_COAST: [
      { badge: 'NOVA', carId: 'BUGATTI_CHIRON_SS', timeMs: 51890 },
      { badge: 'MIAMI', carId: 'KOENIGSEGG_JESKO', timeMs: 53040 },
      { badge: 'ACE', carId: 'FERRARI_SF90', timeMs: 54480 },
      { badge: 'WAVE', carId: 'ASTON_MARTIN_VALKYRIE', timeMs: 55890 },
      { badge: 'SKY', carId: 'MCLAREN_P1_GTR', timeMs: 57260 },
      { badge: 'SUN', carId: 'LAMBORGHINI_HURACAN', timeMs: 58950 },
      { badge: 'VEE', carId: 'PORSCHE_911_GT3_RS', timeMs: 60410 },
      { badge: 'RAY', carId: 'NISSAN_GTR_NISMO', timeMs: 62120 }
    ],
    ICELAND_VOLCANO: [
      { badge: 'VEX', carId: 'ASTON_MARTIN_VALKYRIE', timeMs: 63450 },
      { badge: 'LAVA', carId: 'KOENIGSEGG_JESKO', timeMs: 64920 },
      { badge: 'ASH', carId: 'BUGATTI_CHIRON_SS', timeMs: 66340 },
      { badge: 'FURY', carId: 'FERRARI_SF90', timeMs: 67890 },
      { badge: 'CRUX', carId: 'MCLAREN_P1_GTR', timeMs: 69510 },
      { badge: 'PYRO', carId: 'LAMBORGHINI_HURACAN', timeMs: 71280 },
      { badge: 'ORION', carId: 'PORSCHE_911_GT3_RS', timeMs: 73150 },
      { badge: 'KNOX', carId: 'NISSAN_GTR_NISMO', timeMs: 75020 }
    ],
    MONACO_HARBOR: [
      { badge: 'ZED', carId: 'FERRARI_SF90', timeMs: 82400 },
      { badge: 'MONTE', carId: 'ASTON_MARTIN_VALKYRIE', timeMs: 83950 },
      { badge: 'KAI', carId: 'KOENIGSEGG_JESKO', timeMs: 85620 },
      { badge: 'VIP', carId: 'MCLAREN_P1_GTR', timeMs: 87140 },
      { badge: 'ROYAL', carId: 'BUGATTI_CHIRON_SS', timeMs: 88900 },
      { badge: 'GT3', carId: 'PORSCHE_911_GT3_RS', timeMs: 90760 },
      { badge: 'LUX', carId: 'LAMBORGHINI_HURACAN', timeMs: 92840 },
      { badge: 'ZERO', carId: 'NISSAN_GTR_NISMO', timeMs: 95120 }
    ]
  };
}

function sanitizeBadge(raw) {
  if (typeof raw !== 'string') return 'RACER';
  const cleaned = raw.trim().toUpperCase().replace(/[^A-Z0-9_\- ]/g, '').slice(0, 12).trim();
  return cleaned.length > 0 ? cleaned : 'RACER';
}

function stripDangerousKeys(value) {
  if (Array.isArray(value)) {
    return value.map((item) => stripDangerousKeys(item));
  }
  if (value && typeof value === 'object') {
    const clean = Object.create(null);
    for (const [k, v] of Object.entries(value)) {
      if (k === '__proto__' || k === 'constructor' || k === 'prototype') continue;
      clean[k] = stripDangerousKeys(v);
    }
    return clean;
  }
  return value;
}

function validTrackId(raw, fallback = null) {
  return TRACK_IDS.includes(raw) ? raw : fallback;
}

function validCarId(raw, fallback = 'NISSAN_GTR_NISMO') {
  return CAR_IDS.includes(raw) ? raw : fallback;
}

function validRaceMode(raw, fallback = 'CLASSIC') {
  return RACE_MODES.includes(raw) ? raw : fallback;
}

function toInt32(val, fallback) {
  const n = Number(val);
  return Number.isFinite(n) ? (n | 0) : (fallback | 0);
}

function formatLeaderboardEntries(list) {
  return list
    .slice()
    .sort((a, b) => a.timeMs - b.timeMs)
    .slice(0, MAX_LEADERBOARD_ENTRIES)
    .map((entry, idx) => ({
      rank: idx + 1,
      badge: entry.badge,
      carId: entry.carId,
      timeMs: entry.timeMs
    }));
}

function sanitizeGhostFrames(rawFrames) {
  if (!Array.isArray(rawFrames)) return [];
  const out = [];
  const limit = Math.min(rawFrames.length, MAX_GHOST_FRAMES);
  for (let i = 0; i < limit; i++) {
    const f = rawFrames[i];
    if (!f || typeof f !== 'object') continue;
    const nums = [f.timeMs, f.x, f.y, f.z, f.fx, f.fy, f.fz, f.ux, f.uy, f.uz];
    if (nums.some((v) => !Number.isFinite(Number(v)))) continue;
    out.push({
      timeMs: Math.max(0, Math.round(Number(f.timeMs))),
      x: Number(f.x),
      y: Number(f.y),
      z: Number(f.z),
      fx: Number(f.fx),
      fy: Number(f.fy),
      fz: Number(f.fz),
      ux: Number(f.ux),
      uy: Number(f.uy),
      uz: Number(f.uz)
    });
  }
  return out;
}

function encodeWsFrame(opcode, payloadBuffer) {
  const payload = Buffer.isBuffer(payloadBuffer) ? payloadBuffer : Buffer.from(payloadBuffer || '');
  const len = payload.length;
  let header;
  if (len < 126) {
    header = Buffer.allocUnsafe(2);
    header[0] = 0x80 | (opcode & 0x0f);
    header[1] = len;
  } else if (len <= 0xffff) {
    header = Buffer.allocUnsafe(4);
    header[0] = 0x80 | (opcode & 0x0f);
    header[1] = 126;
    header.writeUInt16BE(len, 2);
  } else {
    header = Buffer.allocUnsafe(10);
    header[0] = 0x80 | (opcode & 0x0f);
    header[1] = 127;
    header.writeBigUInt64BE(BigInt(len), 2);
  }
  return Buffer.concat([header, payload]);
}

function createServer(options = {}) {
  const MIN_VALID_RACE_TIME_MS = options.minValidRaceTimeMs ?? 15000;
  const MAX_VALID_RACE_TIME_MS = options.maxValidRaceTimeMs ?? 3600000;
  const MAX_WS_MESSAGES_PER_SEC = options.maxWsMessagesPerSec ?? 120;
  const MAX_SCORE_POSTS_PER_MINUTE = options.maxScorePostsPerMinute ?? 20;

  const leaderboards = createSeedLeaderboards();
  const ghosts = {};
  const bestGhostTimeMs = {};
  for (const t of TRACK_IDS) {
    ghosts[t] = [];
    bestGhostTimeMs[t] = null;
  }

  const clients = new Set();
  const rooms = new Map(); // code -> room
  const scoreRateByIp = new Map(); // ip -> number[] timestamps in last 60s

  function sendJsonHttp(res, statusCode, bodyObj) {
    const json = JSON.stringify(bodyObj);
    res.writeHead(statusCode, {
      'Content-Type': 'application/json; charset=utf-8',
      'Access-Control-Allow-Origin': '*',
      'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
      'Access-Control-Allow-Headers': 'Content-Type, Authorization',
      'X-Content-Type-Options': 'nosniff',
      'X-Frame-Options': 'DENY',
      'Referrer-Policy': 'no-referrer',
      'Cache-Control': 'no-store',
      'Content-Security-Policy': "default-src 'none'",
      'Content-Length': Buffer.byteLength(json)
    });
    res.end(json);
  }

  function readJsonBody(req) {
    return new Promise((resolve, reject) => {
      const chunks = [];
      let total = 0;
      req.on('data', (chunk) => {
        total += chunk.length;
        if (total > MAX_HTTP_BODY_BYTES) {
          reject(new Error('PAYLOAD_TOO_LARGE'));
          req.destroy();
          return;
        }
        chunks.push(chunk);
      });
      req.on('end', () => {
        try {
          const text = Buffer.concat(chunks).toString('utf8').trim();
          const parsed = text.length > 0 ? JSON.parse(text) : {};
          resolve(stripDangerousKeys(parsed));
        } catch (err) {
          reject(new Error('INVALID_JSON'));
        }
      });
      req.on('error', reject);
    });
  }

  function sendWs(client, opcode, payload) {
    if (!client || client.closed || !client.socket || client.socket.destroyed || !client.socket.writable) {
      return;
    }
    try {
      client.socket.write(encodeWsFrame(opcode, payload));
    } catch (_) {
      // Ignore write failures on dying sockets
    }
  }

  function sendWsJson(client, obj) {
    sendWs(client, 0x1, Buffer.from(JSON.stringify(obj), 'utf8'));
  }

  function broadcastRoom(room, obj, excludeClient = null) {
    if (!room) return;
    const frame = encodeWsFrame(0x1, Buffer.from(JSON.stringify(obj), 'utf8'));
    for (const p of room.players) {
      const c = p.client;
      if (c && c !== excludeClient && !c.closed && c.socket && c.socket.writable && !c.socket.destroyed) {
        try {
          c.socket.write(frame);
        } catch (_) {
          // Ignore write failures on dying sockets
        }
      }
    }
  }

  function serializePlayer(p) {
    return {
      id: p.id,
      badge: p.badge,
      carId: p.carId,
      paintArgb: p.paintArgb,
      underglowArgb: p.underglowArgb,
      slotIndex: p.slotIndex,
      isHost: Boolean(p.isHost),
      isReady: Boolean(p.isReady),
      isAi: Boolean(p.isAi)
    };
  }

  function serializeRoom(room) {
    return {
      code: room.code,
      hostId: room.hostId,
      trackId: room.trackId,
      raceMode: room.raceMode,
      fillAi: room.fillAi,
      raceStarted: room.raceStarted,
      players: room.players
        .slice()
        .sort((a, b) => a.slotIndex - b.slotIndex)
        .map(serializePlayer)
    };
  }

  function generateRoomCode() {
    for (let attempt = 0; attempt < 200; attempt++) {
      const code = String(Math.floor(Math.random() * 10000)).padStart(4, '0');
      if (!rooms.has(code)) return code;
    }
    let fallback = 1000;
    while (rooms.has(String(fallback).padStart(4, '0'))) {
      fallback++;
    }
    return String(fallback).padStart(4, '0');
  }

  function nextFreeSlot(room) {
    const used = new Set(room.players.map((p) => p.slotIndex));
    for (let i = 0; i < MAX_ROOM_PLAYERS; i++) {
      if (!used.has(i)) return i;
    }
    return -1;
  }

  function makeHumanPlayer(client, slotIndex, isHost) {
    return {
      id: client.playerId,
      badge: client.badge,
      carId: client.carId,
      paintArgb: client.paintArgb,
      underglowArgb: client.underglowArgb,
      slotIndex,
      isHost,
      isReady: false,
      isAi: false,
      client
    };
  }

  function leaveCurrentRoom(client) {
    if (!client.roomCode) return;
    const room = rooms.get(client.roomCode);
    client.roomCode = null;
    if (!room) return;

    const idx = room.players.findIndex((p) => p.client === client);
    if (idx !== -1) {
      room.players.splice(idx, 1);
    }

    if (room.players.length === 0) {
      rooms.delete(room.code);
      return;
    }

    if (!room.players.some((p) => p.id === room.hostId)) {
      room.players.sort((a, b) => a.slotIndex - b.slotIndex);
      room.hostId = room.players[0].id;
      for (let i = 0; i < room.players.length; i++) {
        room.players[i].isHost = i === 0;
      }
    }

    broadcastRoom(room, { type: 'room_state', ...serializeRoom(room) });
  }

  function buildGridPlayers(room) {
    const sortedHumans = room.players
      .slice()
      .sort((a, b) => a.slotIndex - b.slotIndex)
      .map((p, idx) => ({
        id: p.id,
        badge: p.badge,
        carId: p.carId,
        paintArgb: p.paintArgb,
        underglowArgb: p.underglowArgb,
        slotIndex: idx,
        isHost: p.isHost,
        isReady: true,
        isAi: false
      }));

    const grid = sortedHumans.slice();
    if (room.fillAi) {
      let aiIndex = 1;
      for (let slot = sortedHumans.length; slot < MAX_ROOM_PLAYERS; slot++) {
        const carId = CAR_IDS[(slot + 2) % CAR_IDS.length];
        grid.push({
          id: `ai_${room.code}_${aiIndex}`,
          badge: `BOT-${aiIndex}`,
          carId,
          paintArgb: AI_PAINT_COLORS[slot % AI_PAINT_COLORS.length],
          underglowArgb: AI_UNDERGLOW_COLORS[slot % AI_UNDERGLOW_COLORS.length],
          slotIndex: slot,
          isHost: false,
          isReady: true,
          isAi: true
        });
        aiIndex++;
      }
    }
    return grid;
  }

  function handleWsMessage(client, msg) {
    if (!msg || typeof msg !== 'object') return;
    const now = Date.now();
    if (now - client.wsWindowStart >= 1000) {
      client.wsWindowStart = now;
      client.wsMsgCount = 0;
    }
    client.wsMsgCount += 1;
    if (client.wsMsgCount > MAX_WS_MESSAGES_PER_SEC) {
      if (client.wsMsgCount === MAX_WS_MESSAGES_PER_SEC + 1) {
        sendWsJson(client, { type: 'error', code: 'RATE_LIMITED', message: 'Too many messages' });
      }
      if (client.wsMsgCount > MAX_WS_MESSAGES_PER_SEC * 2) {
        sendWs(client, 0x8, Buffer.from([0x03, 0xf0]));
        closeClient(client, false);
      }
      return;
    }
    const type = String(msg.type || '');

    switch (type) {
      case 'hello': {
        if (typeof msg.playerId === 'string' && msg.playerId.trim().length > 0) {
          client.playerId = msg.playerId.trim().slice(0, 48);
        }
        if (msg.badge !== undefined) client.badge = sanitizeBadge(msg.badge);
        if (msg.carId !== undefined) client.carId = validCarId(msg.carId, client.carId);
        if (msg.paintArgb !== undefined) client.paintArgb = toInt32(msg.paintArgb, client.paintArgb);
        if (msg.underglowArgb !== undefined) client.underglowArgb = toInt32(msg.underglowArgb, client.underglowArgb);

        if (client.roomCode) {
          const room = rooms.get(client.roomCode);
          const p = room && room.players.find((x) => x.client === client);
          if (p) {
            const wasHost = room.hostId === p.id;
            p.id = client.playerId;
            p.badge = client.badge;
            p.carId = client.carId;
            p.paintArgb = client.paintArgb;
            p.underglowArgb = client.underglowArgb;
            if (wasHost) room.hostId = p.id;
            broadcastRoom(room, { type: 'room_state', ...serializeRoom(room) });
          }
        }
        sendWsJson(client, {
          type: 'hello_ack',
          playerId: client.playerId,
          serverTime: Date.now()
        });
        break;
      }

      case 'create_room': {
        leaveCurrentRoom(client);
        if (rooms.size >= MAX_ROOMS) {
          sendWsJson(client, { type: 'error', code: 'SERVER_BUSY', message: 'Room capacity reached' });
          return;
        }
        const code = generateRoomCode();
        const room = {
          code,
          hostId: client.playerId,
          trackId: validTrackId(msg.trackId, 'TOKYO_NEON'),
          raceMode: validRaceMode(msg.raceMode, 'CLASSIC'),
          fillAi: msg.fillAi !== undefined ? Boolean(msg.fillAi) : true,
          isPublic: Boolean(msg.isPublic),
          raceStarted: false,
          players: [makeHumanPlayer(client, 0, true)],
          gridPlayers: [],
          finishes: new Map(),
          createdAt: Date.now()
        };
        rooms.set(code, room);
        client.roomCode = code;
        sendWsJson(client, { type: 'room_state', ...serializeRoom(room) });
        break;
      }

      case 'join_room': {
        const code = String(msg.code || '').trim();
        const room = rooms.get(code);
        if (!room) {
          sendWsJson(client, { type: 'error', code: 'ROOM_NOT_FOUND', message: 'Room not found' });
          return;
        }
        if (room.raceStarted) {
          sendWsJson(client, { type: 'error', code: 'RACE_IN_PROGRESS', message: 'Race already started' });
          return;
        }
        if (room.players.length >= MAX_ROOM_PLAYERS) {
          sendWsJson(client, { type: 'error', code: 'ROOM_FULL', message: 'Room is full' });
          return;
        }
        if (client.roomCode !== code) {
          leaveCurrentRoom(client);
          const slot = nextFreeSlot(room);
          if (slot < 0) {
            sendWsJson(client, { type: 'error', code: 'ROOM_FULL', message: 'Room is full' });
            return;
          }
          room.players.push(makeHumanPlayer(client, slot, false));
          client.roomCode = code;
        }
        broadcastRoom(room, { type: 'room_state', ...serializeRoom(room) });
        break;
      }

      case 'quick_match': {
        if (msg.carId !== undefined) client.carId = validCarId(msg.carId, client.carId);
        if (msg.badge !== undefined) client.badge = sanitizeBadge(msg.badge);
        if (msg.paintArgb !== undefined) client.paintArgb = toInt32(msg.paintArgb, client.paintArgb);
        if (msg.underglowArgb !== undefined) client.underglowArgb = toInt32(msg.underglowArgb, client.underglowArgb);

        const desiredTrack = validTrackId(msg.trackId, 'TOKYO_NEON');
        const desiredMode = validRaceMode(msg.raceMode, 'CLASSIC');
        leaveCurrentRoom(client);

        let targetRoom = null;
        for (const candidate of rooms.values()) {
          if (
            candidate.isPublic &&
            !candidate.raceStarted &&
            candidate.players.length < MAX_ROOM_PLAYERS &&
            candidate.trackId === desiredTrack &&
            candidate.raceMode === desiredMode
          ) {
            targetRoom = candidate;
            break;
          }
        }
        if (!targetRoom) {
          for (const candidate of rooms.values()) {
            if (candidate.isPublic && !candidate.raceStarted && candidate.players.length < MAX_ROOM_PLAYERS) {
              targetRoom = candidate;
              break;
            }
          }
        }

        if (targetRoom) {
          const slot = nextFreeSlot(targetRoom);
          targetRoom.players.push(makeHumanPlayer(client, slot, false));
          client.roomCode = targetRoom.code;
          broadcastRoom(targetRoom, { type: 'room_state', ...serializeRoom(targetRoom) });
        } else {
          if (rooms.size >= MAX_ROOMS) {
            sendWsJson(client, { type: 'error', code: 'SERVER_BUSY', message: 'Room capacity reached' });
            return;
          }
          const code = generateRoomCode();
          const room = {
            code,
            hostId: client.playerId,
            trackId: desiredTrack,
            raceMode: desiredMode,
            fillAi: true,
            isPublic: true,
            raceStarted: false,
            players: [makeHumanPlayer(client, 0, true)],
            gridPlayers: [],
            finishes: new Map(),
            createdAt: Date.now()
          };
          rooms.set(code, room);
          client.roomCode = code;
          sendWsJson(client, { type: 'room_state', ...serializeRoom(room) });
        }
        break;
      }

      case 'leave_room': {
        leaveCurrentRoom(client);
        sendWsJson(client, { type: 'left_room' });
        break;
      }

      case 'update_car': {
        if (msg.carId !== undefined) client.carId = validCarId(msg.carId, client.carId);
        if (msg.paintArgb !== undefined) client.paintArgb = toInt32(msg.paintArgb, client.paintArgb);
        if (msg.underglowArgb !== undefined) client.underglowArgb = toInt32(msg.underglowArgb, client.underglowArgb);
        if (msg.badge !== undefined) client.badge = sanitizeBadge(msg.badge);

        const room = client.roomCode ? rooms.get(client.roomCode) : null;
        if (room) {
          const p = room.players.find((x) => x.client === client);
          if (p) {
            p.carId = client.carId;
            p.paintArgb = client.paintArgb;
            p.underglowArgb = client.underglowArgb;
            p.badge = client.badge;
          }
          broadcastRoom(room, { type: 'room_state', ...serializeRoom(room) });
        }
        break;
      }

      case 'update_room': {
        const room = client.roomCode ? rooms.get(client.roomCode) : null;
        if (!room) return;
        if (room.hostId !== client.playerId) {
          sendWsJson(client, { type: 'error', code: 'NOT_HOST', message: 'Only room host can update settings' });
          return;
        }
        if (msg.trackId !== undefined) room.trackId = validTrackId(msg.trackId, room.trackId);
        if (msg.raceMode !== undefined) room.raceMode = validRaceMode(msg.raceMode, room.raceMode);
        if (msg.fillAi !== undefined) room.fillAi = Boolean(msg.fillAi);
        broadcastRoom(room, { type: 'room_state', ...serializeRoom(room) });
        break;
      }

      case 'toggle_ready': {
        const room = client.roomCode ? rooms.get(client.roomCode) : null;
        if (!room) return;
        const p = room.players.find((x) => x.client === client);
        if (!p) return;
        p.isReady = msg.ready !== undefined ? Boolean(msg.ready) : !p.isReady;
        broadcastRoom(room, { type: 'room_state', ...serializeRoom(room) });
        break;
      }

      case 'start_race': {
        const room = client.roomCode ? rooms.get(client.roomCode) : null;
        if (!room) return;
        if (room.hostId !== client.playerId) {
          sendWsJson(client, { type: 'error', code: 'NOT_HOST', message: 'Only room host can start race' });
          return;
        }
        room.raceStarted = true;
        room.finishes.clear();
        const gridPlayers = buildGridPlayers(room);
        room.gridPlayers = gridPlayers;
        broadcastRoom(room, {
          type: 'race_started',
          code: room.code,
          trackId: room.trackId,
          raceMode: room.raceMode,
          fillAi: room.fillAi,
          countdownSec: 3,
          players: gridPlayers
        });
        break;
      }

      case 'state': {
        const room = client.roomCode ? rooms.get(client.roomCode) : null;
        if (!room) return;
        const rawState = msg.state && typeof msg.state === 'object' ? msg.state : msg;
        const candidateId = typeof rawState.id === 'string' ? rawState.id.trim() : '';
        const isAuthorizedHostAi =
          room.hostId === client.playerId &&
          Boolean(rawState.isAi) &&
          candidateId.startsWith(`ai_${room.code}_`);
        const effectiveId = isAuthorizedHostAi ? candidateId : client.playerId;
        const payloadState = {
          ...rawState,
          id: effectiveId,
          isAi: isAuthorizedHostAi,
          isPlayer: false
        };
        broadcastRoom(
          room,
          {
            type: 'state',
            playerId: effectiveId,
            state: payloadState
          },
          client
        );
        break;
      }

      case 'takedown': {
        const room = client.roomCode ? rooms.get(client.roomCode) : null;
        if (!room) return;
        const victimId = String(msg.victimId || '');
        broadcastRoom(
          room,
          {
            type: 'takedown',
            attackerId: client.playerId,
            victimId
          },
          client
        );
        break;
      }

      case 'finish': {
        const room = client.roomCode ? rooms.get(client.roomCode) : null;
        if (!room) return;
        const p = room.players.find((x) => x.client === client);
        const timeMs = Math.max(0, Math.round(Number(msg.timeMs) || 0));
        if (!room.finishes.has(client.playerId)) {
          room.finishes.set(client.playerId, {
            id: client.playerId,
            badge: p ? p.badge : client.badge,
            carId: p ? p.carId : client.carId,
            timeMs,
            isAi: false
          });
        }
        const standings = Array.from(room.finishes.values())
          .sort((a, b) => a.timeMs - b.timeMs)
          .map((entry, idx) => ({
            rank: idx + 1,
            id: entry.id,
            badge: entry.badge,
            carId: entry.carId,
            timeMs: entry.timeMs,
            isAi: entry.isAi
          }));
        const allFinished = room.finishes.size >= room.players.length;
        if (allFinished) {
          room.raceStarted = false;
          for (const rp of room.players) {
            rp.isReady = false;
          }
        }
        broadcastRoom(room, {
          type: 'player_finished',
          playerId: client.playerId,
          timeMs
        });
        broadcastRoom(room, {
          type: 'race_results',
          code: room.code,
          allFinished,
          standings
        });
        if (allFinished) {
          broadcastRoom(room, { type: 'room_state', ...serializeRoom(room) });
        }
        break;
      }

      case 'ping': {
        sendWsJson(client, {
          type: 'pong',
          clientTime: msg.clientTime ?? Date.now(),
          serverTime: Date.now()
        });
        break;
      }

      default:
        break;
    }
  }

  function closeClient(client, sendCloseFrame = false) {
    if (!client || client.closed) return;
    if (sendCloseFrame) {
      sendWs(client, 0x8, Buffer.from([0x03, 0xe8]));
    }
    client.closed = true;
    clients.delete(client);
    leaveCurrentRoom(client);
    try {
      if (sendCloseFrame) {
        client.socket.end();
      } else {
        client.socket.destroy();
      }
    } catch (_) {
      // Ignore socket close error
    }
  }

  function processClientBuffer(client) {
    let buf = client.buffer;
    while (buf.length >= 2) {
      const b0 = buf[0];
      const b1 = buf[1];
      const fin = (b0 & 0x80) !== 0;
      const opcode = b0 & 0x0f;
      const masked = (b1 & 0x80) !== 0;
      let payloadLen = b1 & 0x7f;
      let offset = 2;

      if (payloadLen === 126) {
        if (buf.length < offset + 2) break;
        payloadLen = buf.readUInt16BE(offset);
        offset += 2;
      } else if (payloadLen === 127) {
        if (buf.length < offset + 8) break;
        const bigLen = buf.readBigUInt64BE(offset);
        if (bigLen > BigInt(MAX_WS_FRAME_BYTES)) {
          closeClient(client, true);
          return;
        }
        payloadLen = Number(bigLen);
        offset += 8;
      }

      if (payloadLen > MAX_WS_FRAME_BYTES) {
        closeClient(client, true);
        return;
      }

      let maskKey = null;
      if (masked) {
        if (buf.length < offset + 4) break;
        maskKey = buf.subarray(offset, offset + 4);
        offset += 4;
      }

      if (buf.length < offset + payloadLen) break;

      const payload = Buffer.from(buf.subarray(offset, offset + payloadLen));
      buf = buf.subarray(offset + payloadLen);

      if (masked && maskKey) {
        for (let i = 0; i < payload.length; i++) {
          payload[i] ^= maskKey[i & 3];
        }
      }

      if (opcode === 0x8) {
        // Close frame: echo close status if >= 2 bytes
        const replyPayload = payload.length >= 2 ? payload.subarray(0, 2) : Buffer.alloc(0);
        sendWs(client, 0x8, replyPayload);
        client.closed = true;
        clients.delete(client);
        leaveCurrentRoom(client);
        try {
          client.socket.end();
        } catch (_) {
          // Ignore
        }
        return;
      } else if (opcode === 0x9) {
        // Ping -> Pong with exact payload
        sendWs(client, 0xA, payload);
      } else if (opcode === 0xA) {
        // Pong received
        client.lastPongAt = Date.now();
      } else if (opcode === 0x1 || opcode === 0x2 || opcode === 0x0) {
        if (opcode !== 0x0) {
          client.fragOpcode = opcode;
          client.fragChunks = [payload];
        } else {
          client.fragChunks.push(payload);
        }
        if (fin) {
          const full = Buffer.concat(client.fragChunks);
          const msgOpcode = client.fragOpcode;
          client.fragChunks = [];
          client.fragOpcode = 0;
          if (msgOpcode === 0x1) {
            try {
              const parsed = stripDangerousKeys(JSON.parse(full.toString('utf8')));
              handleWsMessage(client, parsed);
            } catch (_) {
              sendWsJson(client, { type: 'error', code: 'BAD_JSON', message: 'Malformed JSON' });
            }
          }
        }
      }
    }
    client.buffer = buf;
  }

  const server = http.createServer(async (req, res) => {
    try {
      if (req.method === 'OPTIONS') {
        res.writeHead(204, {
          'Access-Control-Allow-Origin': '*',
          'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
          'Access-Control-Allow-Headers': 'Content-Type, Authorization',
          'Content-Length': 0
        });
        res.end();
        return;
      }

      const parsedUrl = new URL(req.url || '/', 'http://localhost');
      const path = parsedUrl.pathname;

      if (req.method === 'GET' && path === '/api/health') {
        sendJsonHttp(res, 200, {
          ok: true,
          playersOnline: clients.size,
          activeRooms: rooms.size,
          serverTime: Date.now()
        });
        return;
      }

      if (req.method === 'GET' && path === '/api/security/patch-info') {
        sendJsonHttp(res, 200, {
          securityPatchLevel: SECURITY_PATCH_LEVEL,
          minSupportedPatchLevel: MIN_SUPPORTED_PATCH_LEVEL,
          patchCadenceDays: 60,
          forceUpdate: false
        });
        return;
      }

      if (req.method === 'GET' && path === '/api/daily') {
        const dayKey = new Date().toISOString().slice(0, 10);
        let hash = 0;
        for (let i = 0; i < dayKey.length; i++) {
          hash = (hash * 31 + dayKey.charCodeAt(i)) >>> 0;
        }
        const trackId = TRACK_IDS[hash % TRACK_IDS.length];
        const topTime = leaderboards[trackId][0].timeMs;
        const targetTimeMs = Math.round(topTime * 1.08);
        const bonusCredits = 5000 + (hash % 4) * 1000;
        sendJsonHttp(res, 200, {
          trackId,
          targetTimeMs,
          bonusCredits,
          dayKey
        });
        return;
      }

      const lbMatch = path.match(/^\/api\/leaderboards\/([A-Za-z0-9_]+)$/);
      if (lbMatch) {
        const trackId = validTrackId(lbMatch[1]);
        if (!trackId) {
          sendJsonHttp(res, 404, { error: 'Unknown trackId' });
          return;
        }

        if (req.method === 'GET') {
          sendJsonHttp(res, 200, {
            trackId,
            entries: formatLeaderboardEntries(leaderboards[trackId])
          });
          return;
        }

        if (req.method === 'POST') {
          const clientIp = req.socket.remoteAddress || 'unknown';
          const now = Date.now();
          const prevTimes = scoreRateByIp.get(clientIp) || [];
          const recentTimes = prevTimes.filter((ts) => now - ts < 60000);
          if (recentTimes.length >= MAX_SCORE_POSTS_PER_MINUTE) {
            scoreRateByIp.set(clientIp, recentTimes);
            sendJsonHttp(res, 429, { error: 'RATE_LIMITED' });
            return;
          }
          recentTimes.push(now);
          scoreRateByIp.set(clientIp, recentTimes);

          let body;
          try {
            body = await readJsonBody(req);
          } catch (err) {
            sendJsonHttp(res, err.message === 'PAYLOAD_TOO_LARGE' ? 413 : 400, { error: err.message });
            return;
          }
          const timeMs = Number(body.timeMs);
          if (!Number.isFinite(timeMs) || timeMs < MIN_VALID_RACE_TIME_MS || timeMs > MAX_VALID_RACE_TIME_MS) {
            sendJsonHttp(res, 400, { error: 'Invalid or implausible timeMs' });
            return;
          }
          const cleanEntry = {
            badge: sanitizeBadge(body.badge),
            carId: validCarId(body.carId, 'NISSAN_GTR_NISMO'),
            timeMs: Math.round(timeMs),
            submittedAt: Date.now()
          };
          const fullSorted = leaderboards[trackId].concat(cleanEntry).sort((a, b) => a.timeMs - b.timeMs);
          const rank = fullSorted.indexOf(cleanEntry) + 1;
          leaderboards[trackId] = fullSorted.slice(0, MAX_LEADERBOARD_ENTRIES);

          const frames = sanitizeGhostFrames(body.ghostFrames);
          if (frames.length > 0 && (bestGhostTimeMs[trackId] === null || cleanEntry.timeMs <= bestGhostTimeMs[trackId])) {
            ghosts[trackId] = frames;
            bestGhostTimeMs[trackId] = cleanEntry.timeMs;
          }

          sendJsonHttp(res, 200, {
            rank,
            entries: formatLeaderboardEntries(leaderboards[trackId])
          });
          return;
        }
      }

      const ghostMatch = path.match(/^\/api\/ghosts\/([A-Za-z0-9_]+)$/);
      if (req.method === 'GET' && ghostMatch) {
        const trackId = validTrackId(ghostMatch[1]);
        if (!trackId) {
          sendJsonHttp(res, 404, { error: 'Unknown trackId' });
          return;
        }
        sendJsonHttp(res, 200, {
          trackId,
          frames: ghosts[trackId] || []
        });
        return;
      }

      sendJsonHttp(res, 404, { error: 'Not found' });
    } catch (err) {
      sendJsonHttp(res, 500, { error: 'Internal server error' });
    }
  });

  server.on('upgrade', (req, socket, head) => {
    try {
      const parsedUrl = new URL(req.url || '/', 'http://localhost');
      if (parsedUrl.pathname !== '/ws') {
        socket.write('HTTP/1.1 404 Not Found\r\nConnection: close\r\n\r\n');
        socket.destroy();
        return;
      }

      const upgradeHeader = String(req.headers['upgrade'] || '').toLowerCase();
      const wsKey = req.headers['sec-websocket-key'];
      if (upgradeHeader !== 'websocket' || !wsKey) {
        socket.write('HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n');
        socket.destroy();
        return;
      }

      if (clients.size >= MAX_CLIENTS) {
        socket.write('HTTP/1.1 503 Service Unavailable\r\nConnection: close\r\n\r\n');
        socket.destroy();
        return;
      }

      const accept = crypto
        .createHash('sha1')
        .update(wsKey + WS_GUID)
        .digest('base64');

      socket.write(
        'HTTP/1.1 101 Switching Protocols\r\n' +
          'Upgrade: websocket\r\n' +
          'Connection: Upgrade\r\n' +
          `Sec-WebSocket-Accept: ${accept}\r\n` +
          '\r\n'
      );

      socket.setNoDelay(true);
      socket.setTimeout(0);

      const client = {
        wsId: crypto.randomUUID(),
        playerId: `p_${crypto.randomBytes(4).toString('hex')}`,
        badge: 'RACER',
        carId: 'NISSAN_GTR_NISMO',
        paintArgb: 0xFF00E5FF | 0,
        underglowArgb: 0xFF00F0FF | 0,
        roomCode: null,
        socket,
        buffer: head && head.length > 0 ? Buffer.from(head) : Buffer.alloc(0),
        fragChunks: [],
        fragOpcode: 0,
        lastPongAt: Date.now(),
        wsWindowStart: Date.now(),
        wsMsgCount: 0,
        closed: false
      };

      clients.add(client);

      socket.on('data', (chunk) => {
        if (client.closed) return;
        client.buffer = client.buffer.length > 0 ? Buffer.concat([client.buffer, chunk]) : chunk;
        processClientBuffer(client);
      });

      socket.on('close', () => closeClient(client, false));
      socket.on('end', () => closeClient(client, false));
      socket.on('error', () => closeClient(client, false));

      if (client.buffer.length > 0) {
        processClientBuffer(client);
      }
    } catch (_) {
      try {
        socket.destroy();
      } catch (__) {
        // Ignore
      }
    }
  });

  const pingInterval = setInterval(() => {
    for (const c of clients) {
      sendWs(c, 0x9, Buffer.from('hb'));
    }
  }, 25000);
  if (typeof pingInterval.unref === 'function') {
    pingInterval.unref();
  }

  const origClose = server.close.bind(server);
  server.close = (cb) => {
    clearInterval(pingInterval);
    for (const c of Array.from(clients)) {
      closeClient(c, true);
    }
    if (typeof server.closeIdleConnections === 'function') {
      server.closeIdleConnections();
    }
    const forceTimer = setTimeout(() => {
      if (typeof server.closeAllConnections === 'function') {
        server.closeAllConnections();
      }
    }, 100);
    if (typeof forceTimer.unref === 'function') forceTimer.unref();
    return origClose((err) => {
      clearTimeout(forceTimer);
      if (cb) cb(err);
    });
  };

  return server;
}

if (require.main === module) {
  const port = Number(process.env.PORT) || 8080;
  const server = createServer();
  server.listen(port, '0.0.0.0', () => {
    const addr = server.address();
    const boundPort = typeof addr === 'object' && addr ? addr.port : port;
    console.log(`Nitro Apex 3D Multiplayer Server listening on http://0.0.0.0:${boundPort} (ws://0.0.0.0:${boundPort}/ws)`);
  });
}

module.exports = {
  createServer,
  TRACK_IDS,
  CAR_IDS,
  RACE_MODES
};
