using NitroApex.Core;
using UnityEngine;

namespace NitroApex.Audio
{
    /// <summary>
    /// Procedural multi-cylinder supercar engine synthesizer (zero external audio files needed).
    /// Generates smooth harmonic engine growl, drift tire screech, nitro jet rush, and UI chirps.
    /// </summary>
    [RequireComponent(typeof(AudioSource))]
    public class ProceduralAudioSynth : MonoBehaviour
    {
        public bool muted;
        public float rpmNormalized = 0.2f;
        public float speedRatio;
        public bool isDrifting;
        public NitroStage nitroStage = NitroStage.NONE;
        public EngineType engineType = EngineType.V10;

        private double _phase1;
        private double _phase2;
        private double _sampleRate = 48000.0;
        private float _noiseState = 0.1337f;
        private float _chirpFreq;
        private float _chirpTimer;
        private float _env;

        private void Awake()
        {
            _sampleRate = AudioSettings.outputSampleRate > 0 ? AudioSettings.outputSampleRate : 48000.0;
            var src = GetComponent<AudioSource>();
            src.playOnAwake = true;
            src.loop = true;
            src.spatialBlend = 0f;
            src.volume = 0.32f;
            if (!src.isPlaying) src.Play();
        }

        public void PlayChirp(float frequency = 880f, float duration = 0.08f)
        {
            if (muted) return;
            _chirpFreq = frequency;
            _chirpTimer = duration;
        }

        private float BaseFreqForEngine(EngineType t)
        {
            switch (t)
            {
                case EngineType.V6_TT: return 68f;
                case EngineType.FLAT_6: return 74f;
                case EngineType.V8_HYBRID: return 82f;
                case EngineType.V8_TT: return 78f;
                case EngineType.V10: return 92f;
                case EngineType.V12: return 104f;
                default: return 62f; // W16 deep roar
            }
        }

        private void OnAudioFilterRead(float[] data, int channels)
        {
            if (muted)
            {
                for (int i = 0; i < data.Length; i++) data[i] = 0f;
                return;
            }

            float targetEnv = Mathf.Clamp01(0.18f + speedRatio * 0.45f + (nitroStage != NitroStage.NONE ? 0.25f : 0f));
            float baseF = BaseFreqForEngine(engineType);
            float f1 = baseF * (1f + rpmNormalized * 2.75f);
            float f2 = f1 * (nitroStage == NitroStage.SHOCKWAVE ? 2.5f : 1.5f);
            double inc1 = f1 / _sampleRate;
            double inc2 = f2 / _sampleRate;

            for (int i = 0; i < data.Length; i += channels)
            {
                _env = Mathf.Lerp(_env, targetEnv, 0.002f);
                _phase1 += inc1; if (_phase1 >= 1.0) _phase1 -= 1.0;
                _phase2 += inc2; if (_phase2 >= 1.0) _phase2 -= 1.0;

                float saw = (float)(_phase1 * 2.0 - 1.0) * 0.42f;
                float sine = Mathf.Sin((float)(_phase2 * Mathf.PI * 2.0)) * 0.35f;
                float sample = (saw + sine) * _env * 0.22f;

                // White noise for nitro whoosh or tire drift
                _noiseState = (_noiseState * 1103515245f + 12345f) % 2147483647f;
                float noise = ((_noiseState / 2147483647f) * 2f - 1f);
                if (nitroStage != NitroStage.NONE) sample += noise * 0.09f;
                if (isDrifting) sample += noise * 0.07f;

                // Short UI / countdown chirp
                if (_chirpTimer > 0f)
                {
                    sample += Mathf.Sin((float)(_chirpTimer * _chirpFreq * Mathf.PI * 2.0)) * 0.25f;
                    _chirpTimer -= (float)(1.0 / _sampleRate);
                }

                float clamped = Mathf.Clamp(sample, -0.8f, 0.8f);
                for (int c = 0; c < channels; c++) data[i + c] = clamped;
            }
        }
    }
}
