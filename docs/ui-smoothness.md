# UI smoothness

A record of the jank work on the launcher UI: what was measured, what changed, and what the
numbers did. `scripts/argosy-perf.sh` is the measurement; it drives the app with key events only
and reads `dumpsys gfxinfo`, so a run is identical whether or not anyone is holding the device.

## Method

```
ARGOSY_DEVICE=<serial> scripts/argosy-perf.sh <label> warm
```

The run force-stops the app, starts it, waits for the library and its covers to load, then scrolls
the home strip right and back, opens and closes the quick menu, quick settings and the drawer, and
dumps `gfxinfo`. `summary.txt` in the run directory carries the jank count, the frame-time
percentiles and the missed-vsync and slow-thread counters.

Device: Retroid Pocket Duo, Android 16 (SDK 36), 1080x1920.

## Baseline

Two runs before any change:

| run | frames | janky | p50 | p90 | p95 | p99 | slow UI thread | slow draw |
|-----|--------|-------|-----|-----|-----|-----|----------------|-----------|
| 1 | 474 | 231 (48.7%) | 24ms | 77ms | 101ms | 150ms | 224 | 22 |
| 2 | 298 | 113 (37.9%) | 18ms | 69ms | 109ms | 150ms | 112 | 44 |

GPU percentiles sat at 1-2ms throughout, and `Number Slow UI thread` ran an order of magnitude
ahead of `Number Slow issue draw commands`. The jank is main-thread CPU work, not the renderer.

## Image pipeline

Covers go through one request builder that pins the decode size and names the memory cache key,
and the home grid and library grid prefetch the six cells past the focus and three behind it on
every focus move. The loader got a larger memory cache, an explicit disk cache, hardware bitmaps
and one shared short crossfade factory.

Scroll-only runs (see below) moved from p50 32-34ms to p50 12-21ms.

## Blur

`Modifier.blur` re-runs on every draw at composable size, so the full-screen game-art backdrop paid
a screen-sized blur per frame for as long as it was up, and the drawer paid one per frame of the
drag. The backdrop blur is now a Coil transformation, baked once and cached; the only live blur
left is the modal one, which is zero while scrolling. The drawer's animated radius is rounded to
whole dp so a drag re-blurs once per dp instead of once per frame.

Scroll-only runs went from 65.6% and 75.0% janky to 44.9% and 38.8%, p50 from 32-34ms to 12-21ms.
The mixed warm run went from 38-49% to 32.1%.

### Scroll-only mode

The warm run mixes the drawer and quick-menu blurs in with the scroll. `scripts/argosy-perf.sh
<label> scroll` runs the scroll alone, which is what the image and blur work is measured against.

## Per-frame allocation and recomposition

`boxArtFrame` built a `Paint`, a `BlurMaskFilter` and a `LinearGradient` inside its draw lambda, so
a focused card allocated them again on every frame of its focus spring and its shine sweep. They
are now built once per size and effect in a `drawWithCache`; only the shine's shader is rebuilt per
draw, because its position moves.

`GameCard` read the running-games composition local in its own body, so every running-games poll
recomposed every card in the grid. The read moved into the overlays that use it. The saturation
colour filter is remembered instead of rebuilt per recomposition.

Five scroll-only runs after this: 39.0-41.0% janky, p50 23-25ms, slow-UI-thread 57-60, against a
baseline of 65.6% and 75.0%, p50 32-34ms, slow-UI-thread 80-84.

## Refresh rate

The launcher never voted for a refresh rate. No `preferredRefreshRate` in the manifest, no
`setFrameRate` anywhere, so it inherited the display's default mode and ran at 60Hz on a panel that
does 120. Every number above was measured against a 16.7ms deadline.

`LauncherFrameRate` is a new setting (Interface, default High) that puts the display's fastest
reported mode into `preferredRefreshRate` on the launcher windows. It is a request, not a mode pin:
it fills the display's `appRequest` range, so the scheduler can still fall below it when nothing is
moving. It is reapplied on resume, because a stopped window comes back with the vote cleared.

Verified on the device: `mActiveModeId` moves to the 120Hz mode, `renderFrameRate` reads 120, the
window carries `preferredRefreshRate=120.00001`, and the app's own Display Info screen reports
120.0 Hz on both panels.

### What it costs

