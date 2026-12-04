# ADR 0002 · Platform Location and Replay

**Status** Implemented for Live and foreground recording. The OnePlus PLC110 passed the [screen-locked Road walk](../evaluation/README.md#screen-locked-road-walk).

## Decision

Use Android `LocationManager` with `GPS_PROVIDER` and the explicit `Looper` listener overload. Register on the acquisition worker. Copy each fix to an immutable domain sample and tag it with the subscription generation. Feed synthetic replay through the same worker interface. Require precise permission for a saved trajectory. Provide a clear state for approximate or missing input. [Location research](../RESEARCH.md#location-source)

Use `NETWORK_PROVIDER` for an approximate preview when the platform makes it available. The preview lease follows the visible Live destination and releases before recording requests GPS fixes. The service starts from a visible user action, promotes itself with a location notification and supplies Pause, Resume and Stop actions scoped to the reserved journey ID. A user can record using the in-app controls when notifications are disabled. Recover unfinished live journeys from Room at the next launch. [Android location permissions](https://developer.android.com/develop/sensors-and-location/location/permissions/runtime), [Foreground service launch](https://developer.android.com/develop/background-work/services/fgs/launch), [Notification permission](https://developer.android.com/develop/ui/compose/notifications/notification-permission)

## Alternatives and consequences

Play services Fused Location can combine location inputs and improve availability on compatible devices. AMap Location offers additional regional network services, with SDK and privacy obligations. The platform choice eliminates both dependencies for acquisition and can rely on GNSS without network tiles. Fix availability under poor reception remains device- and environment-dependent.

Measure real callback behavior, coarse and denied permission, provider disable and background recording on the primary device. Compare coverage, permissions, provenance and actual fixes on that device before considering an alternate provider.
