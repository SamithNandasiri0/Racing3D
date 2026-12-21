import test from 'node:test';
import assert from 'node:assert/strict';
import net from 'node:net';
import crypto from 'node:crypto';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const { createServer, TRACK_IDS } = require('../server.js');

const WS_GUID = '258EAFA5-E914-47DA-95CA-C5AB0DC85B11';

class RawRfc6455Client {
  constructor(port) {
    this.port = port;
    this.socket = null;
    this.buffer = Buffer.alloc(0);
    this.incomingQueue = [];
    this.waiters = [];
    this.closed = false;
  }

  connect() {
    return new Promise((resolve, reject) => {
      const key = crypto.randomBytes(16).toString('base64');
      const expectedAccept = crypto
        .createHash('sha1')
        .update(key + WS_GUID)
        .digest('base64');

      const socket = net.createConnection({ host: '127.0.0.1', port: this.port });
      this.socket = socket;
      socket.setNoDelay(true);

      let handshakeDone = false;
      let handshakeBuf = Buffer.alloc(0);

      const onError = (err) => {
        if (!handshakeDone) {
          reject(err);
        } else if (!this.closed) {
          // Swallow post-close RST if server tears down while closing
          this.closed = true;
        }
      };
      socket.on('error', onError);

      socket.on('connect', () => {
        socket.write(
          'GET /ws HTTP/1.1\r\n' +
            `Host: 127.0.0.1:${this.port}\r\n` +
            'Upgrade: websocket\r\n' +
            'Connection: Upgrade\r\n' +
            `Sec-WebSocket-Key: ${key}\r\n` +
            'Sec-WebSocket-Version: 13\r\n' +
            '\r\n'
        );
      });

      socket.on('data', (chunk) => {
        if (!handshakeDone) {
          handshakeBuf = Buffer.concat([handshakeBuf, chunk]);
          const sepIdx = handshakeBuf.indexOf('\r\n\r\n');
          if (sepIdx === -1) return;

          const headerText = handshakeBuf.subarray(0, sepIdx).toString('utf8');
          const rest = handshakeBuf.subarray(sepIdx + 4);
          assert.match(headerText, /^HTTP\/1\.1 101 Switching Protocols/i);
          assert.match(headerText, new RegExp(`Sec-WebSocket-Accept:\\s*${expectedAccept.replace(/[+/=]/g, '\\$&')}`, 'i'));

          handshakeDone = true;
          if (rest.length > 0) {
            this.buffer = rest;
            this.#parseFrames();
          }
          resolve();
          return;
        }

        this.buffer = this.buffer.length > 0 ? Buffer.concat([this.buffer, chunk]) : chunk;
        this.#parseFrames();
      });

      socket.on('close', () => {
        this.closed = true;
      });
    });
  }

