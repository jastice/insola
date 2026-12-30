# Open issues

Moved from Beads on 2026-12-30. All were open and created on 2026-08-05. Delete an entry when it's done.

## High priority

### Phase 3: manual corrections, timeline, and persistence

Implement inspectable manual exposure corrections (indoors, shade, sunscreen, covered, undo), an exposure-timeline reducer and UI, and durable forecast/exposure persistence using SQLDelight. Dashboard dose must reflect corrections across relaunches.

- **Type:** feature
- **Done when:** Corrections produce durable exposure intervals; timeline renders dose contribution; dashboard reacts to corrections; state and cached forecast survive relaunch.
- **Blocked by:** Introduce Compose Navigation for multi-screen flows
- **So far:** Outdoor times and sunscreen can be edited, and today's entries survive a relaunch (stored as JSON, not SQLDelight). Still open: shade, covered and undo, the timeline, and the cached forecast.

## Medium priority

### Introduce Compose Navigation for multi-screen flows

Add Navigation Compose Multiplatform when the timeline or another second screen is implemented, preserving the current dashboard flow.

- **Type:** task
- **Done when:** The dashboard and timeline can be reached through explicit navigation with predictable back behavior.

### Phase 4: passive exposure estimation

Add background location collection, activity recognition, foreground ambient-light evidence, an OutdoorProbabilityHeuristic, automatic interval generation, confidence handling, and permission onboarding. Manual corrections remain authoritative.

- **Type:** feature
- **Done when:** Passive evidence can generate intervals; manual corrections override it; confidence drops for stale evidence; background permissions are explained.
- **Blocked by:** Phase 3: manual corrections, timeline, and persistence

### Verify Phase 2 on a Play Services device or emulator

Run the Android app on a physical device or emulator with Google Play Services and manually verify real location, real Open-Meteo forecast, dashboard behavior, sensitivity changes, and dev mode. Record results and any defects.

- **Type:** task
- **Done when:** A Play Services-capable device/emulator run is documented; location and live forecast behavior have been exercised; any defects have follow-up issues.
- **So far:** The live forecast, device location, dashboard and dev mode ran on a Play Services emulator on 2026-12-30, with the location set by hand. A run on a real phone is still open.

## Low priority

### Support manual locations and multi-day UV forecasts

Add manual city/coordinate entry and support browsing forecasts across multiple days.

- **Type:** feature
- **Done when:** Users can set a location without device location and view forecast data for multiple days.
- **So far:** A city can be picked by name. Still open: entering coordinates and forecasts for several days.

### Re-enable and complete iOS support

Re-enable Kotlin iOS targets, generate/configure the Xcode project, add a Core Location DeviceLocationSource, and validate the simulator build.

- **Type:** feature
- **Done when:** iOS targets compile; an Xcode project is present and configured; Core Location resolves device location; simulator framework build succeeds.

### Phase 5: polish, notifications, and privacy controls

Add budget/vitamin-D notifications, data deletion, confidence copy, and tune defaults and thresholds.

- **Type:** feature
- **Done when:** Notifications fire only under intended conditions; delete-all clears persistent data; user-facing copy and defaults are reviewed.
- **Blocked by:** Phase 3: manual corrections, timeline, and persistence

## Someday priority

### Evaluate Koin when manual dependency injection becomes unwieldy

Assess whether the MainActivity-to-ViewModel manual constructor wiring has become difficult to maintain; introduce Koin only if it materially simplifies the dependency graph.

- **Type:** task
- **Done when:** A decision is recorded; if Koin is adopted, existing wiring remains testable and behaviorally unchanged.
