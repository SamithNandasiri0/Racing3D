using System;
using System.Collections.Concurrent;
using NitroApex.Core;
using UnityEngine;

namespace NitroApex.Audio
{
    /// <summary>
    /// 48 kHz stereo multi-voice procedural motorsport audio synthesizer (0 KB external audio assets).
    /// Features:
    /// - 7 distinct engine harmonic profiles (V6_TT, FLAT_6, V8_HYBRID, V8_TT, V10, V12, W16) with
    ///   sub-octave rumble, cylinder firing-pulse modulation, soft tanh drive, redline limiter flutter,
    ///   turbo spool whistle, hybrid inverter whine, and subtle stereo exhaust widening.
    /// - Automatic gearshift ignition-cut exhaust pop, downshift blip, and turbo blow-off flutter.
    /// - Dual-resonant biquad band-pass tire drift screech + high-speed aerodynamic wind rush.
    /// - 3-stage nitro afterburner roar + shockwave sub-bass sonic boom.
    /// - 16-voice thread-safe polyphonic SFX queue (countdown, collisions, takedowns, ramps/boost,
    ///   landing thud, bottle pickups, upgrade torque fanfare, car purchase fanfare, race finish, ad skip chime).
    /// </summary>
    [RequireComponent(typeof(AudioSource))]
    public class ProceduralAudioSynth : MonoBehaviour
    {
        public bool muted;
        public bool showroomIdle;
        public float rpmNormalized = 0.2f;
        public float speedRatio;
        public float throttle;
        public int currentGear = 1;
        public bool isDrifting;
        public bool isAirborne;
        public NitroStage nitroStage = NitroStage.NONE;
        public EngineType engineType = EngineType.V10;

        private const int MaxVoices = 16;
        private const double TwoPi = Math.PI * 2.0;

        private struct EngineProfile
        {
            public float baseFreqHz;
            public float peakFreqHz;
            public float subOctave;
            public float h1, h2, h3, h4, h5, h6;
            public float drive;
            public float turboLevel;
            public float hybridWhine;
            public float pulseRate;
        }

        private enum VoiceWave { Sine, BrightSynth, PowerChord, NoiseBurst }

        private struct SynthVoice
        {
            public bool active;
            public int delaySamples;
            public int elapsedSamples;
            public int durationSamples;
            public float startFreq;
            public float endFreq;
            public float amplitude;
            public double phase;
            public double phaseSub;
            public float pan; // -1 left .. +1 right
            public VoiceWave wave;
        }

        private struct BiquadBandPass
        {
            private float _b0, _b2, _a1, _a2;
            private float _x1, _x2, _y1, _y2;

            public void Configure(float centerFreqHz, float q, float sampleRate)
            {
                float fc = Mathf.Clamp(centerFreqHz, 60f, sampleRate * 0.42f);
                float safeQ = Mathf.Clamp(q, 0.4f, 12f);
                float omega = (float)(TwoPi * fc / sampleRate);
                float alpha = Mathf.Sin(omega) / (2f * safeQ);
                float a0 = 1f + alpha;
                _b0 = alpha / a0;
                _b2 = -alpha / a0;
                _a1 = (-2f * Mathf.Cos(omega)) / a0;
                _a2 = (1f - alpha) / a0;
            }

            public float Process(float x)
            {
                float y = _b0 * x + _b2 * _x2 - _a1 * _y1 - _a2 * _y2;
                _x2 = _x1;
                _x1 = x;
                _y2 = _y1;
                _y1 = y;
                return y;
            }

            public void Reset()
            {
                _x1 = _x2 = _y1 = _y2 = 0f;
            }
        }

        private enum SfxKind
        {
            Chirp,
            CountdownBeep,
            CountdownGo,
            GearUpshift,
            GearDownshift,
            Blowoff,
            ShockwaveBoom,
            Collision,
            Takedown,
            BoostPad,
            RampLaunch,
            LandingThud,
            BottlePickup,
            UpgradeSuccess,
            CarPurchased,
            RaceFinishPodium,
            RaceFinishNormal,
            AdSkipUnlocked
        }

        private struct SfxCommand
        {
            public SfxKind kind;
            public float param1;
            public float param2;
        }