  #parseFrames() {
    let buf = this.buffer;
    while (buf.length >= 2) {
      const b0 = buf[0];
      const b1 = buf[1];
      const opcode = b0 & 0x0f;
      const masked = (b1 & 0x80) !== 0;
      let len = b1 & 0x7f;
      let offset = 2;

      if (len === 126) {
        if (buf.length < offset + 2) break;
        len = buf.readUInt16BE(offset);
        offset += 2;
      } else if (len === 127) {
        if (buf.length < offset + 8) break;
        len = Number(buf.readBigUInt64BE(offset));
        offset += 8;
      }

      let maskKey = null;
      if (masked) {
        if (buf.length < offset + 4) break;
        maskKey = buf.subarray(offset, offset + 4);
        offset += 4;
      }

      if (buf.length < offset + len) break;

      const payload = Buffer.from(buf.subarray(offset, offset + len));
      buf = buf.subarray(offset + len);

      if (masked && maskKey) {
        for (let i = 0; i < payload.length; i++) payload[i] ^= maskKey[i & 3];
      }

      if (opcode === 0x1) {
        const msg = JSON.parse(payload.toString('utf8'));
        this.#pushEvent({ kind: 'json', data: msg });
      } else if (opcode === 0xA || opcode === 0x8 || opcode === 0x9) {
        this.#pushEvent({ kind: 'control', opcode, payload });
      }
    }
    this.buffer = buf;
  }

  #pushEvent(ev) {
    for (let i = 0; i < this.waiters.length; i++) {
      const w = this.waiters[i];
      if (w.predicate(ev)) {
        this.waiters.splice(i, 1);
        clearTimeout(w.timer);
        w.resolve(ev);
        return;
      }
    }
    this.incomingQueue.push(ev);
  }

  sendMaskedFrame(opcode, payloadBuf) {
    const payload = Buffer.isBuffer(payloadBuf) ? payloadBuf : Buffer.from(payloadBuf || '');
    const maskKey = crypto.randomBytes(4);
    const len = payload.length;

    let header;
    if (len < 126) {
      header = Buffer.allocUnsafe(6);
      header[0] = 0x80 | (opcode & 0x0f);
      header[1] = 0x80 | len;
      maskKey.copy(header, 2);
    } else if (len <= 0xffff) {
      header = Buffer.allocUnsafe(8);
      header[0] = 0x80 | (opcode & 0x0f);
      header[1] = 0x80 | 126;
      header.writeUInt16BE(len, 2);
      maskKey.copy(header, 4);
    } else {
      header = Buffer.allocUnsafe(14);
      header[0] = 0x80 | (opcode & 0x0f);
      header[1] = 0x80 | 127;
      header.writeBigUInt64BE(BigInt(len), 2);
      maskKey.copy(header, 10);
    }

    const maskedPayload = Buffer.allocUnsafe(len);
    for (let i = 0; i < len; i++) {
      maskedPayload[i] = payload[i] ^ maskKey[i & 3];
    }

    this.socket.write(Buffer.concat([header, maskedPayload]));
  }

  sendJson(obj) {
    this.sendMaskedFrame(0x1, Buffer.from(JSON.stringify(obj), 'utf8'));
  }

  waitFor(predicate, timeoutMs = 3000) {
    for (let i = 0; i < this.incomingQueue.length; i++) {
      if (predicate(this.incomingQueue[i])) {
        const [found] = this.incomingQueue.splice(i, 1);
        return Promise.resolve(found);
      }
    }
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => {
        const idx = this.waiters.findIndex((w) => w.resolve === resolve);
        if (idx !== -1) this.waiters.splice(idx, 1);
        reject(new Error(`Timed out waiting for WebSocket event after ${timeoutMs}ms`));
      }, timeoutMs);
      this.waiters.push({ predicate, resolve, timer });
    });
  }

  waitForJson(type, extraPredicate = () => true, timeoutMs = 3000) {
    return this.waitFor(
      (ev) => ev.kind === 'json' && ev.data.type === type && extraPredicate(ev.data),
      timeoutMs
    ).then((ev) => ev.data);
  }

  close() {
    if (!this.socket || this.closed) return Promise.resolve();
    return new Promise((resolve) => {
      this.socket.once('close', resolve);
      try {
        this.sendMaskedFrame(0x8, Buffer.from([0x03, 0xe8]));
        this.socket.end();
      } catch (_) {
        resolve();
      }
    });
  }
}

async function startTestServer() {
  const server = createServer();
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const { port } = server.address();
  return {
    server,
    port,
    baseUrl: `http://127.0.0.1:${port}`
  };
}

