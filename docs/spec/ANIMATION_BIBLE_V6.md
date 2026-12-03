# BxB Animation Bible v6: CRED-style motion, vault experience, PIN + fingerprint login

It extends `BXB_MASTER_SPEC.md` and `BXB_RULES.md`. Where it conflicts, this file wins for motion, buttons, logo and login.

## 0. Decisions you should know before building

| Question | Decision | Why |
|---|---|---|
| Rebuild in Flutter (ChatGPT's plan)? | **No. Stay on the native Kotlin + Jetpack Compose app.** | You already have crypto, vault, scanner, tests and a working app. A Flutter rewrite throws that away and re-adds risk. Every animation in this file is possible in Compose. |
| Dark gold / glass theme (ChatGPT's plan)? | **No. Keep Archival Paper (STILL).** | You approved it, and it is what makes BxB different from every other dark "luxury vault". |
| Crypto "portfolio via a trusted provider", `cached_network_image` | **Not allowed.** | They need the internet. BxB has no internet permission. Crypto stays a seed-phrase and address vault. |
| Separate fingerprint registered only inside BxB | **Not possible on Android or iOS.** | Only the phone's OS reads and stores fingerprints. An app only gets success or failure. See section 5 for the closest real thing, which is what banking apps use. |
| Login = only 6-digit PIN and fingerprint | **Yes** (section 5). The old "vault password at login" goes away. | You asked for exactly two things. A 6-digit PIN is weaker than a passphrase, so it is hardened with a hardware-bound secret. |
| Springs and CRED-style physics | **Yes, but critically damped (no visible bounce).** | Physical feel without the toy look. STILL's rule is "locks and settles". |

Scope guard for the agent: Kotlin + Compose, Archival Paper, no network code, no Lottie or Rive files unless the owner supplies them.

---

## 1. What CRED's card animations are called

| Name | What it is | How to build it in Compose | Where BxB uses it |
|---|---|---|---|
| **Card stack / deck (wallet stack)** | Cards overlap with small offsets and scale steps | custom layout, `graphicsLayer` per card | Cards pile on Home and in Cards |
| **Card fan-out / deal** | Stack spreads out card by card | staggered `Animatable` per card | Tap the pile, cards deal out |
| **3D coverflow carousel** | Horizontal pager, side cards scaled and rotated | `HorizontalPager` + `graphicsLayer { rotationY, scale }` | Browsing cards, IDs, tickets |
| **Shared-element / container transform** | A card grows into its detail page | `SharedTransitionLayout`, `sharedElement`, `sharedBounds` | Card to detail, tile to section |
| **3D flip** | Card turns on its vertical axis | `rotationY` 0 to 180, swap faces at 90, `cameraDistance` | CVV side, ID back |
| **NeoPOP-style "plunk" buttons** | Thick plate that physically sinks when pressed | own `Modifier.plunk()` (section 3) | Every button |
| **Spring physics** | Motion follows gesture velocity, settles smoothly | `Animatable` + `spring(dampingRatio = 1f)` | Dragging, releasing, snapping |
| **Staggered cascade** | Items enter one after another | `delay = index * 40..55 ms` | Home tiles, lists |
| **Parallax and tilt** | Layers or light shift with the phone's tilt | rotation-vector sensor, small offsets | Card emboss light only |
| **Number ticker (odometer)** | Digits roll to a new value | per-digit `AnimatedContent` with vertical slide | Counts, storage, countdowns |
| **Shape morph** | One shape smoothly becomes another | `androidx.graphics:graphics-shapes` `Morph` | Scan-to-card morph, pager dots to bar |
| **Haptic choreography** | A distinct vibration for each moment | `VibrationEffect.Composition` primitives | Every commit moment |
| **Shimmer / skeleton** | Placeholder while loading | STILL version: flat opacity pulse (no gradient shine) | Loading lists and thumbnails |
| **Hold-to-confirm** | Press and hold fills a bar to confirm | pointer input + progress `Animatable` | Delete, erase |

Note: this describes CRED's public design language from general knowledge. Do not copy their assets or exact layouts. BxB's versions are built from scratch in the STILL theme.

---

## 2. Animation catalogue (exact specs)

Global rules: easing `EaseStill = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)`; springs use `dampingRatio = 1.0f`, `stiffness = 380f` unless stated; every animation is interruptible; max 3 simultaneous motions; draw-only animations read their `Animatable` inside `graphicsLayer {}` or `drawBehind {}` (no recomposition per frame); reduce-motion (Settings.Global ANIMATOR_DURATION_SCALE = 0 or the app's own toggle) replaces everything with 160 ms cross-fades; no blur, no glow, no gradients.

### AN-01 Logo "Stamp-Forge" (about 1.6 s, plays inside the opening seal and on the login screen)
1. 0 to 250 ms: a 104 dp paper plate (radius 22 dp, 1 px hairline) fades in; its 3 dp bottom edge is hidden.
2. 250 to 700 ms: the first "B" draws on. Take the glyph outline from the bundled Plus Jakarta Sans ExtraBold (`android.graphics.Paint.getTextPath` then `asComposePath()`), then trim it 0 to 1 with `PathMeasure.getSegment`. Ink color #16171A.
3. 450 to 900 ms: the "×" draws as two crossing strokes, one after the other, then the second "B" draws.
4. 900 to 1200 ms: the plate is stamped: it moves down 2 dp, the 3 dp bottom edge grows from 0 to 3 dp, one ink ring (stroke, radius 0.6 to 1.0, alpha 0.25 to 0) ripples out, a THUD haptic fires.
5. 1200 to 1500 ms: the terracotta dot at the top right scales 0 to 1.
6. Final state equals the static logo (provide `BxBLogoStatic` for the app icon, reduce-motion and previews).
Replaces the "particles and light sweep" idea, which breaks the no-glow rule.

### AN-02 Opening Seal ceremony (first launch 3.5 s max, later cold starts 0.8 s, skippable after 400 ms)
Data-free, drawn with Canvas. Ten ink-line objects (card, ID, ticket, report, vehicle plate, work badge, key grid, file, film frame, note) drop in at 60 ms stagger (24 dp up to rest, 280 ms each, EaseStill). A terracotta circular stamp presses on each (scale 1.35 to 1.0 in 120 ms plus a hairline ring) with a TICK haptic at 70 ms stagger. The objects slide to the center and shrink into a box outline (350 ms). The lid plate closes with a 3 dp edge and a THUD. AN-01 plays on the lid. Crossfade 260 ms into the login screen. The ceremony never blocks login: tapping skips it.

### AN-03 Unseal (vault opening after login; 1.1 s full, 450 ms when re-unlocking after auto-lock)
The mirror of AN-02. 0 to 200 ms: the terracotta wax disc cracks along a hairline and splits in two halves (each moves 6 dp out and fades). 200 to 500 ms: the lid plate lifts 12 dp and fades. 350 to 1000 ms: the ten section folders rise from the box position into their Home grid slots with a 40 ms stagger, as a shared-bounds transform (the box becomes the grid). Haptic: soft RISE at start, TICK per 3 folders. Only the first folder row animates fully; the rest fade in to protect frame time.

### AN-04 PIN pad
Each key is a plunk button (section 3). Pressing a digit fills the next dot with a 120 ms scale 0.6 to 1.0 (critically damped) and a TICK. Wrong PIN: the dot row shifts 4 dp left and right once (280 ms), dots turn crimson, double-pulse haptic. Correct PIN: dots turn sage (80 ms), then AN-03 starts. Lockout shows a thin terracotta countdown line.

### AN-05 Wallet (Cards)
State machine: `Pile` (4 cards visible, 10 dp vertical offset, 2% scale step) to `Deal` (tap the pile; each card moves to its pager slot, 55 ms stagger capped at 900 ms total, 380 ms EaseStill per card, one TICK per card up to 6) to `Pager` (28 dp peek, side cards scale 0.94) to `Focus` (tap a card: scales to full width, others fade to 0.35 and shift down) to `Detail` (shared element, 380 ms) and back by `Gather` (reverse of Deal). Long-press a card to reorder (it lifts with the plunk shadow, neighbors shift with springs).

### AN-06 Carousel tilt
`rotationY = offset * -10f` (offset is the signed page distance, clamp to -1..1), `scale = lerp(1f, 0.94f, abs(offset))`, `cameraDistance = 12f * density`. Snap with a spring. A SEGMENT_TICK haptic when a page settles.

### AN-07 Section open
A Home tile opens its section with a shared-bounds transform (tile to page, 380 ms). The title slides 8 dp, the subsection chips cascade in at 40 ms stagger, items cascade at 40 ms (first 6 only).

### AN-08 Item open (per type, see section 6)
Shared element from the list card to the detail layout (380 ms). Back gesture reverses in 240 ms (the only motion faster on exit).

### AN-09 Hold-to-reveal
Fresh fingerprint check first (for Tier 2). Then, while the finger is held, digits resolve from dark engraved bars to ink with a 45 ms stagger per group. Lifting the finger re-engraves in 120 ms and zeroes the buffer. Never auto-hide by timer alone; hide also on stop or lock.

### AN-10 Hold-to-delete
Press and hold fills a crimson bar left to right over 850 ms (linear). TICK at 50 percent, double pulse on completion. Releasing early retracts the bar in 240 ms.

### AN-11 Scan
The quadrilateral snaps to the document corners with a spring (150 ms). A single thin ink scan line (1 dp, no glow) sweeps once over the page (500 ms) at capture. The captured page flies along an arc to the thumbnail stack (320 ms) with a TICK. On save the terracotta SEALED stamp presses onto the page (120 ms) with a THUD. Scan-to-card morph (the page becomes a replica card) is at most 700 ms using `Morph`.

### AN-12 Number ticker
Counts and storage use per-digit vertical slides (180 ms, EaseStill). Countdowns tick without bounce.

### AN-13 Loading
Flat opacity pulse 0.6 to 1.0 over 900 ms on skeleton blocks (no gradient shimmer). Skeletons only if loading takes more than 150 ms.

### AN-14 Pager indicator
Dots morph into a 24 dp bar for the active page (200 ms).

### AN-15 Toast with burn bar
Slides up 16 dp (240 ms). A 3 dp terracotta line shrinks over 15 s for the clipboard wipe. Tapping CLEAR wipes immediately.

### AN-16 Privacy shutter
Drops from the top in 340 ms with a THUD, covers everything, and the screen content is not in the recents thumbnail.

### AN-17 Transfer
The QR draws in cell by cell in scan order (400 ms). A thin terracotta ring shows progress. On the receiving phone, items appear in a list with sage checks as they arrive.

### AN-18 Haptic choreography
| Moment | Effect | Fallback |
|---|---|---|
| Key press, small tick | PRIMITIVE_TICK 0.5 | `HapticFeedbackType.TextHandleMove` or `View.CLOCK_TICK` |
| Commit (save, seal) | PRIMITIVE_THUD 0.8 | `HapticFeedbackType.LongPress` |
| Success | PRIMITIVE_CLICK, then CLICK at 60 ms | `CONFIRM` (API 30) |
| Error, wrong PIN | two PRIMITIVE_TICK at 70 ms | `REJECT` (API 30) |
| Page settle | PRIMITIVE_LOW_TICK | `SEGMENT_TICK` |
Check `Vibrator.areAllPrimitivesSupported(...)` first. `VIBRATE` is a normal permission and is allowed in the offline check. Respect the system haptic setting.

### AN-19 Sound (off by default)
Two sounds at most, each under 20 KB and generated at build time or recorded by the owner: a low THUD and a soft click. No UI beeps.

---

## 3. Buttons: "plunk" (NeoPOP-inspired, own implementation)

- Geometry: face (radius 10 dp, height 52 dp) + 3 dp solid bottom edge + 1 px hairline. Primary: terracotta face (#B86B35), white text, edge #6E3A15. Ink variant: #16171A face. Secondary: raised paper face, edge #CCC6B9. Destructive: crimson soft face, edge #8C2424.
- Press (70 ms): face moves down 2 dp, bottom edge shrinks 3 dp to 1 dp, TICK. Release (220 ms): back to rest, EaseStill. No ripple.
- Disabled: linen face, no edge, no haptic. Minimum touch size 48 dp. Semantics role Button.
- Skeleton:
```kotlin
fun Modifier.plunk(enabled: Boolean = true, onClick: () -> Unit) = composed {
    val sink = remember { Animatable(0f) }          // 0 = rest, 1 = pressed
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    this.graphicsLayer { translationY = sink.value * 2.dp.toPx() }
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            detectTapGestures(
                onPress = {
                    scope.launch { sink.animateTo(1f, tween(70, easing = EaseStill)) }
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    tryAwaitRelease()
                    scope.launch { sink.animateTo(0f, tween(220, easing = EaseStill)) }
                },
                onTap = { onClick() }
            )
        }
        .semantics { role = Role.Button }
}
```
The edge height is drawn from `sink.value` in `drawBehind` (3 dp minus 2 dp times sink).

---

## 4. Card flip, carousel and shared element snippets

```kotlin
@Composable
fun FlipCard(flipped: Boolean, front: @Composable () -> Unit, back: @Composable () -> Unit) {
    val rot by animateFloatAsState(if (flipped) 180f else 0f, tween(480, easing = EaseStill), label = "flip")
    val density = LocalDensity.current.density
    Box(Modifier.graphicsLayer { rotationY = rot; cameraDistance = 12f * density }) {
        if (rot <= 90f) front()
        else Box(Modifier.graphicsLayer { rotationY = 180f }) { back() }   // un-mirror the back face
    }
}

// Carousel page transform (inside HorizontalPager content)
val offset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
Modifier.graphicsLayer {
    val a = offset.absoluteValue.coerceIn(0f, 1f)
    scaleX = lerp(1f, 0.94f, a); scaleY = scaleX
    rotationY = offset.coerceIn(-1f, 1f) * -10f      // tune the sign visually
    cameraDistance = 12f * density
}

// Shared element: list card to detail
SharedTransitionLayout {
    AnimatedContent(selectedId, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(160)) }) { id ->
        if (id == null) Wallet(onSelect = { selectedId = it }, this@SharedTransitionLayout, this@AnimatedContent)
        else Detail(id, this@SharedTransitionLayout, this@AnimatedContent)
    }
}
// on the card in both places:
with(sharedTransitionScope) {
    Modifier.sharedElement(rememberSharedContentState("card-$id"), animatedVisibilityScope,
        boundsTransform = { _, _ -> tween(380, easing = EaseStill) })
}
```
Real card proportions: ISO ID-1 is 85.6 x 53.98 mm with a 3.18 mm corner radius. At 342 dp width the face is 215.6 dp high with a 12.7 dp corner radius.

---

## 5. Login: only a 6-digit PIN and fingerprint (Amendment A17)

**The truth about "separate fingerprint":** an app cannot read, copy or store a fingerprint, and it cannot keep its own fingerprint list. The phone's OS owns enrollment. What the app can do, and what bank apps do:
1. The vault key is wrapped by an Android Keystore key that needs a fresh strong-biometric check each time (`setUserAuthenticationRequired(true)`, `BIOMETRIC_STRONG`, used through `BiometricPrompt.CryptoObject`).
2. `setInvalidatedByBiometricEnrollment(true)`: if anyone adds a new fingerprint to the phone later, the key becomes invalid. BxB then refuses fingerprint login and requires the PIN, then asks the owner to re-enable fingerprint. This is the real meaning of "only the fingerprints that existed when I set it up".
3. BxB cannot force fingerprint specifically: on phones with strong face unlock, the OS may offer face. Say "biometric" in the UI where needed.

**Key slots (no vault password at login):**
- `VMK`: random 256-bit vault master key.
- Slot P (PIN): `K_pin = HKDF-SHA256( Argon2id(PIN, salt, calibrated to about 600 to 900 ms, 64 MiB+) || S_hw )`, where `S_hw` is a random 32-byte secret stored only as an AES-GCM blob under a non-exportable Keystore key (StrongBox when available, `setUnlockedDeviceRequired(true)`). A copied database cannot be attacked offline without that phone's hardware.
- Slot B (fingerprint): VMK wrapped by the biometric Keystore key from above.
- Slot R (recovery): VMK wrapped by a key from the 20-character Emergency Recovery Key (already in the app), shown once.
- Modes: **Fast** (default): fingerprint OR PIN. **Strict** (Settings, Security): PIN AND fingerprint both required (VMK wrapped under a key derived from both).
- Lockout: 30 s after 5 wrong PINs, 5 min after 8, optional wipe after N (default off), counter stored with a monotonic clock. Honest text in THREAT_MODEL.md: a 6-digit PIN is weaker than a passphrase; the hardware-bound secret and lockout are what protect it.
- **Cards PIN stays separate** (6 digits, must differ from the login PIN, derived the same way into `K_cards` that wraps the Cards data key). It protects against someone using an unlocked app or phone.
- Remove the vault-password field from login and onboarding. If a test vault exists, offer a one-time migration (unlock with the old password, set the PIN) or a documented reset.

---

## 6. Every asset type as part of the vault (object, open animation, signature move)

| Section | Object (replica) | Opens with | Signature move |
|---|---|---|---|
| Money and Cards | Jewel-tone slab or the user's own card photo | Pile, Deal, Pager, Focus, Detail | Digits resolve while held (AN-09), flip for CVV |
| Identity | ID-1 replica or photoreal scan | Slides out of a sleeve (translate and scale from the pile) | "Masked copy" toggle: black bars wipe over digits (220 ms) |
| Tickets | Stub with perforation and notches | Slides up, QR scales 0.9 to 1.0, brightness ramps | "Mark used": stub splits at the perforation (two halves move 6 dp and fade, 320 ms) |
| Reports and Certificates | Folio of pages | Pages fan out like a document stack | SEALED stamp presses on save |
| Vehicle | Plate-style RC replica | Slides in, registration number reveals character by character (30 ms each) | Expiry ring fills |
| Education and Work | Badge | Slides down from the top, no swing | Photo crop morphs into the badge |
| Crypto and Keys | 12-slot engraved grid | Section opens plain (reveal needs fresh fingerprint) | Words resolve in order, BIP-39 checksum stamp appears |
| Files | Stacked sheets with format tags | Sheets fan out, encryption progress ring | Original-quality tag |
| Media | Contact sheet | Photo: shared-element zoom. Video: poster morphs into the player | Hairline decrypt progress |
| Secret Notes | Notepad | Text "declassifies": redaction bars wipe away left to right (240 ms) | Bars return when the finger lifts |

Recurring motif: **redaction bars** (STILL's signature) for every hidden value.

---

## 7. Tools, dependencies and terminal commands

Gradle libraries to add through the version catalog (the agent must pick the latest stable versions from Maven, not guess):
- `androidx.compose` BOM (animation, foundation, ui, material3), `androidx.graphics:graphics-shapes`, `androidx.core:core-splashscreen`
- `androidx.media3:media3-exoplayer`, `androidx.media3:media3-ui`, `com.google.crypto.tink:tink-android`
- Test and proof: `androidx.compose.ui:ui-test-junit4`, `io.github.takahirom.roborazzi` (+ robolectric) or `app.cash.paparazzi`, `androidx.benchmark:benchmark-macro-junit4`, plugin `androidx.baselineprofile`
- Not authorised without owner approval: Lottie, Rive, any Firebase, any network library, `cached_network_image`-style loaders.

Run these in the Antigravity terminal (macOS):
```bash
# 1. Environment doctor
java -version && ./gradlew --version && adb version && adb devices -l
df -h . && sysctl -n hw.memsize
# keep the repo OUT of iCloud-synced folders, e.g. ~/Developer/BxB

# 2. Stable emulator (not a preview image); use the latest stable Google APIs image your SDK lists
sdkmanager --list | grep "system-images;android-3"
sdkmanager "system-images;android-35;google_apis;arm64-v8a"
avdmanager create avd -n bxb_api35 -k "system-images;android-35;google_apis;arm64-v8a" -d pixel_8
emulator -avd bxb_api35 -no-snapshot -gpu host &

# 3. Build and test gate (run once, uninterrupted, emulator closed during release builds)
./gradlew testConsumerDebugUnitTest testEnterpriseDebugUnitTest lintConsumerDebug assembleConsumerRelease assembleEnterpriseRelease
./tools/verify_offline.sh

# 4. Animation proof: record, then sample frames
adb shell screenrecord --time-limit 12 /sdcard/proof.mp4
adb pull /sdcard/proof.mp4 docs/proof/ && ffmpeg -i docs/proof/proof.mp4 -vf fps=10 docs/proof/frames_%03d.png
adb shell dumpsys gfxinfo com.bxb.blackbox framestats > docs/proof/gfxinfo.txt

# 5. Frame-timing benchmark
./gradlew :benchmark:connectedBenchmarkAndroidTest
```
If `ffmpeg` is missing: `brew install ffmpeg`.

---

## 8. Quality gates for motion

- Compose tests with a manual clock (`mainClock.autoAdvance = false`, `advanceTimeBy`) check each animation at 0, 25, 50, 75 and 100 percent; screenshot goldens at 320, 360 and 412 dp wide.
- Macrobenchmark scenarios: cold start to the PIN screen (under 1.2 s), PIN to Home, Pile to Deal to Pager scroll, card to Detail and back. Pass: 95th-percentile frame time at or below 16.6 ms on 60 Hz devices (8.3 ms on 120 Hz), at most 3 percent janky frames.
- Rules: no `Modifier.blur`, no allocations inside draw lambdas, at most 12 animated layers on screen, low-RAM devices (`ActivityManager.isLowRamDevice`) use the reduced set (fades only).
- Alignment: all spacing on a 4 dp grid; screenshot tests prove no clipping at 320 dp with 1.3x font scale.
- Proof protocol for every phase: attach the screen recording, the sampled frames and the golden images, and state anything that could not be verified.

---

## 9. Visible-first build order (so you see results early)

| Step | What you will see | Acceptance proof |
|---|---|---|
| V0 | Finish the running cleanup phase (no visible change expected) | Green gate, V5_BASELINE.md |
| V1 | New login: PIN pad with plunk keys, fingerprint button, A17 key slots | Unit tests for slots and lockout, recording |
| V2 | Logo Stamp-Forge, Opening Seal, Unseal | Frames at 0, 25, 50, 75, 100 percent, benchmark |
| V3 | Home cabinet of 10 sections, shared-bounds section open, + sheet | Goldens, recording |
| V4 | Cards: Pile, Deal, Pager, Focus, Detail, Flip, Quick Pay | Recording, benchmark, bank-detection tests |
| V5 | Replicas for IDs, tickets, reports, vehicle, plus scan animations | Goldens per type, fixtures |
| V6 | Media, files, crypto, notes, Transfer animation, compact Settings, Calibration | Recording per screen |
| V7 | Hardening, performance, Play packaging (targetSdk 36 or higher) | Full gate, verify_offline.sh, docs |
Data and format work from the earlier plan (sections, format packs, parsers) runs inside these steps whenever a slice needs it. Run one step per Antigravity session.

---

## 10. Amendments & Step Execution Reference

```text
AMENDMENTS A17-A24
A17 Login is PIN (6 digits) or fingerprint only (Fast), or both (Strict). Remove the vault password from login. Key slots P/B/R as in ANIMATION_BIBLE_V6 section 5. Keystore biometric key uses setInvalidatedByBiometricEnrollment(true); on invalidation require PIN and re-enrol. Cards PIN is separate, 6 digits, different from the login PIN. Never claim BxB stores fingerprints.
A18 Motion follows ANIMATION_BIBLE_V6 section 2: critically damped springs only, no overshoot, interruptible, reduce-motion fallback, no blur or glow.
A19 Buttons use Modifier.plunk (70 ms in, 220 ms out, 3 dp edge).
A20 Haptics use VibrationEffect primitives with fallbacks; VIBRATE is allowed in verify_offline.sh.
A21 Pre-authorised: graphics-shapes, media3, tink-android, benchmark, roborazzi/paparazzi, core-splashscreen. Not authorised: Lottie, Rive, any network library.
A22 Performance gates: cold start to PIN under 1.2 s, p95 frame time at or below 16.6 ms, at most 3 percent jank.
A23 Every phase ends with proof artifacts (recording, sampled frames, goldens) in docs/proof/.
A24 Stack stays Kotlin + Compose. Theme stays Archival Paper. No network features. No Flutter.
```