The app is CPU-bound and cannot fill an 8.3ms budget yet. Scroll-only runs at 120Hz are 44-52%
janky with p50 27-31ms, against 39-41% and p50 23-25ms at 60Hz. The slow-UI-thread count is
unchanged at 56-60, so the work per frame is the same; the deadline is simply half as long. The
jank percentage is therefore not comparable across the two rates, and the remaining work below is
what closes the gap.

### A note on `UserPreferences`

The frame rate is read off the display preferences rather than carried on `UserPreferences`. That
class is at the register limit for its generated default-argument constructor: at 245 parameters the
synthetic constructor needs 257 registers, past the 255 an `invoke-direct/range` can name, and the
compiler emits an empty register range that the verifier rejects. Adding one more field to it
crashes the app on launch with a `VerifyError` in `UserPreferencesRepository`.

## Baseline profile: tried, dropped

A curated `baseline-prof.txt` plus `androidx.profileinstaller` was added, measured, and removed.
Seven cold starts each way, timed to the first drawn frame:

| | samples (ms) | median |
|---|---|---|
| without | 4689, 4854, 4930, 4975, 5803, 6257, 6317 | 4975 |
| with | 4897, 5237, 5752, 5814, 5830, 5897, 6238 | 5814 |

Scroll-only was unchanged (54.1%/43.6% janky, p50 26-32ms, against 44-52% and p50 27-31ms without).
A hand-written profile is a guess at what is hot; this one cost about 17% on startup and bought
nothing, so it is not in the tree. A device-generated profile from a macrobenchmark run is the
thing to try next, not a longer hand-written list.

## Final state

Scroll-only and mixed warm runs at 120Hz after all of the above:

| mode | runs | janky | p50 | p90 | slow UI thread |
|------|------|-------|-----|-----|----------------|
| scroll | 3 | 48.0%, 73.4%, 52.7% | 21-34ms | 73-105ms | 58-82 |
| warm | 2 | 37.5%, 38.6% | 22-25ms | 81ms | 78-81 |

The warm run is the like-for-like comparison with the 38-49% baseline, and it now holds that at
double the refresh rate. The scroll run is worse than its own 60Hz figure because the deadline
halved while the work per frame did not.

The setting round-trips on the device: choosing Device default clears `preferredRefreshRate` from
the window, choosing High puts `preferredRefreshRate=120.00001` back.

## Why upstream never asked for a high rate

Short version: the hardware was 60Hz until about two months ago, and where a high-refresh panel did
exist the maintainer treated the rate as a device-performance concern rather than a launcher one.

What is in the tree:

- `DisplayRefreshController` exists, but it pins the *system* settings `min_refresh_rate` and
  `peak_refresh_rate` through a root shell. It is a whole-device pin, not a per-window vote, and
  nothing applies it to the launcher's own windows.
- It is only reachable from the quick panel's Performance page, and only when
  `DevicePerformance.controlsRefreshRate` is true. Exactly one backend sets that: the AYANEO Pocket
  FIT. The rooted Qualcomm backend sets it false.
- The wiki documents it that way: refresh rate is listed under Performance, next to fan control and
  performance modes, and only for the Pocket FIT, "Auto or a fixed rate".

Every other piece of 120Hz work in the project is in the emulator, not the launcher: black frame
insertion for 120Hz displays (v0.18.0), the Dolphin pacing fix that follows the settled frame rate
"instead of a transient 120hz report", and the audio-latency setting added for issue #639, where a
Retroid Pocket Nova user on a 120Hz panel reported crackle. That reporter noted that pinning the
display to 60Hz made it *worse*, which is the opposite of what a launcher-side rate vote would do.

The device timeline explains the rest. The Retroid Pocket Duo shipped in mid-October 2026 with two
120Hz AMOLED panels; the Duo Lite is 60Hz TFT. Before it, the Retroid line the README targets
(RP2+, RP3, RP4, RP5) was 60Hz — r/retroid answers "the retroid does not have any variable refresh
rate, it is 60hz regardless what you are playing". A launcher-wide rate vote had nothing to win on
the hardware the project was built for.

Smoothness work that did land went at content instead of rate: v3.1.0's "Smoother scrolling while
the library syncs or caches covers" is commit 27220ceb7, which makes the library wall draw only
covers it has loaded. v2.4.1 fixed "stutter when jumping by letter in large libraries". Both are
about not doing work, which is the right first move and is what the image and blur work here
continues.

The gap is that a 120Hz panel now ships on a device the README names, and the launcher still
inherits the display default. Retroid's own quick settings has a refresh-rate tile users are told
to set to 120Hz by hand; the launcher should not depend on that.