test('REST endpoints: health, pre-seeded leaderboards, score/ghost submission, daily challenge, CORS', async (t) => {
  const { server, baseUrl } = await startTestServer();
  t.after(() => new Promise((resolve) => server.close(resolve)));

  // 1. CORS Preflight
  const optRes = await fetch(`${baseUrl}/api/health`, { method: 'OPTIONS' });
  assert.equal(optRes.status, 204);
  assert.equal(optRes.headers.get('access-control-allow-origin'), '*');

  // 2. GET /api/health
  const healthRes = await fetch(`${baseUrl}/api/health`);
  assert.equal(healthRes.status, 200);
  const health = await healthRes.json();
  assert.equal(health.ok, true);
  assert.equal(typeof health.playersOnline, 'number');
  assert.equal(typeof health.activeRooms, 'number');
  assert.equal(typeof health.serverTime, 'number');

  // 3. GET /api/leaderboards/:trackId for all 6 tracks
  for (const trackId of TRACK_IDS) {
    const lbRes = await fetch(`${baseUrl}/api/leaderboards/${trackId}`);
    assert.equal(lbRes.status, 200);
    const lbData = await lbRes.json();
    assert.ok(Array.isArray(lbData.entries));
    assert.ok(lbData.entries.length >= 8);
    assert.equal(lbData.entries[0].rank, 1);
    for (let i = 1; i < lbData.entries.length; i++) {
      assert.ok(lbData.entries[i].timeMs >= lbData.entries[i - 1].timeMs);
      assert.equal(lbData.entries[i].rank, i + 1);
    }
  }

  // 4. GET /api/ghosts/:trackId initially empty array
  const initialGhostRes = await fetch(`${baseUrl}/api/ghosts/TOKYO_NEON`);
  assert.equal(initialGhostRes.status, 200);
  const initialGhost = await initialGhostRes.json();
  assert.deepEqual(initialGhost.frames, []);

  // 5. POST /api/leaderboards/:trackId updates rank #1 and saves best ghost
  const sampleFrames = [
    { timeMs: 0, x: 0, y: 4, z: -340, fx: 1, fy: 0, fz: 0, ux: 0, uy: 1, uz: 0 },
    { timeMs: 100, x: 8.5, y: 4.1, z: -339.2, fx: 0.99, fy: 0.01, fz: 0.14, ux: 0, uy: 1, uz: 0 }
  ];
  const postRes = await fetch(`${baseUrl}/api/leaderboards/TOKYO_NEON`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      badge: 'NITRO1',
      carId: 'KOENIGSEGG_JESKO',
      timeMs: 49950,
      ghostFrames: sampleFrames
    })
  });
  assert.equal(postRes.status, 200);
  const postData = await postRes.json();
  assert.equal(postData.rank, 1);
  assert.equal(postData.entries[0].badge, 'NITRO1');
  assert.equal(postData.entries[0].timeMs, 49950);

  // 6. GET /api/ghosts/:trackId now returns the submitted best ghost
  const ghostRes = await fetch(`${baseUrl}/api/ghosts/TOKYO_NEON`);
  assert.equal(ghostRes.status, 200);
  const ghostData = await ghostRes.json();
  assert.equal(ghostData.frames.length, 2);
  assert.equal(ghostData.frames[1].x, 8.5);

  // 7. GET /api/daily
  const dailyRes = await fetch(`${baseUrl}/api/daily`);
  assert.equal(dailyRes.status, 200);
  const daily = await dailyRes.json();
  assert.ok(TRACK_IDS.includes(daily.trackId));
  assert.ok(daily.targetTimeMs > 0);
  assert.ok(daily.bonusCredits > 0);
  assert.match(daily.dayKey, /^\d{4}-\d{2}-\d{2}$/);
});

