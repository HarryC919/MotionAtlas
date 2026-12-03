# Synthetic Replay Fixtures

`replay_baseline.json` contains original synthetic test data created for MotionAtlas. All legs lie on the equator to make their expected distances independently calculable. The labels designate hypothetical transport modes. The coordinates come from no real route or person.

Version 1 uses a UTC base and integer elapsed offsets in milliseconds. Each case has its own clock starting at zero. Fixes use WGS84 latitude and longitude in decimal degrees, horizontal accuracy and altitude in metres, and provider speed in m/s. Missing optional fields mean unavailable. Controls and fixes appear in intended ingress order. The future replay driver advances the test clock, sends each item through the normal engine contract and waits at command barriers for deterministic transitions. Use the `expected` object as the independent test oracle.

Road covers provider speed and one derived value. Rail skips a pause interval. Air crosses the antimeridian and then loses signal. Water derives speed from displacements and starts with unavailable speed. The [test plan](../docs/TEST_PLAN.md#deterministic-replay-baseline) gives tolerances and adverse cases. The scaffold ships the fixtures in the project tree for tests and does not package them as user journey data.
