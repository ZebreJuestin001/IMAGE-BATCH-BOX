# Phase 1.1 Test Report

Date: 2026-12-14

## Executed

Command:

```bash
./scripts/run_core_tests.sh
```

The script compiled the pure Java core module with `javac --release 11` and executed the dependency-free test runner.

| Test | Result |
|---|---|
| Filename template variable expansion | PASS |
| Unsafe filename character sanitization | PASS |
| SHA-256 known vector (`abc`) | PASS |
| Task state transition guard | PASS |
| Different input content produces different hashes | PASS |
| Interrupted task recovery policy | PASS |
| Resume skips succeeded items | PASS |
| Bitmap memory budget bounds | PASS |

**Result: 8/8 passed.**

## Phase 1.1 implementation added

- Atomic local session snapshot for queue, selected state, options, redaction rectangles, per-image state, and EXIF-checked output URIs.
- Recovery flow: stale `PROCESSING` items become retryable `FAILED`; explicit resume skips `SUCCEEDED` items.
- Temporary share URIs without persistable grants are staged into app-private storage.
- Memory-budgeted image decode and sampled redaction preview.
- Redaction applies in-place where the working bitmap is mutable.

## Not executed

- Android Gradle build / APK assembly.
- Kotlin compilation against Android and Compose dependencies.
- Room schema/runtime verification.
- AtomicFile restart test on Android.
- SAF persisted URI grant and temporary share URI behavior on device.
- MediaStore write/read round-trip.
- EXIF metadata removal on real JPEG/PNG/WebP samples.
- Manual redaction visual test on a device.
- Large-image memory profiling and Android low-memory stress test.
- Android share-intent compatibility across third-party apps.

## Environment limitation

The current execution container has Java 21 but no Android SDK, no Gradle installation, no Android platform `android.jar`, and no cached Android Gradle dependencies. Therefore APK assembly and Android-side tests were not possible in this run. No APK is included, and no Android build success is claimed.


## Phase 1.2 follow-up checks (2026-12-14)

| Check | Result |
|---|---|
| Dependency-free Java core tests | PASS, 8/8 |
| `scripts/check_project.sh` | PASS |
| AndroidManifest XML parse | PASS |
| Privacy permission static check | PASS; no INTERNET or MANAGE_EXTERNAL_STORAGE declared |
| Kotlin parser smoke check | No syntax/structural diagnostics; dependency resolution failed as expected without Android/Compose classpath |
| Android Gradle build / APK | NOT RUN; no Gradle executable, Android SDK or wrapper JAR in the execution environment |
| Device/emulator tests | NOT RUN |

The missing `java.util.Locale` import in `MainActivity.kt` was fixed. The app version was advanced to `1.0.2-phase1.2`, target SDK set to 35, and `androidx.activity:activity-ktx` declared explicitly. A GitHub Actions build workflow was added but not executed in this run. See `PHASE1_2_BUILD_QA.md`.


## Phase 1.3 follow-up checks (2026-12-14)

| Check | Result |
|---|---|
| Dependency-free Java core tests | PASS, 12/12 |
| Rotation normalization | PASS |
| Crop ordering and unit-bound clamping | PASS |
| Crop minimum-edge validation | PASS |
| NaN / infinite crop rejection | PASS |
| Project and privacy static checks | PASS |
| Android Gradle Kotlin/Compose build | PASS in GitHub Actions |
| Debug APK assembly and checksum | PASS |
| Emulator / physical-device installation | NOT RUN |
| Crop/rotate/flip visual alignment on device | NOT RUN |
| SAF / third-party share / MediaStore round-trip on device | NOT RUN |


## Phase 1.4 follow-up checks (2026-12-15)

| Check | Result |
|---|---|
| PixelMath identity / grayscale / sepia | PASS in dependency-free tests |
| Temperature direction / saturation / brightness clamp | PASS in dependency-free tests |
| Adjustment bounds / alpha preservation | PASS in dependency-free tests |
| Dependency-free Java core tests | PASS, 20/20 |
| Project/privacy static checks | PASS, 13 checks plus manifest and permissions |
| Kotlin/Compose Android build | PASS, GitHub Actions run 49426165037 |
| Debug APK assembly | PASS, 24 MB |
| Complete source ZIP | PASS, 109 KB, includes Gradle Wrapper |
| APK SHA-256 | `be000a70248dcb496c3298d43cf8584b400be442af1ff37cdcea209c14121d12` |
| Source ZIP SHA-256 | `fa2b078e39fc0fea8b13b0b63f68ec5825e11c7ec64e30c4059c55d5d3c38256` |
| Real-device image quality / watermark URI tests | NOT RUN |