test('WebSocket RFC 6455: room creation, 4-digit join, ready/start, 126-byte+ state relay, takedown, finish, ping/pong', async (t) => {
  const { server, port, baseUrl } = await startTestServer();
  t.after(() => new Promise((resolve) => server.close(resolve)));

  const c1 = new RawRfc6455Client(port);
  const c2 = new RawRfc6455Client(port);
  t.after(async () => {
    await c1.close();
    await c2.close();
  });

  await Promise.all([c1.connect(), c2.connect()]);

  // RFC 6455 Control Ping -> Pong echo
  c1.sendMaskedFrame(0x9, Buffer.from('ping-probe'));
  const pongCtrl = await c1.waitFor((ev) => ev.kind === 'control' && ev.opcode === 0xA);
  assert.equal(pongCtrl.payload.toString('utf8'), 'ping-probe');

  // Application-level JSON ping/pong
  c1.sendJson({ type: 'ping', clientTime: 1234567 });
  const appPong = await c1.waitForJson('pong');
  assert.equal(appPong.clientTime, 1234567);
  assert.equal(typeof appPong.serverTime, 'number');

  // Hello handshake
  c1.sendJson({
    type: 'hello',
    playerId: 'p_alpha',
    badge: 'ALPHA',
    carId: 'BUGATTI_CHIRON_SS',
    paintArgb: 0xFF00E5FF | 0,
    underglowArgb: 0xFF00F0FF | 0
  });
  c2.sendJson({
    type: 'hello',
    playerId: 'p_bravo',
    badge: 'BRAVO',
    carId: 'FERRARI_SF90',
    paintArgb: 0xFFFF1E42 | 0,
    underglowArgb: 0xFFFF006E | 0
  });
  const ack1 = await c1.waitForJson('hello_ack');
  const ack2 = await c2.waitForJson('hello_ack');
  assert.equal(ack1.playerId, 'p_alpha');
  assert.equal(ack2.playerId, 'p_bravo');

  // Create room (4-digit code)
  c1.sendJson({
    type: 'create_room',
    trackId: 'MIAMI_COAST',
    raceMode: 'CLASSIC',
    fillAi: true
  });
  const createdRoom = await c1.waitForJson('room_state');
  assert.match(createdRoom.code, /^\d{4}$/);
  assert.equal(createdRoom.trackId, 'MIAMI_COAST');
  assert.equal(createdRoom.players.length, 1);
  assert.equal(createdRoom.players[0].isHost, true);

  // Join room via 4-digit code
  c2.sendJson({ type: 'join_room', code: createdRoom.code });
  const [r1Join, r2Join] = await Promise.all([
    c1.waitForJson('room_state', (d) => d.players.length === 2),
    c2.waitForJson('room_state', (d) => d.players.length === 2)
  ]);
  assert.equal(r1Join.code, createdRoom.code);
  assert.equal(r2Join.players[1].badge, 'BRAVO');

  // Check health reflects online players & room
  const healthRes = await fetch(`${baseUrl}/api/health`);
  const health = await healthRes.json();
  assert.equal(health.playersOnline, 2);
  assert.equal(health.activeRooms, 1);

  // Update car & room settings & toggle ready
  c2.sendJson({
    type: 'update_car',
    carId: 'KOENIGSEGG_JESKO',
    paintArgb: 0xFFE8EEF5 | 0,
    underglowArgb: 0xFF00FF87 | 0
  });
  await c1.waitForJson('room_state', (d) => d.players[1]?.carId === 'KOENIGSEGG_JESKO');

  c1.sendJson({ type: 'update_room', trackId: 'MONACO_HARBOR', raceMode: 'ELIMINATION', fillAi: true });
  await c2.waitForJson('room_state', (d) => d.trackId === 'MONACO_HARBOR' && d.raceMode === 'ELIMINATION');

  c2.sendJson({ type: 'toggle_ready' });
  await c1.waitForJson('room_state', (d) => d.players[1]?.isReady === true);

  // Host starts race -> 6 grid slots with AI backfill
  c1.sendJson({ type: 'start_race' });
  const [start1, start2] = await Promise.all([
    c1.waitForJson('race_started'),
    c2.waitForJson('race_started')
  ]);
  assert.equal(start1.players.length, 6);
  assert.equal(start2.players.length, 6);
  assert.equal(start1.players.filter((p) => !p.isAi).length, 2);
  assert.equal(start1.players.filter((p) => p.isAi).length, 4);

  // Telemetry state relay (>125 bytes so 16-bit RFC 6455 extended frame length 126 is exercised!)
  const telemetryPayload = {
    id: 'p_alpha',
    badge: 'ALPHA',
    carId: 'BUGATTI_CHIRON_SS',
    paintArgb: 0xFF00E5FF | 0,
    underglowArgb: 0xFF00F0FF | 0,
    x: 123.45,
    y: 5.5,
    z: -210.75,
    vx: 62.5,
    vy: 0.1,
    vz: -18.2,
    fx: 0.96,
    fy: 0.0,
    fz: -0.28,
    ux: 0.0,
    uy: 1.0,
    uz: 0.0,
    speedKmh: 382.4,
    nitroLevel: 0.92,
    nitroStage: 'SHOCKWAVE',
    isDrifting: true,
    lap: 2,
    rank: 1,
    paddingNote: 'exercise-rfc6455-126-length-extended-frame-header-cleanly'
  };
  c1.sendJson({ type: 'state', state: telemetryPayload });
  const relayedState = await c2.waitForJson('state');
  assert.equal(relayedState.playerId, 'p_alpha');
  assert.equal(relayedState.state.speedKmh, 382.4);
  assert.equal(relayedState.state.nitroStage, 'SHOCKWAVE');

  // Takedown broadcast
  c1.sendJson({ type: 'takedown', victimId: 'p_bravo' });
  const takedown = await c2.waitForJson('takedown');
  assert.equal(takedown.attackerId, 'p_alpha');
  assert.equal(takedown.victimId, 'p_bravo');

  // Finish & podium results
  c2.sendJson({ type: 'finish', timeMs: 81450 });
  c1.sendJson({ type: 'finish', timeMs: 80120 });

  const results = await c1.waitForJson('race_results', (d) => d.allFinished === true);
  assert.equal(results.standings.length, 2);
  assert.equal(results.standings[0].id, 'p_alpha');
  assert.equal(results.standings[0].rank, 1);
  assert.equal(results.standings[1].id, 'p_bravo');
  assert.equal(results.standings[1].rank, 2);

  // Room resets cleanly to lobby after allFinished so players can rematch
  const postFinishRoom = await c1.waitForJson('room_state', (d) => d.raceStarted === false);
  assert.equal(postFinishRoom.players.every((p) => p.isReady === false), true);
  c1.sendJson({ type: 'update_room', trackId: 'TOKYO_NEON' });
  const rematchUpdated = await c2.waitForJson('room_state', (d) => d.trackId === 'TOKYO_NEON');
  assert.equal(rematchUpdated.trackId, 'TOKYO_NEON');
});

