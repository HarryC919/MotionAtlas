# ADR 0005 · Basemap and Coordinate Boundary

**Status** Selected on 2026-12-03. SDK integration and device validation are pending.

## Decision

Use the full AMap 3D Map SDK for Android in Atlas. The project owner selected it for the primary demonstration region, mainland China. Keep WGS84 coordinates, location acquisition, storage and metrics independent of the SDK. Apply AMap's supported coordinate conversion in the map adapter when displaying routes in mainland China. Render each trajectory segment independently, bound the routes and points drawn, and handle antimeridian crossings in the adapter. Provide a labeled route-only view when the basemap is unavailable.

## Alternatives considered

The initial comparison also considered AMap's Lightweight Android Map SDK, MapLibre Native with a separate tile and style source, and Google Maps on a GMS-capable device. [Map research](../RESEARCH.md#map-providers)

## Integration and validation

Integrate the SDK after replay validation, durable recording and the physical-device walk. Qualify the SDK version, minimum API and ABIs during integration. Bind the key to the app's package and signing certificate and keep it in ignored local configuration. On the [primary phone](0001-sdk-and-build.md#primary-course-device), verify map launch, APK footprint and polyline updates. Check alignment against a known route in mainland China. Check attribution, data traffic, pricing, screenshot and cache terms, and the route-only behavior without tiles.

The local archive `tmp/AMap_Android_SDK_All.zip` contains a combined JAR with the full 3D Map SDK 11.3.300 (build `11.3.300.173`), Search 9.8.1 and Location 11.3.300. It supplies native libraries for `arm64-v8a` and `armeabi-v7a`, plus separate map and search demo and documentation archives. The ZIP checks passed. Use the bundle as an integration candidate and verify map startup and key authentication on the OnePlus.
