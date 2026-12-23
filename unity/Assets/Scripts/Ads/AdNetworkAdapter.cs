using NitroApex.Core;

namespace NitroApex.Ads
{
    public interface IAdNetworkAdapter
    {
        bool PrivacyNonPersonalizedOnly { get; }
        AdCreativeMeta NextCreative(AdPlacementType placement);
        void OnAdCompleted(string sessionId, AdPlacementType placement);
    }

    /// <summary>
    /// Privacy-first contextual ad adapter: zero AD_ID, zero profiling, zero cookies.
    /// </summary>
    public class ContextualPrivacyAdAdapter : IAdNetworkAdapter
    {
        public bool PrivacyNonPersonalizedOnly => true;
        private int _index;

        private readonly AdCreativeMeta[] _creatives =
        {
            new AdCreativeMeta { code = "APEX-GT", accent = NitroPalette.NeonCyan, secondary = NitroPalette.SapphireBlue, emblemIndex = 0 },
            new AdCreativeMeta { code = "HYPER-OIL", accent = NitroPalette.NitroAmber, secondary = NitroPalette.RaceRed, emblemIndex = 1 },
            new AdCreativeMeta { code = "CARBON-X", accent = NitroPalette.ShockwaveViolet, secondary = NitroPalette.NeonCyan, emblemIndex = 2 },
            new AdCreativeMeta { code = "VOLT-AERO", accent = NitroPalette.Emerald, secondary = NitroPalette.GoldStar, emblemIndex = 3 }
        };

        public AdCreativeMeta NextCreative(AdPlacementType placement)
        {
            return NextCreative(placement, AdEngineProvider.LOCAL_FALLBACK);
        }

        public AdCreativeMeta NextCreative(AdPlacementType placement, AdEngineProvider provider)
        {
            var src = _creatives[_index % _creatives.Length];
            _index++;
            return new AdCreativeMeta
            {
                code = src.code,
                accent = src.accent,
                secondary = src.secondary,
                emblemIndex = src.emblemIndex,
                provider = provider
            };
        }

        public void OnAdCompleted(string sessionId, AdPlacementType placement)
        {
            // Zero behavioral tracking
        }
    }
}