test('WebSocket quick_match pairs two players cleanly', async (t) => {
  const { server, port } = await startTestServer();
  t.after(() => new Promise((resolve) => server.close(resolve)));

  const q1 = new RawRfc6455Client(port);
  const q2 = new RawRfc6455Client(port);
  t.after(async () => {
    await q1.close();
    await q2.close();
  });

  await Promise.all([q1.connect(), q2.connect()]);
  q1.sendJson({ type: 'hello', playerId: 'qm_1', badge: 'Q1', carId: 'NISSAN_GTR_NISMO' });
  q2.sendJson({ type: 'hello', playerId: 'qm_2', badge: 'Q2', carId: 'PORSCHE_911_GT3_RS' });
  await Promise.all([q1.waitForJson('hello_ack'), q2.waitForJson('hello_ack')]);

  q1.sendJson({ type: 'quick_match', trackId: 'ALPINE_SUMMIT', raceMode: 'CLASSIC' });
  const room1 = await q1.waitForJson('room_state');

  q2.sendJson({ type: 'quick_match', trackId: 'ALPINE_SUMMIT', raceMode: 'CLASSIC' });
  const [r1, r2] = await Promise.all([
    q1.waitForJson('room_state', (d) => d.players.length === 2),
    q2.waitForJson('room_state', (d) => d.players.length === 2)
  ]);

  assert.equal(r1.code, room1.code);
  assert.equal(r2.code, room1.code);
  assert.equal(r2.trackId, 'ALPINE_SUMMIT');
});