CI reference: https://github.com/ZebreJuestin001/IMAGE-BATCH-BOX/actions/runs/49426165037

Built commit: `ca529057174a794c98b2ad279f11868d425489be`.


## Phase 1.5 — Long image stitching checks (2026-12-15)

| Check | Result |
|---|---|
| Vertical layout / common width / aspect ratio | PASS in local dependency-free Java tests |
| Horizontal layout / common height / aspect ratio | PASS in local dependency-free Java tests |
| Spacing geometry | PASS in local dependency-free Java tests |
| Output pixel budget | PASS in local dependency-free Java tests |
| Maximum long-side guard | PASS in local dependency-free Java tests |
| Invalid image count / impossible aspect ratio | PASS in local dependency-free Java tests |
| Dependency-free Java core tests | 27/27 PASS locally |
| Project/privacy static checks | PASS in GitHub Actions run 49429276528 |
| Android Kotlin/Compose build and APK | PASS in GitHub Actions run 49429276528 |
| APK SHA-256 | `705e3ecc7e0022ec5349178ab0447590ee9a56501510e60858bf3b9b08f212a6` |
| Source ZIP SHA-256 | `c04a987d41cfc00debab0bee73a889e0afd988410aed890014cf894a502d8889` |
| Physical-device picker, MediaStore and visual QA | NOT RUN |

CI run: https://github.com/ZebreJuestin001/IMAGE-BATCH-BOX/actions/runs/49429276528
Built commit: `9e76d669f6debbbb381573c5b5ff9dd201dab6f3`.


## Phase 1.6 — Grid & Photo Split Studio (2026-12-15)

| Check | Result |
|---|---|
| 2×2 / 3×3 / 4×4 geometry | PASS |
| Non-divisible dimensions and remainder coverage | PASS |
| Custom grid and 64-tile limit | PASS |
| Invalid dimensions / rows / tile count | PASS |
| Dependency-free Java core tests | 37/37 PASS |
| Project/privacy static checks | PASS, 18 checks plus manifest and permissions |
| Android Kotlin/Compose build and APK | PASS, GitHub Actions run 49452109111 |
| APK assembly and source ZIP packaging | PASS |
| PNG MediaStore round-trip / ZIP entry verification on device | NOT RUN |
| Physical-device visual and memory QA | NOT RUN |

CI reference: https://github.com/ZebreJuestin001/IMAGE-BATCH-BOX/actions/runs/49452109111

Built commit: 98efebc5c5122ab2004978212385a64f2315ed74.

The CI workflow log records CORE_TESTS: 37/37 passed. The build step initially exposed an unresolved Compose matchParentSize import; the import was replaced with fillMaxSize and the subsequent Android build passed. The earlier failed run is retained as a development record, not counted as a successful build.


## Phase 1.7 — ID Photo & Background Studio (2026-12-15)

| Check | Result |
|---|---|
| Preset catalogue and lookup | PASS |
| Millimetre-to-pixel conversion at 300/600 DPI | PASS |
| Aspect crop wide/tall/exact-ratio geometry | PASS |
| Crop center bounds and zoom | PASS |
| Invalid physical size / DPI / pixel budget rejection | PASS |
| JFIF APP0 DPI segment structure | PASS |
| Dependency-free Java core tests | 50/50 PASS |
| Project/privacy static checks | 23/23 PASS; 20 required files present |
| Android Kotlin/Compose build and Debug APK | PASS, GitHub Actions run 49455408584 |
| APK SHA-256 | dc8c64f20eded95ef1d370ed32e43f0b85be9ba71cca9e328e1a13bb81b0a001 |
| Source ZIP SHA-256 | recorded in the external delivery checksum file |
| JPEG MediaStore round-trip and embedded DPI verification on device | NOT RUN |
| ZIP extraction and print-size inspection on device | NOT RUN |
| Physical-device visual / background edge QA | NOT RUN |

CI reference: https://github.com/ZebreJuestin001/IMAGE-BATCH-BOX/actions/runs/49454945630

Built commit: cc72c86af8aa8156a5107fa9443f31bd29517933.

Workflow log confirms CORE_TESTS: 50/50 passed, 23 static checks passed, 20 required source/config files present; source ZIP excludes generated .kotlin cache, Android Debug APK build successful, APK checksum recorded and complete source ZIP uploaded. No physical Android device was connected; device-only checks remain NOT RUN.


## Phase 1.8 — Print Layout Studio (2026-12-15)

