# ADR 0002 · Platform Location and Replay

**Status** Implemented for Live and foreground recording. The OnePlus PLC110 passed the [screen-locked Road walk](../evaluation/README.md#screen-locked-road-walk).

## Decision

Use Android `LocationManager` with `GPS_PROVIDER` and the explicit `Looper` listener overload. Register on the acquisition worker. Copy each fix to an immutable domain sample and tag it with the subscription generation. Feed synthetic replay through the same worker interface. Require precise permission for a saved trajectory. Provide a clear state for approximate or missing input. [Location research](../RESEARCH.md#location-source)

Use `NETWORK_PROVIDER` for an approximate preview when the platform makes it available. The preview lease follows the visible Live destination and releases before recording requests GPS fixes. The service starts from a visible user action, promotes itself with a location notification and supplies Pause, Resume and Stop actions scoped to the reserved journey ID. A user can record using the in-app controls when notifications are disabled. Recover unfinished live journeys from Room at the next launch. [Android location permissions](https://developer.android.com/develop/sensors-and-location/location/permissions/runtime), [Foreground service launch](https://developer.android.com/develop/background-work/services/fgs/launch), [Notification permission](https://developer.android.com/develop/ui/compose/notifications/notification-permission)

## Alternatives and consequences

Play services Fused Location can combine location inputs and improve availability on compatible devices. AMap Location offers additional regional network services, with SDK and privacy obligations. The platform choice eliminates both dependencies for acquisition and can rely on GNSS without network tiles. Fix availability under poor reception remains device- and environment-dependent.

Measure real callback behavior, coarse and denied permission, provider disable and background recording on the primary device. Compare coverage, permissions, provenance and actual fixes on that device before considering an alternate provider.

## Field-trial update: GPS primary with automatic network fallback (2026-12-12)

During the December 11, 2026 physical field trials on the OnePlus PLC110 (Android 16, API 36), pure `GPS_PROVIDER` produced zero callbacks inside Chinese high-speed rail carriages (two consecutive recordings of 174 s and 142 s with `callbacks = 0`) and in underground metro tunnels, while platform `NETWORK_PROVIDER` and `FUSED_PROVIDER` remained active without Google Play services (`hAcc ~ 30–50 m`).

- **Decision.** Keep `GPS_PROVIDER` as the sole primary source whenever GNSS delivers good fixes (`hAcc <= 25 m`). On the acquisition Looper (`motionatlas-acquisition`), if no good GNSS fix arrives for 5 seconds (`FIX_GAP_NANOS`), automatically attach Android's platform `NETWORK_PROVIDER` (falling back to `FUSED_PROVIDER` on API 31+ if network is disabled) at 2-second intervals and tag each fix with `LocationSourceKind.NETWORK`. The moment a good GNSS fix returns, immediately detach the fallback listener and resume pure 1 Hz GNSS.
- **Measurement safeguards.** `JourneyAccumulator` accepts network fallback fixes up to `200 m` horizontal accuracy and uses a `15 s` continuity gap between consecutive network fixes so moving rail/metro sessions stay connected. For network-fallback steps, displacement is measured from the last confirmed distance anchor (`distanceAnchor`) and only added once cumulative displacement from that anchor exceeds the larger horizontal accuracy radius; this keeps stationary indoor jitter at `0 m` while preserving steady moving trips whose per-2 s steps are smaller than the accuracy radius (and derives speed from the anchor interval when provider speed is absent). `FallbackLocationRelay` shares provider-loss state across primary GNSS and fallback listeners so a provider outage always marks the next emitted fix with `followsProviderLoss = true` and opens a `PROVIDER_LOST` segment. The Live status badge discloses network fallback explicitly (`Network · ±N m`, warning tone) rather than reporting GPS good.