test('WebSocket RFC 6455 handles 127 (64-bit) large payload, room errors, and clean close frame', async (t) => {
  const { server, port } = await startTestServer();
  t.after(() => new Promise((resolve) => server.close(resolve)));

  const c1 = new RawRfc6455Client(port);
  const c2 = new RawRfc6455Client(port);
  t.after(async () => {
    await c1.close();
    await c2.close();
  });

  await Promise.all([c1.connect(), c2.connect()]);
  c1.sendJson({ type: 'hello', playerId: 'lg_1', badge: 'LG1', carId: 'NISSAN_GTR_NISMO' });
  c2.sendJson({ type: 'hello', playerId: 'lg_2', badge: 'LG2', carId: 'PORSCHE_911_GT3_RS' });
  await Promise.all([c1.waitForJson('hello_ack'), c2.waitForJson('hello_ack')]);

  // Non-existent room error
  c2.sendJson({ type: 'join_room', code: '9999' });
  const notFound = await c2.waitForJson('error');
  assert.equal(notFound.code, 'ROOM_NOT_FOUND');

  // Create & join room
  c1.sendJson({ type: 'create_room', trackId: 'TOKYO_NEON', raceMode: 'CLASSIC', fillAi: false });
  const room = await c1.waitForJson('room_state');
  c2.sendJson({ type: 'join_room', code: room.code });
  await Promise.all([
    c1.waitForJson('room_state', (d) => d.players.length === 2),
    c2.waitForJson('room_state', (d) => d.players.length === 2)
  ]);

  // 70 KB message exercising 64-bit extended length (127)
  const bigBlob = 'X'.repeat(70000);
  c1.sendJson({ type: 'state', state: { id: 'lg_1', speedKmh: 310, bigBlob } });
  const relayedBig = await c2.waitForJson('state');
  assert.equal(relayedBig.state.bigBlob.length, 70000);

  // Clean close frame 0x8 echoes close back
  c2.sendMaskedFrame(0x8, Buffer.from([0x03, 0xe8]));
  const closeCtrl = await c2.waitFor((ev) => ev.kind === 'control' && ev.opcode === 0x8);
  assert.equal(closeCtrl.opcode, 0x8);
});

test('Host-authoritative AI state relay allows host AI sync and blocks non-host spoofing', async (t) => {
  const { server, port } = await startTestServer();
  t.after(() => new Promise((resolve) => server.close(resolve)));

  const c1 = new RawRfc6455Client(port);
  const c2 = new RawRfc6455Client(port);
  t.after(async () => {
    await c1.close();
    await c2.close();
  });

  await Promise.all([c1.connect(), c2.connect()]);
  c1.sendJson({ type: 'hello', playerId: 'host_ai', badge: 'H1', carId: 'BUGATTI_CHIRON_SS' });
  c2.sendJson({ type: 'hello', playerId: 'peer_ai', badge: 'P2', carId: 'FERRARI_SF90' });
  await Promise.all([c1.waitForJson('hello_ack'), c2.waitForJson('hello_ack')]);

  c1.sendJson({ type: 'create_room', trackId: 'MIAMI_COAST', raceMode: 'CLASSIC', fillAi: true });
  const room = await c1.waitForJson('room_state');
  c2.sendJson({ type: 'join_room', code: room.code });
  await Promise.all([
    c1.waitForJson('room_state', (d) => d.players.length === 2),
    c2.waitForJson('room_state', (d) => d.players.length === 2)
  ]);

  c1.sendJson({ type: 'start_race' });
  await Promise.all([c1.waitForJson('race_started'), c2.waitForJson('race_started')]);

  // Host sends authoritative AI backfill state -> relayed with AI id and isAi = true
  const botId = `ai_${room.code}_1`;
  c1.sendJson({
    type: 'state',
    state: {
      id: botId,
      isAi: true,
      speedKmh: 275.5
    }
  });
  const aiRelay = await c2.waitForJson('state', (d) => d.playerId === botId);
  assert.equal(aiRelay.playerId, botId);
  assert.equal(aiRelay.state.id, botId);
  assert.equal(aiRelay.state.isAi, true);
  assert.equal(aiRelay.state.speedKmh, 275.5);

  // Non-host peer attempting to spoof an AI id gets clamped back to peer's own playerId and isAi = false
  c2.sendJson({
    type: 'state',
    state: {
      id: botId,
      isAi: true,
      speedKmh: 999
    }
  });
  const spoofClamped = await c1.waitForJson('state');
  assert.equal(spoofClamped.playerId, 'peer_ai');
  assert.equal(spoofClamped.state.id, 'peer_ai');
  assert.equal(spoofClamped.state.isAi, false);
});

