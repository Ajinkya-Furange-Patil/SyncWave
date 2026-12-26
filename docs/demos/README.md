# SyncWave Demo Capture Guide (`docs/demos/`)

Record a clean **20–30 second side-by-side hardware demo** and generate the README animated GIF from a tabletop capture:

## Shot List (20–30s)
1. **0–6s:** Host phone creates a room (`Create Room`) showing the QR code; Member phone scans QR and immediately displays **Connected** in the Room tab.
2. **6–16s:** Start a crisp beat/percussion track (`Play Song` or `Play Any App Sound`); place phones side by side so synchronized audio & live soundwaves are clearly visible.
3. **16–24s:** Member taps **Take Turn Playing**, Host taps **Allow**, Member switches track cleanly (`DJ_TOKEN` handoff in action).
4. **24–30s:** Open **Profile -> Sync Speed Check** showing live `<= 20 ms` RTT & `0%` packet loss.

## Converting MP4 to Compact README GIF
```bash
ffmpeg -i syncwave_demo.mp4 -vf "fps=12,scale=720:-1:flags=lanczos,split[s0][s1];[s0]palettegen[p];[s1][p]paletteuse" -loop 0 docs/demos/syncwave_demo.gif
```
