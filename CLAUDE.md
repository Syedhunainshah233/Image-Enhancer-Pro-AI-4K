# Image Enhancer Pro – AI 4K

Android app by **SyedTechdevelopers** (Syed Muhammad Hunain, Karachi). One tap turns a blurry, old or
low-quality photo into a sharp 4K image. The AI runs **on the phone** (no server). Free, ad-supported.

- Repo: https://github.com/Syedhunainshah233/Image-Enhancer-Pro-AI-4K
- Package: `com.syedtechdevelopers.imageenhancerpro`
- Current version: **1.0.9** (versionCode 10) – bump both in `app/build.gradle.kts` for every Play upload
- Play Store name: `Image Enhancer Pro – AI 4K` · Category: Photography · Target audience: 18+
- Contact email (Play listing, privacy policy): syedhunainshah120@gmail.com
- Play Console + AdMob login: syedhunainshah778896543@gmail.com
- Website / privacy policy (GitHub Pages repo `Syedhunainshah233.github.io`):
  - https://syedhunainshah233.github.io/image-enhancer-pro/
  - https://syedhunainshah233.github.io/image-enhancer-pro/privacy.html
  - `app-ads.txt` at the site root (shared by all apps): `google.com, pub-7604050653942088, DIRECT, f08c47fec0942fa0` (+ Unity lines). Old account pub-8064134362670148 closed Dec 2026 – never use it.

## Features
- Home: pick photo (Android photo picker, no permission) → **Enhance** → progress screen → result with
  Before/After slider (pinch / double-tap / button zoom) → Save (always 4K, no ad) / Share.
- Home (empty) shows an animated before/after demo (`drawable-nodpi/demo_*.webp`, CC0 cat, real app output).
- **Unlimited enhancing, 1 ad per 5 enhances** (since 1.0.6, owner: "ads kam karo, easy to use"):
  `data/AdSchedule.kt` counts enhances; the 5th, 10th, 15th … start only after a **rewarded ad is watched
  to the end**, the others start straight away. If no ad is available it still enhances after max 8 s.
- **Internet required to enhance**: offline → red "No internet connection" strip on home + "You're offline"
  dialog with **Refresh** (`data/Net.kt`, live NetworkCallback, needs VALIDATED internet).
- The old 5-per-day limit and "watch 5 ads → 1 hour unlimited" (`Limits.kt`, Unlock/Save dialogs) were
  removed in 1.0.6.
- Loading screen: the photo with a scan line, % + progress bar + time left, "⚠️ Do not close the app" warning, screen kept on,
  Back/Cancel asks "Stop enhancing?" first.
- All UI text is English. Theme from the logo: dark night bg, neon pink/purple/blue, gold.

## AI pipeline (`ai/Enhancer.kt`, `ai/ImageMath.kt`, `ai/ImageIO.kt`)
Since 1.0.9 (see `ImageMath.plan`):
1. Photo decoded upright (EXIF), max 2048 px, flattened to opaque ARGB.
2. **ML Kit face detection** (bundled, offline) finds faces; tries 0°, then 90°/270° for sideways photos.
   Face points are ordered by **geometry** (`ImageMath.orderFacePoints`), not by ML Kit's left/right labels
   – using the labels made upside-down crops and a blurry smeared face (bug fixed in 1.0.1).
3. `ImageMath.detail` scores real sharpness (0.1 blurry … 0.35+ clear) and picks the way:
   - blurry or ≤512 px → **Real-ESRGAN x2plus** (strong) at 512 px (tiny photos: 2–3 passes)
   - soft (≥0.20) → strong at 704 px, 25 % of the photo's own detail mixed in at the end
   - clear (≥0.32, long side ≥900) → strong model skipped, 35 % own detail
   Shrinking a blurry photo to its true detail first is what makes the AI rebuild it; at 1024 px it did little.
4. **GFPGAN v1.4** per face at 512×512, soft mask. Faces ≥360 px in the 1024 px image are pasted before
   step 5 (so they become 4K too), smaller ones after it.