        private static readonly EngineProfile[] Profiles =
        {
            // V6_TT
            new EngineProfile { baseFreqHz = 52f, peakFreqHz = 278f, subOctave = 0.28f, h1 = 0.85f, h2 = 0.72f, h3 = 0.56f, h4 = 0.36f, h5 = 0.22f, h6 = 0.14f, drive = 1.65f, turboLevel = 0.88f, hybridWhine = 0f, pulseRate = 6f },
            // FLAT_6
            new EngineProfile { baseFreqHz = 58f, peakFreqHz = 330f, subOctave = 0.16f, h1 = 0.78f, h2 = 0.84f, h3 = 0.68f, h4 = 0.48f, h5 = 0.32f, h6 = 0.20f, drive = 1.50f, turboLevel = 0f, hybridWhine = 0f, pulseRate = 6f },
            // V8_HYBRID
            new EngineProfile { baseFreqHz = 54f, peakFreqHz = 296f, subOctave = 0.34f, h1 = 0.90f, h2 = 0.70f, h3 = 0.48f, h4 = 0.42f, h5 = 0.24f, h6 = 0.16f, drive = 1.70f, turboLevel = 0.48f, hybridWhine = 0.78f, pulseRate = 8f },
            // V8_TT
            new EngineProfile { baseFreqHz = 58f, peakFreqHz = 338f, subOctave = 0.28f, h1 = 0.82f, h2 = 0.64f, h3 = 0.74f, h4 = 0.38f, h5 = 0.34f, h6 = 0.18f, drive = 1.85f, turboLevel = 0.92f, hybridWhine = 0f, pulseRate = 8f },
            // V10
            new EngineProfile { baseFreqHz = 66f, peakFreqHz = 392f, subOctave = 0.18f, h1 = 0.76f, h2 = 0.90f, h3 = 0.68f, h4 = 0.42f, h5 = 0.54f, h6 = 0.26f, drive = 1.60f, turboLevel = 0f, hybridWhine = 0f, pulseRate = 10f },
            // V12
            new EngineProfile { baseFreqHz = 74f, peakFreqHz = 446f, subOctave = 0.16f, h1 = 0.82f, h2 = 0.80f, h3 = 0.72f, h4 = 0.52f, h5 = 0.38f, h6 = 0.40f, drive = 1.54f, turboLevel = 0f, hybridWhine = 0f, pulseRate = 12f },
            // W16
            new EngineProfile { baseFreqHz = 46f, peakFreqHz = 258f, subOctave = 0.46f, h1 = 0.95f, h2 = 0.78f, h3 = 0.54f, h4 = 0.42f, h5 = 0.22f, h6 = 0.14f, drive = 1.88f, turboLevel = 1.0f, hybridWhine = 0.40f, pulseRate = 16f }
        };

        private readonly ConcurrentQueue<SfxCommand> _queue = new ConcurrentQueue<SfxCommand>();
        private readonly SynthVoice[] _voices = new SynthVoice[MaxVoices];

        private double _sampleRate = 48000.0;
        private float _invSampleRate = 1f / 48000f;
        private uint _rng = 0x5A17C0DEu;

        // DSP state
        private double _enginePhase;
        private double _enginePhaseR;
        private double _turboPhase;
        private double _hybridPhase;
        private double _nitroPhase;
        private double _lfoPhase;
        private double _limiterPhase;
        private float _smoothRpm = 0.2f;
        private float _smoothThrottle;
        private float _smoothSpeed;
        private float _smoothEngineGate;
        private float _smoothDriftEnv;
        private float _smoothNitroEnv;
        private float _smoothWindEnv;
        private float _smoothMute = 1f;
        private float _nitroLpState;
        private float _windLpState;
        private float _gearPopEnv;
        private double _gearPopPhase;
        private float _cutGain = 1f;
        private float _blowoffEnv;
        private double _blowoffPhase;
        private float _shockwaveEnv;
        private double _shockwavePhase;
        private float _collisionEnv;
        private float _collisionIntensity;
        private double _collisionPhaseA;
        private double _collisionPhaseB;
        private float _landEnv;
        private double _landPhase;
        private float _takedownEnv;
        private double _takedownPhase;
        private float _revSwellEnv;
        private BiquadBandPass _screechBp1;
        private BiquadBandPass _screechBp2;
        private BiquadBandPass _collisionBp;
        private int _filterTick;
        private float _prevThrottle;
        private float _prevRpm = 0.2f;
        private NitroStage _prevNitro;
        private int _prevGear = 1;

