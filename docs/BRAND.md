# BxB Brand & Design Identity

## 1. Naming Convention
- **App Store / Play Store Title**: **BXB Vault: Offline Storage** (26 characters — within the 30-character Play Store / App Store limit).
- **Home Screen Icon Label**: **BXB Vault** (configured in `app/src/main/res/values/strings.xml`).
- **Studio / Monogram Mark**: **BxB Labs** · **B×B** (`BxBMarkBadge`, multiplication sign `×` accented).
- **IP Protection Note**: Register trademark on the **BXB Vault** logo + wordmark lockup together under Class 9 (verify IP India Public Search Class 9 before filing).
- **Storage Clarity Rule**: Never describe retrievable user records or attachments as "hashed" or impossible for the keyholder to decrypt. Always describe user secrets accurately: *"Encrypted on your device; only you hold the keys."*

## 2. BxB STILL Visual Language
BxB adopts the **STILL** architectural material design system:
- **Zero Glassmorphism**: Opaque matte paper & obsidian surfaces with `1 px` structural hairlines (`#E2DED5` light / `#2A2D34` dark), zero neon glows or heavy blur filters.
- **Surfaces**:
  - Light (*Archival Paper*): Background `#F4F2ED`, Card Surface `#FFFFFF`, Subtle `#EAE7DF`, Ink `#16171A`, Burnished Cognac Accent `#B86B35`, Verified Airgap Sage `#3B6E52`.
  - Dark (*Matte Obsidian*): Background `#121316`, Card Surface `#1B1D21`, Subtle `#17191D`, Ink `#ECEAE4`, Amber Gold Accent `#C89B5E`, Sage `#528265`.
- **Typography**: System sans headers (`-0.3sp` tight tracking) paired with monospace tabular figures (`fontFeatureSettings = "tnum"`) for card numbers, expiries, CVVs, timers, and cryptographic health metrics.
- **Motion**: Critically damped `CubicBezierEasing(0.22f, 1f, 0.36f, 1f)` (`70ms` press, `220ms` release, `320ms` sheet/flip, `850ms` graduated-friction destructive hold) with zero overshoot or bounce.
- **Iconography**: Bespoke `24×24dp`, `1.75dp` stroke geometric vector set (`StillIcons.kt`), outlined when available/idle and filled/accented when sealed/active.


## v4 Visual Direction ("STILL: Minimal Luxury Ivory")
- **Light-Only Gallery Ivory Surface System**: Warm Ivory canvas (`#F8F6F1`), pure crisp White paper (`#FFFFFF`), Deep Charcoal ink (`#141518`), subtle Alabaster (`#EEEBE3`), Cognac/Terracotta accent (`#B86B35`), verified local Sage (`#386B4F`), dark NeoPOP jewel card surfaces, thin legible typography, and generous spacing. No dark theme toggles, blur, or glassmorphism.
- **CRED-Style 3D Card & Category Motion**: 3D stacked-to-spread spring fanning & swipe momentum (`CardsSectionScreen`), depth-lifting `rotationY` card flip + diagonal metallic sheen (`StillPhysicalCard`), damped pendulum lanyard swing (`EducationWorkSectionScreen`), sequential tumbler slot unmask (`UniversalItemDetailScreen`), darkroom contact-sheet snap (`Media`), and cinematic concentric aperture `OpeningSealScreen`.
- **Bundled Local Typography**: `Inter` (`inter_sans_regular.otf`, `inter_sans_semibold.otf`) and `JetBrains Mono` (`jetbrains_mono_*.ttf`) embedded offline in `app/src/main/res/font/`.
