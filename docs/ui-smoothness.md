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