| Check | Result |
|---|---|
| A4 and 4×6 paper catalogue | PASS |
| Physical-size mixed photo packing | PASS |
| A4 and 4×6 placement geometry | PASS |
| Multi-page overflow and pagination | PASS |
| Margin and gap enforcement | PASS |
| Invalid dimensions / copy count / photo count | PASS |
| 300-placement safety limit | PASS |
| Deterministic layout output | PASS |
| Dependency-free Java core tests | 63/63 PASS |
| Project/privacy static checks | 29/29 PASS; 24 required files present |
| Android Kotlin/Compose build and Debug APK | PASS, GitHub Actions run 49522378625 |
| APK / source / delivery bundle SHA-256 | Recorded in the external delivery checksums file |
| PdfRenderer reopen and page-count validation on device | NOT RUN |
| Real printer paper size / margin / 100% scale QA | NOT RUN |
| PDF visual and memory QA on physical Android device | NOT RUN |


CI reference: https://github.com/ZebreJuestin001/IMAGE-BATCH-BOX/actions/runs/49522378625

Built commit: 2653cf172abaaa1674911874ea7902a3daf6d108.

Workflow log confirms CORE_TESTS: 63/63 passed, all 29 static checks passed, all 24 required source/config files present, Android Debug APK built successfully, source ZIP packaged and build reports uploaded. The documentation-sync commit was also rebuilt successfully in run 49523221686. No physical Android device or printer was connected; device-level PDF and printer checks remain NOT RUN.


## Phase 1.9 — Custom Paper & Per-photo Print Control (2026-12-15)

| Check | Result |
|---|---|
| A4 / A5 / Letter / 4×6 / 5×7 paper presets | PASS |
| Custom paper 50–500 mm validation | PASS |
| Custom landscape layout | PASS |
| Per-photo independent copy counts | PASS |
| Manual photo ordering keeps copy counts aligned | PASS |
| 300-placement total safety guard | PASS |
| Dependency-free Java core tests | 73/73 PASS |
| Project static checks | 35/35 PASS; 25 required files present |
| Android Kotlin/Compose build and Debug APK | PASS, GitHub Actions run 49536115726 |
| Release artifact SHA-256 values | Recorded in the delivered checksums manifest |
| Real-device PDF and printer QA | NOT RUN |

CI reference: https://github.com/ZebreJuestin001/IMAGE-BATCH-BOX/actions/runs/49536115726

Built commit: d7055df80f19ee558433ad5e5323bc9ed42f33c5.

Workflow log confirms CORE_TESTS: 73/73 passed, all 35 static checks passed, all 25 required source/config files present, Android Debug APK assembled successfully, APK checksum recorded, complete source ZIP and build reports uploaded. The documentation-sync build also completed successfully in run 49536911775. Exact release artifact hashes are recorded in the delivered checksums manifest. No physical Android device or printer was connected; installation, PDF visual rendering and printer hardware calibration remain NOT RUN.


## Phase 1.10 — Manual Print Layout Studio (2026-12-15)

| Check | Result |
|---|---|
| Manual placements preserve X/Y millimetre coordinates | PASS |
| 90-degree rotation swaps physical bounding dimensions | PASS |
| Manual layout rejects out-of-bounds placements | PASS |
| Manual layout rejects overlaps | PASS |
| Missing/duplicate copy validation | PASS |
| Unsupported rotation and excessive scale rejection | PASS |
| Exact 200% scale accepted | PASS |
| Dependency-free Java core tests | 82/82 PASS |
| Project static checks | 42/42 PASS; 26 required files present |
| Android Kotlin/Compose build and Debug APK | PASS, GitHub Actions run 49545061885 |
| APK SHA-256 | b9214a3939c16d6131a2660762cd91f19dcbc287035d1d377969434b9e87a96d |
| Source ZIP SHA-256 | Recorded in the delivered checksums manifest |
| Physical Android drag/coordinate interaction | NOT RUN |
| Real printer PDF scale and orientation QA | NOT RUN |

CI reference: https://github.com/ZebreJuestin001/IMAGE-BATCH-BOX/actions/runs/49545061885

Built commit: 1a552777d0ce38d76d767d6b4f9065f740ab5ccf.

Workflow log confirms CORE_TESTS: 82/82 passed, all 42 static checks passed, all 26 required source/config files present, Android Debug APK assembled successfully, APK checksum recorded, complete source ZIP and build reports uploaded. No physical Android device or printer was connected; drag interaction, on-device PDF visual rendering and printer hardware calibration remain NOT RUN.
