# SyncWave Download Website (`web/`)

Standalone static frontend dedicated to distributing the latest signed **SyncWave** Android APKs synced directly from [GitHub Releases](https://github.com/Ajinkya-Furange-Patil/SyncWave/releases/latest).

## How It Stays Always Up to Date
- Queries `https://api.github.com/repos/Ajinkya-Furange-Patil/SyncWave/releases/latest` at page load (`cache: "no-store"`).
- Automatically updates the version badge, release notes, APK split download cards (`arm64-v8a`, `universal`, `armeabi-v7a`, `x86_64`), and SHA-256 verification sums whenever a new release tag (`vX.Y.Z`) is published on GitHub.
- Detects Android visitor architecture hints cleanly and caches the most recent release payload in `localStorage` for offline/rate-limit resilience.

## Hosting Anywhere (Zero Build Step)
Upload the contents of `web/` directly to any static host:
- **GitHub Pages:** Publish the `web/` folder or copy to `docs/` / `gh-pages`.
- **Netlify / Vercel / Cloudflare Pages:** Set publish / output directory to `web` with zero build command.
- **Local Preview:** Open `web/index.html` or run `python3 -m http.server 8080` inside `web/`.