5. **realesr-general-x4v3** (small, fast) 1024 → true 4096 px in 256 px tiles; own detail, auto levels
   (lo ≤ 30, hi ≥ 215), vibrance 0.2 and clarity 0.22 are applied per tile (`finishRows`). Alone it is too weak
   on blurry photos (that is why 1.0.2 dropped it) – always after x2plus there.
- Failure handling: each step runs in `optional {}`; a failed step is skipped (`Enhancer.reduced` → toast),
  last resort is a plain 2K resize with the same colours. `FaceGuard` skips GFPGAN (≈1 GB RAM) when memory is
  low or the app was killed during it last time. ORT CPU arena is off (same speed, 1/3 less memory).
- Cost on 2 PC cores: x2plus ≈30 µs/px, x4v3 ≈11 µs/px (input px), GFPGAN ≈2 s/face. ORT's fast ARM NCHWc
  conv kernels are not in the prebuilt Android package (1.24: source build only) – check newer versions.
- Models (≈205 MB) ship in the **install-time asset pack** `:models` (not in git). They are built by
  `tools/export_models.py` from the official weights (Real-ESRGAN x2plus + general-x4v3 BSD-3, GFPGAN Apache-2.0); big weights are
  stored fp16 + Cast→fp32 (ORT folds it). In the APK they are stored uncompressed and memory-mapped.

## Ads (AdMob, all 6 formats) – `ads/Ads.kt`
Debug builds use Google test IDs; release builds use the real units below.

New AdMob account **pub-7604050653942088** since 1.0.8:

| Format | Real ad unit | Where |
|---|---|---|
| App ID | `ca-app-pub-7604050653942088~4356361485` | manifest |
| App open | `ca-app-pub-7604050653942088/9145653738` | launch only |
| Banner (bottom) | `ca-app-pub-7604050653942088/6790953130` | bottom of every screen (`AD_BANNER`) |
| Banner (top) | `ca-app-pub-7604050653942088/3043279813` | top slot fallback when no native fill (`AD_BANNER_TOP`) |
| Native | `ca-app-pub-7604050653942088/7315540628` | one on home (top), one on loading (top); none on result |
| Rewarded | `ca-app-pub-7604050653942088/5343983406` | every 5th Enhance (must finish) |
| Rewarded interstitial | `ca-app-pub-7604050653942088/2254785631` (2nd unit `/3711850888` unused) | not used (code kept in Ads.kt) |
| Interstitial | `ca-app-pub-7604050653942088/5477871465` | not used (code kept in Ads.kt) |

