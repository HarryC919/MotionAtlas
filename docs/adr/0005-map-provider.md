# ADR 0005 · Basemap and Coordinate Boundary

**Status** Selected on 2026-12-03 and integrated on 2026-12-04. See the [map verification record](../evaluation/README.md#atlas-and-amap).

## Decision

Use the full AMap 3D Map SDK for Android in Atlas. The project owner selected it for the primary demonstration region, mainland China. Keep WGS84 coordinates, location acquisition, storage and metrics independent of the SDK. Apply AMap's supported coordinate conversion in the map adapter when displaying routes in mainland China. Render each trajectory segment independently, bound the routes and points drawn, and handle antimeridian crossings in the adapter. Provide a labeled route-only view when the basemap is unavailable.

## Alternatives considered

The initial comparison also considered AMap's Lightweight Android Map SDK, MapLibre Native with a separate tile and style source, and Google Maps on a GMS-capable device. [Map research](../RESEARCH.md#map-providers)

## Integration and validation

The official all-in-one archive contains a combined JAR with full 3D Map 11.3.300 (build `11.3.300.173`), Search 9.8.1 and Location 11.3.300. The map view uses the 3D Map API. Acquisition stays with Android `LocationManager`. Gradle extracts the pinned JAR and native libraries for `arm64-v8a` and `armeabi-v7a` from the local ZIP. The SDK archive and signing-bound key in `.env` stay out of version control. Without the SDK, Gradle compiles the route-only renderer. [Local setup](../../README.md#enable-the-amap-basemap)

The map is opt-in. AMap receives map tile requests for the viewed area, which can reveal a route's general location. MotionAtlas passes route overlays to the SDK renderer and disables the SDK's optional collection setting. It does not call the SDK's Location, Search or trace services. Compose mounts the texture map only in a map view after consent. The renderer forwards its host resume, pause and release events and keeps vendor attribution visible. Route geometry and canonical metrics remain available without the basemap. [AMap privacy policy](https://lbs.amap.com/pages/privacy/)

Cached map views may render without a new tile request. Use either a successful tile callback or the SDK's completed-frame status after map initialization. The application uses the returned status and discards the bitmap without storing it. A validated network loss, load timeout or sustained tile errors returns the view to the local route preview. [AMap render status API](https://a.amap.com/lbs/static/unzip/Android_Map_Doc/3D/com/amap/api/maps/AMap.OnMapScreenShotListener.html)

Atlas filters recorded live routes before taking the 40 most recent results (eight until [ADR 0006](0006-ui-usability-revisions.md)). It draws at most 256 sampled locations per route. Journey detail reads at most 1,024. Sampling uses ordered sequences and includes the first and last fix and the edges of represented segments. The renderer never connects across segment IDs and uses a wrapped viewport for routes crossing the antimeridian. AMap's regional GPS conversion operates only on display geometry. On the [primary phone](0001-sdk-and-build.md#primary-course-device), verify tile loading and alignment on a known route in mainland China.
