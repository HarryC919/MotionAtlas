# ADR 0002 · Platform Location and Replay

**Status** Selected design for the tracking milestone, pending physical validation.

## Decision

Use Android `LocationManager` with `GPS_PROVIDER` and the explicit `Looper` listener overload. Register on the acquisition worker. Copy each fix to an immutable domain sample and tag it with the subscription generation. Feed synthetic replay through the same worker interface. Require precise permission for a saved trajectory. Provide a clear state for approximate or missing input. [Location research](../RESEARCH.md#location-source)

## Alternatives and consequences

Play services Fused Location can combine location inputs and improve availability on compatible devices. AMap Location offers additional regional network services, with SDK and privacy obligations. The platform choice eliminates both dependencies for acquisition and can rely on GNSS without network tiles. Fix availability under poor reception remains device- and environment-dependent.

Measure real callback behavior, coarse and denied permission, provider disable and background recording. Consider an alternate provider only after comparing coverage, permissions, provenance and actual fixes on the intended device.
