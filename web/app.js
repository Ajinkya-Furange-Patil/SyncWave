(function () {
  "use strict";

  var REPO = "Ajinkya-Furange-Patil/TaalMesh";
  var API_LATEST = "https://api.github.com/repos/" + REPO + "/releases/latest";
  var RELEASES_FALLBACK_URL = "https://github.com/" + REPO + "/releases/latest";
  var CACHE_KEY = "syncwave_latest_release_v1";

  var ABI_ORDER = [
    { key: "arm64-v8a", title: "ARM64 (arm64-v8a)", desc: "Best for modern 64-bit Android phones (~4 MB)" },
    { key: "universal", title: "Universal APK", desc: "Works on any Android phone (ARM64 + ARM32 + x86_64)" },
    { key: "armeabi-v7a", title: "ARM32 (armeabi-v7a)", desc: "For older 32-bit Android phones" },
    { key: "x86_64", title: "x86_64", desc: "For Android emulators & Chromebooks" }
  ];

  function detectPreferredAbi() {
    var ua = (navigator.userAgent || "").toLowerCase();
    if (ua.indexOf("x86_64") !== -1 || ua.indexOf("amd64") !== -1) return "x86_64";
    if (ua.indexOf("aarch64") !== -1 || ua.indexOf("arm64") !== -1 || ua.indexOf("armv8") !== -1) return "arm64-v8a";
    if (ua.indexOf("armeabi") !== -1 || ua.indexOf("armv7") !== -1) return "armeabi-v7a";
    if (ua.indexOf("android") !== -1) return "arm64-v8a";
    return "universal";
  }

  function formatBytes(bytes) {
    if (!bytes || bytes <= 0) return "APK";
    return (bytes / (1024 * 1024)).toFixed(2) + " MB";
  }

  function cleanDigest(asset) {
    if (asset && typeof asset.digest === "string" && asset.digest.indexOf("sha256:") === 0) {
      return asset.digest.slice(7);
    }
    return "";
  }

  function findAbiMeta(assetName) {
    var lower = (assetName || "").toLowerCase();
    for (var i = 0; i < ABI_ORDER.length; i++) {
      if (lower.indexOf(ABI_ORDER[i].key) !== -1) return ABI_ORDER[i];
    }
    return { key: "other", title: assetName, desc: "Signed Android APK" };
  }

  function renderQrPlaceholder(url) {
    var box = document.getElementById("qrTarget");
    if (!box) return;
    var encoded = encodeURIComponent(url || window.location.href || RELEASES_FALLBACK_URL);
    var img = document.createElement("img");
    img.alt = "QR code for TaalMesh download page";
    img.width = 154;
    img.height = 154;
    img.loading = "lazy";
    // Uses reliable SVG QR endpoint when online; falls back to clean link badge if offline
    img.src = "https://api.qrserver.com/v1/create-qr-code/?size=160x160&format=svg&color=1F1F1F&bgcolor=FFFFFF&data=" + encoded;
    img.onerror = function () {
      box.innerHTML = '<div style="font-size:12px;color:#6B6660;padding:8px">QR preview requires network.<br><a href="' +
        (url || RELEASES_FALLBACK_URL) + '" style="color:#D94836;font-weight:700">Open Releases</a></div>';
    };
    box.innerHTML = "";
    box.appendChild(img);
  }

  function formatReleaseNotesHtml(raw) {
    var escaped = String(raw || "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
    return escaped
      .replace(/\*\*([^*\n]+)\*\*/g, "<strong>$1</strong>")
      .replace(/__([^_\n]+)__/g, "<strong>$1</strong>")
      .replace(/`([^`\n]+)`/g, "<code>$1</code>")
      .replace(/(https?:\/\/[^\s<]+)/g, '<a href="$1" target="_blank" rel="noopener">$1</a>');
  }

  function renderRelease(release, shaMap, fromCache) {
    var tag = release.tag_name || "Latest";
    var releaseUrl = release.html_url || RELEASES_FALLBACK_URL;
    var published = release.published_at ? new Date(release.published_at).toLocaleDateString(undefined, {
      year: "numeric", month: "short", day: "numeric"
    }) : "GitHub Release";

    document.getElementById("versionBadge").textContent = "Latest Release • " + tag;
    document.getElementById("dateBadge").textContent = published;
    document.getElementById("notesVersion").textContent = tag;
    document.getElementById("releasesPageLink").href = releaseUrl;
    document.getElementById("tagLink").href = releaseUrl;
    var rawNotes = (release.body && release.body.trim()) || ("Signed APK builds published cleanly for TaalMesh " + tag + ".");
    document.getElementById("releaseNotes").innerHTML = formatReleaseNotesHtml(rawNotes);

    var assets = Array.isArray(release.assets) ? release.assets : [];
    var apks = assets.filter(function (a) {
      return a && a.name && /\.apk$/i.test(a.name);
    });

    var preferred = detectPreferredAbi();
    var recommendedAsset = apks.find(function (a) { return findAbiMeta(a.name).key === preferred; })
      || apks.find(function (a) { return findAbiMeta(a.name).key === "universal"; })
      || apks[0];

    var primaryBtn = document.getElementById("primaryDownloadBtn");
    var hintEl = document.getElementById("deviceHint");
    if (recommendedAsset) {
      primaryBtn.href = recommendedAsset.browser_download_url;
      primaryBtn.textContent = "Download " + tag + " (" + formatBytes(recommendedAsset.size) + ")";
      hintEl.textContent = "Recommended for this browser/device: " + recommendedAsset.name;
      renderQrPlaceholder(window.location.href.indexOf("http") === 0 ? window.location.href : releaseUrl);
    } else {
      primaryBtn.href = releaseUrl;
      primaryBtn.textContent = "Download " + tag + " on GitHub";
      hintEl.textContent = "Open GitHub Releases to choose your APK.";
      renderQrPlaceholder(releaseUrl);
    }

    // Order APK cards cleanly
    apks.sort(function (a, b) {
      var ia = ABI_ORDER.findIndex(function (x) { return x.key === findAbiMeta(a.name).key; });
      var ib = ABI_ORDER.findIndex(function (x) { return x.key === findAbiMeta(b.name).key; });
      return (ia === -1 ? 99 : ia) - (ib === -1 ? 99 : ib);
    });

    var grid = document.getElementById("apkGrid");
    grid.innerHTML = "";
    if (!apks.length) {
      grid.innerHTML = '<article class="card"><h3>No APK assets attached yet</h3><p>Check <a href="' + releaseUrl + '">GitHub Releases</a>.</p></article>';
    } else {
      apks.forEach(function (asset) {
        var meta = findAbiMeta(asset.name);
        var isRec = recommendedAsset && asset.name === recommendedAsset.name;
        var sha = (shaMap && shaMap[asset.name]) || cleanDigest(asset);

        var card = document.createElement("article");
        card.className = "apk-card" + (isRec ? " recommended" : "");

        var top = document.createElement("div");
        var badge = document.createElement("span");
        badge.className = "apk-tag";
        badge.textContent = isRec ? "Recommended • " + formatBytes(asset.size) : formatBytes(asset.size);
        var title = document.createElement("h3");
        title.className = "apk-title";
        title.textContent = meta.title;
        var desc = document.createElement("p");
        desc.className = "apk-meta";
        desc.textContent = meta.desc + " (" + asset.name + ")";
        top.appendChild(badge);
        top.appendChild(title);
        top.appendChild(desc);

        var bottom = document.createElement("div");
        if (sha) {
          var shaBox = document.createElement("div");
          shaBox.className = "sha-box";
          shaBox.innerHTML = "<strong>SHA-256:</strong> " + sha.slice(0, 20) + "…";
          var act = document.createElement("div");
          act.className = "sha-actions";
          var copyBtn = document.createElement("button");
          copyBtn.type = "button";
          copyBtn.className = "btn-link";
          copyBtn.textContent = "Copy SHA-256";
          copyBtn.onclick = function () {
            if (navigator.clipboard) navigator.clipboard.writeText(sha);
            copyBtn.textContent = "Copied!";
            setTimeout(function () { copyBtn.textContent = "Copy SHA-256"; }, 1600);
          };
          act.appendChild(copyBtn);
          shaBox.appendChild(act);
          bottom.appendChild(shaBox);
        }

        var dl = document.createElement("a");
        dl.className = "btn " + (isRec ? "btn-primary" : "btn-secondary");
        dl.style.width = "100%";
        dl.style.marginTop = "10px";
        dl.href = asset.browser_download_url;
        dl.textContent = "Download APK";
        bottom.appendChild(dl);

        card.appendChild(top);
        card.appendChild(bottom);
        grid.appendChild(card);
      });
    }

    var shaAsset = assets.find(function (a) { return a && a.name === "SHA256SUMS.txt"; });
    if (shaAsset) {
      document.getElementById("checksumNote").innerHTML =
        'Verified via <a href="' + shaAsset.browser_download_url + '" class="btn-link" style="padding:0">SHA256SUMS.txt</a> from GitHub Releases';
    }

    document.getElementById("syncStatus").textContent = fromCache
      ? "Loaded cached release snapshot • Tap Refresh to check GitHub"
      : "Live synced with GitHub Releases (" + tag + ")";
  }

  function loadLatestRelease(forceNetwork) {
    var statusEl = document.getElementById("syncStatus");
    statusEl.textContent = "Checking GitHub Releases…";

    if (!forceNetwork) {
      try {
        var cachedRaw = localStorage.getItem(CACHE_KEY);
        if (cachedRaw) {
          var parsed = JSON.parse(cachedRaw);
          if (parsed && parsed.release && Date.now() - parsed.savedAt < 5 * 60 * 1000) {
            renderRelease(parsed.release, parsed.shaMap || {}, true);
          }
        }
      } catch (_e) {}
    }

    fetch(API_LATEST, {
      headers: { "Accept": "application/vnd.github+json" },
      cache: "no-store"
    }).then(function (resp) {
      if (!resp.ok) throw new Error("GitHub API status " + resp.status);
      return resp.json();
    }).then(function (release) {
      var assets = Array.isArray(release.assets) ? release.assets : [];
      var shaMap = {};
      assets.forEach(function (a) {
        var d = cleanDigest(a);
        if (d) shaMap[a.name] = d;
      });
      try {
        localStorage.setItem(CACHE_KEY, JSON.stringify({
          savedAt: Date.now(),
          release: release,
          shaMap: shaMap
        }));
      } catch (_e) {}
      renderRelease(release, shaMap, false);
    }).catch(function () {
      var hadCache = false;
      try {
        var cached = JSON.parse(localStorage.getItem(CACHE_KEY) || "null");
        if (cached && cached.release) {
          renderRelease(cached.release, cached.shaMap || {}, true);
          hadCache = true;
        }
      } catch (_e) {}
      if (!hadCache) {
        document.getElementById("versionBadge").textContent = "Latest Release";
        document.getElementById("releaseNotes").textContent =
          "Could not reach GitHub API from this network. Tap 'View on GitHub Releases' above to download the latest signed APK directly.";
        document.getElementById("apkGrid").innerHTML =
          '<article class="card"><h3>Open GitHub Releases</h3><p>Direct link: <a href="' + RELEASES_FALLBACK_URL +
          '">' + RELEASES_FALLBACK_URL + "</a></p></article>";
        renderQrPlaceholder(RELEASES_FALLBACK_URL);
        statusEl.textContent = "Offline or GitHub rate-limit reached — using direct release link.";
      }
    });
  }

  function setupReferralBanner() {
    var banner = document.getElementById("referralBanner");
    if (!banner || typeof URLSearchParams === "undefined") return;
    var params = new URLSearchParams(window.location.search || "");
    var refId = (params.get("ref") || "").trim();
    var refName = (params.get("rname") || "").trim();
    var refTok = (params.get("rtok") || "").trim();
    var code = (params.get("code") || "").trim();
    var host = (params.get("host") || "").trim();
    if (!refId && !code) return;

    var inviter = refName ? (refName + (refId ? " (" + refId + ")" : "")) : (refId || "a friend");
    var deep = "syncwave://join?code=" + encodeURIComponent(code || "0000") +
      (host ? "&host=" + encodeURIComponent(host) + "&port=45455" : "") +
      "&ref=qr_invite" +
      (refId ? "&ref_id=" + encodeURIComponent(refId) : "") +
      (refName ? "&ref_name=" + encodeURIComponent(refName) : "") +
      (refTok ? "&ref_tok=" + encodeURIComponent(refTok) : "");

    banner.innerHTML = "";
    var msg = document.createElement("div");
    msg.innerHTML = "<strong>🎁 Invited by " + inviter.replace(/[<>&"]/g, "") +
      "</strong> • Install the APK above, then tap below to join" +
      (code ? (" Room <code>" + code.replace(/[^0-9]/g, "") + "</code>") : "") +
      " and earn <strong>+10 referral points</strong> each!";
    banner.appendChild(msg);

    if (/^[0-9]{4}$/.test(code)) {
      var claimBtn = document.createElement("a");
      claimBtn.className = "ref-claim-btn";
      claimBtn.href = deep;
      claimBtn.textContent = "Downloaded? Open TaalMesh & Claim +10 Pts";
      banner.appendChild(claimBtn);
    }
    banner.style.display = "block";
  }

  document.addEventListener("DOMContentLoaded", function () {
    setupReferralBanner();
    var refreshBtn = document.getElementById("refreshBtn");
    if (refreshBtn) {
      refreshBtn.addEventListener("click", function () { loadLatestRelease(true); });
    }
    loadLatestRelease(false);
  });
})();