**Unity Ads mediation** (since 1.0.4): `unity-ads` SDK + `com.google.ads.mediation:unity` adapter, bidding.
Unity project "Image Enhancer Pro – AI 4K", Android Game ID `800459581`, Org core ID `18968557644569`.
Placements: `BP_Banner_Android`, `BP_Interstitial_Android`, `BP_Rewarded_Android` (mediation groups must be re-created in the NEW AdMob account). Unity needs an Activity context to load banner/interstitial/native – `Ads.adContext()` handles it.
App open + rewarded interstitial stay AdMob-only. Unity Stats API key: in the dashboard only, never in git.
(The TubeRank SEO app has its own Unity Game ID `800456879` – don't mix them.)

1.0.6: owner asked for fewer ads after 0-star reviews (before: "4 ads per screen", ad on every enhance). UMP consent form is included (privacy options in the Info dialog).
After the app is live: AdMob → App settings → link Play Store app → app-ads.txt "Check for updates".

## Build & release (GitHub Actions, `.github/workflows/build.yml`)
Every push to `main` runs 3 jobs (`dev` runs only screenshots + device-test, no public release – test there first):
- **build**: makes the AI models (cached by hash of `tools/export_models.py`), builds the AAB, makes a
  universal APK with bundletool, checks 16 KB native alignment, and publishes the
  [latest release](https://github.com/Syedhunainshah233/Image-Enhancer-Pro-AI-4K/releases/tag/latest):
  `ImageEnhancerPro.apk` (install on phone) + `ImageEnhancerPro-playstore.aab` (Play Console).
  With secrets `IEP_KEYSTORE_BASE64` + `IEP_KEYSTORE_PASSWORD` set (they are), it is the real-ads release
  build signed with the upload key (alias `imageenhancer`). Keep the key files safe; never commit them.
- **screenshots**: Robolectric/Roborazzi UI screenshots + unit tests → branch `screenshots`.
- **device-test**: Android 14 emulator runs `DeviceTests` with the real models (enhance, faces normal/
  mirrored/sideways using a NASA public-domain portrait, gallery save, app screens with test ads) → branch
  `device-test` (STATUS.txt, timings, crash log, output images).
- Target/compile SDK 36, minSdk 26, R8 on (mapping inside AAB), native symbol table, ORT 1.22, ML Kit 16.1.7,
  play-services-ads 25.5, unity-ads 4.21. Maven is not reachable from the Claude sandbox – build in CI.

## Play Console status (Nov 2026)
- App created, store listing done (texts in chat history; graphics in `store/`), content rating, data safety
  (Approximate location, App interactions, Crash logs, Diagnostics, Device IDs – photos NOT collected),
  ads = yes, no login, no financial/health features, AI asset label on screenshots/feature graphic.
- Next: Closed testing track with the "TubeRank testers" email list (12+ testers, 14 days), Pakistan,
  then apply for Production. Then link app in AdMob.

## OPPO App Market
- App ID 38225519, Adv Status Verified (upload key SHA-256 07:B6:75:…:F4:E1 added in Play Console, 3 Dec 2026).
- 1.0.6 submitted 3 Dec → "Review Failed" in all countries with no reason given (testing "Passed"; ADV was
  still "In review" at that time). 1.0.7 = same app, resubmitted via "Upgrade New Version".
- Upload guide: project doc `claude/ImageEnhancerPro-OPPO-upload-guide.txt`. Upload the release APK, not the AAB.

## Store assets (`store/`)
- `play_icon_512.png` (512×512, padded so Play's mask doesn't cut it), `feature_graphic_1024x500.png`
- `screenshots/01_face … 06_private.png` (1080×1920) made by `store/make_screenshots.py`; before/after are real
  outputs of this pipeline. Girl photo: Pexels (krivitskiy-17361283, free Pexels licence); cat/coffee: CC0
  scikit-image samples.
- `website/image-enhancer-pro/` = copy of the GitHub Pages app page + privacy policy.

## Layout
```
app/src/main/java/com/syedtechdevelopers/imageenhancerpro/
  MainActivity.kt      App(): screens, dialogs, ad flows, picker, save/share, back handling
  AppViewModel.kt      state, startEnhance(), save(), limits + net
  ai/                  Enhancer (ORT + ML Kit), FaceGuard (memory), ImageMath (pure, unit-tested), ImageIO (decode/save/share)
  ads/Ads.kt           AdMob + UMP, BannerAd, NativeAdCard, gateRewarded()
  data/                AdSchedule (1 ad per 5 enhances), Net (online check)
  ui/                  Theme, HomeScreen, WorkScreens (loading, result, BeforeAfter), Dialogs
app/src/test/          ImageMathTest, ScreenshotTests (Robolectric)
app/src/androidTest/   DeviceTests (emulator, real models) + face.jpg
models/                install-time asset pack (onnx files added by CI)
tools/                 export_models.py, run_device_tests.sh
store/                 Play Store graphics, screenshot generator, website copy
```

## Rules for changes
- Bump `versionCode` + `versionName` and add a CHANGELOG entry for every Play upload.
- Never change the package name or the upload key.
- Keep all user-facing text in English.
- Photos must never leave the phone (privacy policy + data safety depend on it).
- After changes, check the `device-test` branch STATUS.txt and the `screenshots` branch before telling the
  owner it works.
