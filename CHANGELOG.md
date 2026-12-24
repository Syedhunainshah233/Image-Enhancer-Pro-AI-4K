# Changelog

## 1.0.9
- New enhance engine: the app measures how blurry a photo is and picks the best way for it; the last step is
  now a real AI x4 to 4096 px (before: 2048 px stretched to 4096)
- Faster: clear photos skip the heavy model, small photos no longer need three heavy passes
- Clear photos stay natural: the photo's own fine detail is mixed back in
- Big faces are as sharp as the rest of the photo
- More reliable: less memory, a failed step no longer loses the photo, the face model is skipped when
  memory is too low (and after the app was closed by Android while it ran)
- New look: live before/after demo on home, photo scan with time left while enhancing, pinch / double-tap
  zoom in the before/after view, "Saved" state
- Fixed: cancelling and starting again quickly could mix up two runs

## 1.0.8
- New AdMob account (pub-7604050653942088): all ad unit IDs and the app ID replaced, old account removed
- Top-of-screen slot uses its own "banner top" unit when no native ad is available

## 1.0.7
- Resubmission for OPPO App Market after Android developer verification (ADV) was completed; no app changes

## 1.0.6
- Unlimited enhancing: daily limit and "watch 5 ads = 1 hour" removed
- Only 1 ad for every 5 enhances (rewarded, on the 5th, 10th, 15th …)
- Fewer ads: one native ad on home and loading, banner at the bottom, none on the result screen
- Save is always full 4K with no ad; no interstitials; app open ad only on launch

## 1.0.5
- Whole photo now looks HD, not only faces: auto levels, vibrance, clarity (local contrast) and sharpening
  on body, clothes and background after the AI upscale
- Restored faces get the same colours as the rest of the photo

## 1.0.4
- Unity Ads added through AdMob mediation (bidding) for banner, interstitial, rewarded and native
- Google Mobile Ads SDK updated to 25.5.0, Kotlin 2.3.0

## 1.0.3
- Enhance needs internet: "You're offline" screen with Refresh, and a red strip on the home screen

## 1.0.2
- Whole photo enhanced: body, clothes and background now get sharp (Real-ESRGAN x2plus), not only faces
- Upload and loading screens: banner + native ad on top, native ad + banner at the bottom
- App icon shows the full logo (no cut corners)

## 1.0.1
- Fixed faces: face points are ordered from the face itself, so faces come out sharp (no smear)
- Sideways photos: faces found at 90°/270° too
- Loading screen: "Do not close the app" warning, screen stays on, Stop asks first
- No app open ad on screen rotation or dark-mode switch

## 1.0.0
- Play Store build signed with the upload key (real ads)
- First version: one-tap AI enhance to 4K, before/after slider, save 4K/HD, share
- 5 free enhances per 24 h, 5 ads unlock 1 hour unlimited