        private void Awake()
        {
            _sampleRate = AudioSettings.outputSampleRate > 0 ? AudioSettings.outputSampleRate : 48000.0;
            _invSampleRate = (float)(1.0 / _sampleRate);
            _screechBp1.Configure(1140f, 4.1f, (float)_sampleRate);
            _screechBp2.Configure(2260f, 4.6f, (float)_sampleRate);
            _collisionBp.Configure(1280f, 1.8f, (float)_sampleRate);

            var src = GetComponent<AudioSource>();
            src.playOnAwake = true;
            src.loop = true;
            src.spatialBlend = 0f;
            src.volume = 0.42f;
            if (!src.isPlaying) src.Play();
        }

        private void Enqueue(SfxKind kind, float p1 = 0f, float p2 = 0f)
        {
            if (muted || _queue.Count >= 40) return;
            _queue.Enqueue(new SfxCommand { kind = kind, param1 = p1, param2 = p2 });
        }

        public void PlayChirp(float frequency = 880f, float duration = 0.06f) =>
            Enqueue(SfxKind.Chirp, Mathf.Clamp(frequency, 240f, 2800f), Mathf.Clamp(duration, 0.02f, 0.25f));

        public void PlayCountdownBeep(bool isGo) =>
            Enqueue(isGo ? SfxKind.CountdownGo : SfxKind.CountdownBeep);

        public void PlayCollision(float intensity = 0.7f) =>
            Enqueue(SfxKind.Collision, Mathf.Clamp(intensity, 0.15f, 1.4f));

        public void PlayTakedown() => Enqueue(SfxKind.Takedown);
        public void PlayBoostPad() => Enqueue(SfxKind.BoostPad);
        public void PlayRampLaunch() => Enqueue(SfxKind.RampLaunch);
        public void PlayLandingThud() => Enqueue(SfxKind.LandingThud);
        public void PlayBottlePickup(bool isGold) => Enqueue(SfxKind.BottlePickup, isGold ? 1f : 0f);
        public void PlayUpgradeSuccess() => Enqueue(SfxKind.UpgradeSuccess);
        public void PlayCarPurchased() => Enqueue(SfxKind.CarPurchased);
        public void PlayRaceFinish(bool podium) => Enqueue(podium ? SfxKind.RaceFinishPodium : SfxKind.RaceFinishNormal);
        public void PlayAdSkipUnlocked() => Enqueue(SfxKind.AdSkipUnlocked);

        private void Update()
        {
            // Detect automatic transitions (gear shifts, turbo blowoff, nitro shockwave) on main thread
            if (!muted)
            {
                if (currentGear > _prevGear && speedRatio > 0.08f)
                    Enqueue(SfxKind.GearUpshift);
                else if (currentGear < _prevGear && speedRatio > 0.10f)
                    Enqueue(SfxKind.GearDownshift);

                if (_prevThrottle > 0.65f && throttle < 0.20f && _prevRpm > 0.56f)
                {
                    var prof = Profiles[Mathf.Clamp((int)engineType, 0, Profiles.Length - 1)];
                    if (prof.turboLevel > 0.2f) Enqueue(SfxKind.Blowoff);
                }

                if (nitroStage == NitroStage.SHOCKWAVE && _prevNitro != NitroStage.SHOCKWAVE)
                    Enqueue(SfxKind.ShockwaveBoom);
            }

            _prevGear = currentGear;
            _prevThrottle = throttle;
            _prevRpm = rpmNormalized;
            _prevNitro = nitroStage;
        }

        private void SpawnVoice(float startF, float endF, float durSec, float amp, float delaySec, VoiceWave wave, float pan = 0f)
        {
            int sr = (int)_sampleRate;
            int durSamples = Mathf.Max(64, Mathf.RoundToInt(durSec * sr));
            int delaySamples = Mathf.Max(0, Mathf.RoundToInt(delaySec * sr));

            int slot = -1;
            int bestElapsed = -1;
            for (int i = 0; i < MaxVoices; i++)
            {
                if (!_voices[i].active) { slot = i; break; }
                if (_voices[i].elapsedSamples > bestElapsed) { bestElapsed = _voices[i].elapsedSamples; slot = i; }
            }
            if (slot < 0) return;

            _voices[slot] = new SynthVoice
            {
                active = true,
                delaySamples = delaySamples,
                elapsedSamples = 0,
                durationSamples = durSamples,
                startFreq = startF,
                endFreq = endF,
                amplitude = amp,
                phase = 0.0,
                phaseSub = 0.0,
                pan = Mathf.Clamp(pan, -1f, 1f),
                wave = wave
            };
        }