test('Security hardening: rejects implausible leaderboard times and rate-limits floods', async (t) => {
  const server = createServer({ maxWsMessagesPerSec: 15, maxScorePostsPerMinute: 4 });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const { port } = server.address();
  const baseUrl = `http://127.0.0.1:${port}`;
  t.after(() => new Promise((resolve) => server.close(resolve)));

  // Reject sub-15s cheated/implausible lap submission
  const invalidScore = await fetch(`${baseUrl}/api/leaderboards/TOKYO_NEON`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ badge: 'CHEAT', carId: 'KOENIGSEGG_JESKO', timeMs: 500 })
  });
  assert.equal(invalidScore.status, 400);

  // Valid submissions up to 3/min succeed, 4th rapid POST returns 429 RATE_LIMITED
  for (let i = 0; i < 3; i++) {
    const okRes = await fetch(`${baseUrl}/api/leaderboards/TOKYO_NEON`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ badge: `P${i}`, carId: 'KOENIGSEGG_JESKO', timeMs: 52000 + i * 100 })
    });
    assert.equal(okRes.status, 200);
  }
  const limitedRes = await fetch(`${baseUrl}/api/leaderboards/TOKYO_NEON`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ badge: 'SPAM', carId: 'KOENIGSEGG_JESKO', timeMs: 53000 })
  });
  assert.equal(limitedRes.status, 429);

  // WebSocket message flood triggers RATE_LIMITED error frame
  const ws = new RawRfc6455Client(port);
  t.after(() => ws.close());
  await ws.connect();
  for (let i = 0; i < 18; i++) {
    ws.sendJson({ type: 'ping', clientTime: i + 1 });
  }
  const rateErr = await ws.waitForJson('error', (d) => d.code === 'RATE_LIMITED');
  assert.equal(rateErr.code, 'RATE_LIMITED');
});

test('Security patch endpoint, strict HTTP security headers, and prototype-pollution hardening', async (t) => {
  const server = createServer();
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const { port } = server.address();
  const baseUrl = `http://127.0.0.1:${port}`;
  t.after(() => new Promise((resolve) => server.close(resolve)));

  const patchRes = await fetch(`${baseUrl}/api/security/patch-info`);
  assert.equal(patchRes.status, 200);
  assert.equal(patchRes.headers.get('x-content-type-options'), 'nosniff');
  assert.equal(patchRes.headers.get('x-frame-options'), 'DENY');
  assert.equal(patchRes.headers.get('referrer-policy'), 'no-referrer');
  const patchBody = await patchRes.json();
  assert.equal(typeof patchBody.securityPatchLevel, 'string');
  assert.equal(typeof patchBody.minSupportedPatchLevel, 'string');
  assert.equal(patchBody.patchCadenceDays, 60);

  // Send __proto__ and constructor keys to verify sanitization does not pollute Object.prototype
  const rawPayload = '{"__proto__":{"nitroPolluted":true},"constructor":{"prototype":{"nitroPolluted2":true}},"badge":"SAFE1","carId":"BUGATTI_CHIRON","timeMs":58000}';
  const protoRes = await fetch(`${baseUrl}/api/leaderboards/TOKYO_NEON`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: rawPayload
  });
  assert.equal(protoRes.status, 200);
  assert.equal(({}).nitroPolluted, undefined);
  assert.equal(({}).nitroPolluted2, undefined);
});