        private void ProcessCommand(SfxCommand cmd)
        {
            switch (cmd.kind)
            {
                case SfxKind.Chirp:
                    SpawnVoice(cmd.param1, cmd.param1 * 0.72f, cmd.param2, 0.20f, 0f, VoiceWave.Sine, 0f);
                    break;
                case SfxKind.CountdownBeep:
                    SpawnVoice(523.25f, 523.25f, 0.16f, 0.24f, 0f, VoiceWave.BrightSynth, 0f);
                    break;
                case SfxKind.CountdownGo:
                    SpawnVoice(1046.50f, 1046.50f, 0.34f, 0.26f, 0f, VoiceWave.BrightSynth, -0.25f);
                    SpawnVoice(1567.98f, 1567.98f, 0.38f, 0.22f, 0.03f, VoiceWave.BrightSynth, 0.25f);
                    break;
                case SfxKind.GearUpshift:
                    _gearPopEnv = 1f;
                    _gearPopPhase = 0.0;
                    _cutGain = 0.22f;
                    break;
                case SfxKind.GearDownshift:
                    _gearPopEnv = 0.55f;
                    _gearPopPhase = 0.0;
                    _revSwellEnv = 0.45f;
                    break;
                case SfxKind.Blowoff:
                    _blowoffEnv = 1f;
                    _blowoffPhase = 0.0;
                    break;
                case SfxKind.ShockwaveBoom:
                    _shockwaveEnv = 1f;
                    _shockwavePhase = 0.0;
                    break;
                case SfxKind.Collision:
                    _collisionEnv = 1f;
                    _collisionIntensity = cmd.param1;
                    _collisionPhaseA = 0.0;
                    _collisionPhaseB = 0.0;
                    _collisionBp.Reset();
                    break;
                case SfxKind.Takedown:
                    _takedownEnv = 1f;
                    _takedownPhase = 0.0;
                    SpawnVoice(329.63f, 329.63f, 0.24f, 0.26f, 0f, VoiceWave.PowerChord, -0.3f);
                    SpawnVoice(493.88f, 659.25f, 0.40f, 0.28f, 0.06f, VoiceWave.PowerChord, 0.3f);
                    break;
                case SfxKind.BoostPad:
                    SpawnVoice(260f, 1180f, 0.28f, 0.22f, 0f, VoiceWave.BrightSynth, 0f);
                    _shockwaveEnv = Mathf.Max(_shockwaveEnv, 0.45f);
                    break;
                case SfxKind.RampLaunch:
                    SpawnVoice(220f, 740f, 0.32f, 0.20f, 0f, VoiceWave.Sine, 0f);
                    break;
                case SfxKind.LandingThud:
                    _landEnv = 1f;
                    _landPhase = 0.0;
                    break;
                case SfxKind.BottlePickup:
                    bool gold = cmd.param1 > 0.5f;
                    SpawnVoice(gold ? 880f : 659.25f, gold ? 1318.5f : 987.77f, 0.14f, 0.20f, 0f, VoiceWave.BrightSynth, -0.2f);
                    SpawnVoice(gold ? 1318.5f : 987.77f, gold ? 1760f : 1318.5f, 0.20f, 0.18f, 0.06f, VoiceWave.BrightSynth, 0.2f);
                    break;
                case SfxKind.UpgradeSuccess:
                    // Mechanical torque ratchet clicks followed by bright rising major triad
                    SpawnVoice(310f, 180f, 0.04f, 0.22f, 0f, VoiceWave.NoiseBurst, -0.25f);
                    SpawnVoice(340f, 190f, 0.04f, 0.22f, 0.065f, VoiceWave.NoiseBurst, 0.25f);
                    SpawnVoice(523.25f, 523.25f, 0.22f, 0.22f, 0.12f, VoiceWave.PowerChord, -0.3f);
                    SpawnVoice(659.25f, 659.25f, 0.24f, 0.22f, 0.20f, VoiceWave.PowerChord, 0.0f);
                    SpawnVoice(783.99f, 1046.5f, 0.36f, 0.25f, 0.28f, VoiceWave.BrightSynth, 0.3f);
                    break;
                case SfxKind.CarPurchased:
                    // Triumphant 4-note supercar unlock fanfare + showroom rev swell
                    _revSwellEnv = 1.0f;
                    SpawnVoice(392.00f, 392.00f, 0.24f, 0.24f, 0f, VoiceWave.PowerChord, -0.35f);
                    SpawnVoice(493.88f, 493.88f, 0.24f, 0.24f, 0.11f, VoiceWave.PowerChord, -0.1f);
                    SpawnVoice(587.33f, 587.33f, 0.26f, 0.26f, 0.22f, VoiceWave.PowerChord, 0.15f);
                    SpawnVoice(783.99f, 783.99f, 0.56f, 0.30f, 0.34f, VoiceWave.BrightSynth, 0.0f);
                    SpawnVoice(1174.66f, 1174.66f, 0.52f, 0.18f, 0.36f, VoiceWave.Sine, 0.35f);
                    break;
                case SfxKind.RaceFinishPodium:
                    SpawnVoice(523.25f, 523.25f, 0.22f, 0.24f, 0f, VoiceWave.PowerChord, -0.3f);
                    SpawnVoice(659.25f, 659.25f, 0.22f, 0.24f, 0.12f, VoiceWave.PowerChord, 0.0f);
                    SpawnVoice(783.99f, 783.99f, 0.26f, 0.25f, 0.24f, VoiceWave.PowerChord, 0.3f);
                    SpawnVoice(1046.50f, 1046.50f, 0.55f, 0.28f, 0.36f, VoiceWave.BrightSynth, 0.0f);
                    break;
                case SfxKind.RaceFinishNormal:
                    SpawnVoice(440f, 440f, 0.24f, 0.20f, 0f, VoiceWave.BrightSynth, -0.2f);
                    SpawnVoice(554.37f, 554.37f, 0.36f, 0.20f, 0.14f, VoiceWave.BrightSynth, 0.2f);
                    break;
                case SfxKind.AdSkipUnlocked:
                    SpawnVoice(1046.5f, 1318.5f, 0.10f, 0.16f, 0f, VoiceWave.Sine, 0f);
                    break;
            }
        }

        private void OnAudioFilterRead(float[] data, int channels)
        {
            // Drain queued one-shot commands
            while (_queue.TryDequeue(out var cmd))
                ProcessCommand(cmd);

            int idx = Mathf.Clamp((int)engineType, 0, Profiles.Length - 1);
            EngineProfile prof = Profiles[idx];

            float targetMute = muted ? 0f : 1f;
            float targetRpm = Mathf.Clamp01(rpmNormalized) + _revSwellEnv * 0.45f;
            float targetThr = showroomIdle ? 0.06f : Mathf.Clamp01(throttle);
            float targetGate = showroomIdle ? 0.36f : 1f;
            float targetDrift = (!isAirborne && isDrifting && speedRatio > 0.06f) ? Mathf.Clamp01(0.45f + speedRatio * 0.85f) : 0f;
            float targetNitro = nitroStage == NitroStage.SHOCKWAVE ? 1.0f
                : nitroStage == NitroStage.PERFECT ? 0.78f
                : nitroStage == NitroStage.NORMAL ? 0.56f
                : 0f;
            float targetWind = speedRatio > 0.35f ? Mathf.Clamp01((speedRatio - 0.35f) * 1.4f) : 0f;

            // Update tire screech filter frequencies smoothly every ~256 frames
            _filterTick++;
            if (_filterTick >= 4)
            {
                _filterTick = 0;
                float wobble = 1f + 0.075f * Mathf.Sin((float)_lfoPhase);
                _lfoPhase = (_lfoPhase + TwoPi * 0.32) % TwoPi;
                _screechBp1.Configure((1090f + speedRatio * 340f) * wobble, 4.1f, (float)_sampleRate);
                _screechBp2.Configure((2140f + speedRatio * 560f) * wobble, 4.6f, (float)_sampleRate);
            }

            float sr = (float)_sampleRate;
            float invSr = _invSampleRate;
            int frames = data.Length / channels;

            for (int f = 0; f < frames; f++)
            {
                // xorshift32 PRNG [-1, 1]
                _rng ^= _rng << 13;
                _rng ^= _rng >> 17;
                _rng ^= _rng << 5;
                float noise = ((_rng >> 8) * (1f / 8388608f)) - 1f;

                _smoothMute += (targetMute - _smoothMute) * 0.004f;
                _smoothRpm += (Mathf.Clamp01(targetRpm) - _smoothRpm) * 0.0038f;
                _smoothThrottle += (targetThr - _smoothThrottle) * 0.0055f;
                _smoothSpeed += (speedRatio - _smoothSpeed) * 0.002f;
                _smoothEngineGate += (targetGate - _smoothEngineGate) * 0.0018f;
                _smoothDriftEnv += (targetDrift - _smoothDriftEnv) * (targetDrift > _smoothDriftEnv ? 0.006f : 0.0015f);
                _smoothNitroEnv += (targetNitro - _smoothNitroEnv) * (targetNitro > _smoothNitroEnv ? 0.008f : 0.002f);
                _smoothWindEnv += (targetWind - _smoothWindEnv) * 0.0015f;
                _cutGain += (1f - _cutGain) * 0.0032f;
                _revSwellEnv *= 0.99994f;

                float mixL = 0f;
                float mixR = 0f;

                // 1. Multi-harmonic stereo engine + firing pulse + redline limiter + turbo + hybrid whine
                if (_smoothEngineGate > 0.002f)
                {
                    float f0 = prof.baseFreqHz + (prof.peakFreqHz - prof.baseFreqHz) * _smoothRpm;
                    double inc = f0 * invSr;
                    _enginePhase += inc;
                    if (_enginePhase >= 2.0) _enginePhase -= 2.0;
                    _enginePhaseR += inc * 1.0035; // subtle stereo exhaust pipe widening
                    if (_enginePhaseR >= 2.0) _enginePhaseR -= 2.0;

                    float radL = (float)(TwoPi * _enginePhase);
                    float radR = (float)(TwoPi * _enginePhaseR);

                    float waveL = prof.subOctave * Mathf.Sin(radL * 0.5f)
                        + prof.h1 * Mathf.Sin(radL)
                        + prof.h2 * Mathf.Sin(radL * 2f)
                        + prof.h3 * Mathf.Sin(radL * 3f)
                        + prof.h4 * Mathf.Sin(radL * 4f)
                        + prof.h5 * Mathf.Sin(radL * 5f)
                        + prof.h6 * Mathf.Sin(radL * 6f);
                    float waveR = prof.subOctave * Mathf.Sin(radR * 0.5f)
                        + prof.h1 * Mathf.Sin(radR)
                        + prof.h2 * Mathf.Sin(radR * 2f)
                        + prof.h3 * Mathf.Sin(radR * 3f)
                        + prof.h4 * Mathf.Sin(radR * 4f)
                        + prof.h5 * Mathf.Sin(radR * 5f)
                        + prof.h6 * Mathf.Sin(radR * 6f);

                    float firingPulse = 0.88f + 0.12f * Mathf.Sin(radL * (prof.pulseRate * 0.5f));
                    float limiter = 1f;
                    if (_smoothRpm > 0.94f && !showroomIdle)
                    {
                        _limiterPhase = (_limiterPhase + 24.0 * invSr) % 1.0;
                        limiter = _limiterPhase > 0.42 ? 1f : 0.35f;
                    }

                    float drive = prof.drive * (0.72f + 0.48f * _smoothThrottle);
                    float engGain = (0.14f + 0.24f * _smoothThrottle + 0.08f * _smoothRpm) * _smoothEngineGate * _cutGain * firingPulse * limiter;
                    mixL += (float)Math.Tanh(waveL * drive * 0.36) * engGain;
                    mixR += (float)Math.Tanh(waveR * drive * 0.36) * engGain;

                    if (prof.turboLevel > 0.01f)
                    {
                        float tFreq = 1280f + _smoothRpm * 3200f;
                        _turboPhase = (_turboPhase + tFreq * invSr) % 1.0;
                        float tGain = prof.turboLevel * (0.008f + 0.048f * _smoothThrottle * _smoothRpm * _smoothRpm) * _smoothEngineGate;
                        float tSig = Mathf.Sin((float)(TwoPi * _turboPhase)) * tGain;
                        mixL += tSig * 0.85f;
                        mixR += tSig * 1.15f;
                    }

                    if (prof.hybridWhine > 0.01f)
                    {
                        float hFreq = 560f + _smoothSpeed * 2150f;
                        _hybridPhase = (_hybridPhase + hFreq * invSr) % 1.0;
                        float hGain = prof.hybridWhine * (0.014f + 0.028f * _smoothThrottle) * _smoothEngineGate;
                        float hSig = Mathf.Sin((float)(TwoPi * _hybridPhase)) * hGain;
                        mixL += hSig * 1.12f;
                        mixR += hSig * 0.88f;
                    }
                }

                // 2. Gearshift exhaust pop & turbo blow-off flutter
                if (_gearPopEnv > 0.002f)
                {
                    float pFreq = 52f + 135f * _gearPopEnv;
                    _gearPopPhase += pFreq * invSr;
                    float pop = (Mathf.Sin((float)(TwoPi * _gearPopPhase)) * 0.55f + noise * 0.45f) * _gearPopEnv * 0.28f;
                    mixL += pop;
                    mixR += pop;
                    _gearPopEnv *= 0.9968f;
                }
                if (_blowoffEnv > 0.002f)
                {
                    float flutter = 0.5f + 0.5f * Mathf.Sin((float)(TwoPi * (1f - _blowoffEnv) * 6.5f));
                    float bFreq = 1850f + 1100f * _blowoffEnv;
                    _blowoffPhase += bFreq * invSr;
                    float bo = (Mathf.Sin((float)(TwoPi * _blowoffPhase)) * 0.6f + noise * 0.4f) * flutter * _blowoffEnv * 0.11f;
                    mixL += bo * 0.8f;
                    mixR += bo * 1.2f;
                    _blowoffEnv *= 0.9985f;
                }

                // 3. Band-pass tire drift screech
                if (_smoothDriftEnv > 0.002f)
                {
                    float sc = (_screechBp1.Process(noise) * 0.68f + _screechBp2.Process(noise) * 0.54f) * _smoothDriftEnv * 0.24f;
                    mixL += sc * 1.08f;
                    mixR += sc * 0.92f;
                }

                // 4. High-speed aerodynamic wind rush
                if (_smoothWindEnv > 0.002f)
                {
                    _windLpState += (noise - _windLpState) * 0.09f;
                    float w = _windLpState * _smoothWindEnv * 0.10f;
                    mixL += w;
                    mixR += w * 0.95f;
                }

                // 5. 3-stage nitro jet plasma roar + shockwave boom
                if (_smoothNitroEnv > 0.002f)
                {
                    float lpAlpha = nitroStage == NitroStage.NORMAL ? 0.13f : 0.22f;
                    _nitroLpState += (noise - _nitroLpState) * lpAlpha;
                    float nFreq = nitroStage == NitroStage.SHOCKWAVE ? 110f + 190f * _smoothRpm
                        : nitroStage == NitroStage.PERFECT ? 390f + 220f * _smoothRpm
                        : 270f + 160f * _smoothRpm;
                    _nitroPhase = (_nitroPhase + nFreq * invSr) % 1.0;
                    float plasma = Mathf.Sin((float)(TwoPi * _nitroPhase)) * 0.38f + Mathf.Sin((float)(TwoPi * _nitroPhase * 2.0)) * 0.18f;
                    float nSig = (_nitroLpState * 0.85f + plasma * 0.35f) * _smoothNitroEnv * 0.28f;
                    mixL += nSig;
                    mixR += nSig;
                }
                if (_shockwaveEnv > 0.002f)
                {
                    float boomF = 36f + 118f * _shockwaveEnv * _shockwaveEnv;
                    _shockwavePhase += boomF * invSr;
                    float boom = (Mathf.Sin((float)(TwoPi * _shockwavePhase)) + 0.35f * Mathf.Sin((float)(TwoPi * _shockwavePhase * 0.5))) * _shockwaveEnv * 0.34f;
                    mixL += boom;
                    mixR += boom;
                    _shockwaveEnv *= 0.9991f;
                }

                // 6. Impacts, landings & takedown boom
                if (_collisionEnv > 0.002f)
                {
                    _collisionPhaseA += (62f + 90f * _collisionEnv) * invSr;
                    _collisionPhaseB += 210f * invSr;
                    float crunch = _collisionBp.Process(noise) * 0.7f;
                    float thud = Mathf.Sin((float)(TwoPi * _collisionPhaseA)) * 0.65f + Mathf.Sin((float)(TwoPi * _collisionPhaseB)) * 0.22f;
                    float cSig = (thud + crunch) * _collisionEnv * _collisionIntensity * 0.32f;
                    mixL += cSig;
                    mixR += cSig;
                    _collisionEnv *= 0.9986f;
                }
                if (_landEnv > 0.002f)
                {
                    _landPhase += (48f + 56f * _landEnv) * invSr;
                    float lSig = (Mathf.Sin((float)(TwoPi * _landPhase)) * 0.8f + noise * 0.18f) * _landEnv * 0.28f;
                    mixL += lSig;
                    mixR += lSig;
                    _landEnv *= 0.9984f;
                }
                if (_takedownEnv > 0.002f)
                {
                    _takedownPhase += (44f + 110f * _takedownEnv) * invSr;
                    float td = (Mathf.Sin((float)(TwoPi * _takedownPhase)) * 0.8f + noise * 0.3f) * _takedownEnv * 0.34f;
                    mixL += td;
                    mixR += td;
                    _takedownEnv *= 0.9992f;
                }

                // 7. Polyphonic SFX voices
                for (int v = 0; v < MaxVoices; v++)
                {
                    if (!_voices[v].active) continue;
                    if (_voices[v].delaySamples > 0)
                    {
                        _voices[v].delaySamples--;
                        continue;
                    }
                    float t = _voices[v].elapsedSamples / (float)_voices[v].durationSamples;
                    if (t >= 1f)
                    {
                        _voices[v].active = false;
                        continue;
                    }
                    float freq = Mathf.Lerp(_voices[v].startFreq, _voices[v].endFreq, t);
                    _voices[v].phase += freq * invSr;
                    _voices[v].phaseSub += freq * 1.5f * invSr;
                    float env = Mathf.Sin(Mathf.Min(1f, t * 14f) * Mathf.PI * 0.5f) * (1f - t) * (1f - t);
                    float s;
                    switch (_voices[v].wave)
                    {
                        case VoiceWave.BrightSynth:
                            s = Mathf.Sin((float)(TwoPi * _voices[v].phase)) * 0.7f + Mathf.Sin((float)(TwoPi * _voices[v].phaseSub)) * 0.3f;
                            break;
                        case VoiceWave.PowerChord:
                            s = Mathf.Sin((float)(TwoPi * _voices[v].phase)) * 0.52f
                                + Mathf.Sin((float)(TwoPi * _voices[v].phaseSub)) * 0.34f
                                + Mathf.Sin((float)(TwoPi * _voices[v].phase * 2.0)) * 0.22f;
                            break;
                        case VoiceWave.NoiseBurst:
                            s = noise * 0.65f + Mathf.Sin((float)(TwoPi * _voices[v].phase)) * 0.35f;
                            break;
                        default:
                            s = Mathf.Sin((float)(TwoPi * _voices[v].phase));
                            break;
                    }
                    float vs = s * env * _voices[v].amplitude;
                    float panL = Mathf.Sqrt(0.5f * (1f - _voices[v].pan));
                    float panR = Mathf.Sqrt(0.5f * (1f + _voices[v].pan));
                    mixL += vs * panL * 1.35f;
                    mixR += vs * panR * 1.35f;
                    _voices[v].elapsedSamples++;
                }

                // Master mute smoothing & soft limiter
                mixL = (float)Math.Tanh(mixL * 1.15) * _smoothMute * 0.85f;
                mixR = (float)Math.Tanh(mixR * 1.15) * _smoothMute * 0.85f;

                int baseIdx = f * channels;
                if (channels >= 2)
                {
                    data[baseIdx] = mixL;
                    data[baseIdx + 1] = mixR;
                    for (int c = 2; c < channels; c++) data[baseIdx + c] = 0.5f * (mixL + mixR);
                }
                else
                {
                    data[baseIdx] = 0.5f * (mixL + mixR);
                }
            }
        }
    }
}
