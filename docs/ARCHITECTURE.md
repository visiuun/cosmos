# Cosmos: architecture

A privacy-first astronomy and space-exploration app for Android, built on Material 3 Expressive.
This document describes how the project is organised, what it depends on, and how the pieces fit.

## Principles

1. **No proprietary services.** No Google Play Services, no Firebase, no ARCore, no ads, no analytics,
   no accounts, no API keys. Location comes from `LocationManager`, orientation from `SensorManager`,
   the viewfinder from CameraX's camera2 backend. The app must run unchanged on stock Android,
   GrapheneOS, LineageOS, CalyxOS and /e/OS.
2. **Offline first.** Star, deep-sky and constellation catalogs are bundled; planetary and satellite
   positions are computed on the device. The network only refreshes data that goes stale (orbital
   elements, weather, aurora), and every response is cached.
3. **Material 3 Expressive, not a skin on top of it.** Colour, type, shape and motion all go through
   `MaterialExpressiveTheme`; components are the current M3 ones (floating and docked toolbars, button
   groups, split buttons, FAB menus, loading indicators), never deprecated patterns.
4. **Zero bloat.** A dependency has to earn its place. There is no DI framework, no HTTP client, no
   JSON library and no image loader; the platform already has what the app needs.

## Toolchain

| | |
|---|---|
| Language | Kotlin 2.4.21 (AGP built-in Kotlin), JVM target 17 |
| Build | Gradle 9.8.2, Android Gradle Plugin 9.5.0, version catalog in `gradle/libs.versions.toml` |
| SDK | compileSdk 37.2, targetSdk 36, **minSdk 26** |
| UI | Jetpack Compose (BOM 2026.11.01), Material 3 **1.5.0** |

minSdk 26 is deliberate: it guarantees variable-font axes (Google Sans Flex, Material Symbols),
`java.time` without desugaring, and OpenGL ES 3.x.

## Layers

One Gradle module (`:app`). The astronomy maths in `astro` has no Android dependency, so it is
unit-tested on the JVM against published reference values (Meeus, Vallado's SGP4 test cases).

```
app/src/main/java/dev/vis/cosmos/
├─ CosmosApplication.kt          owns the AppContainer
├─ MainActivity.kt               edge-to-edge, hosts CosmosApp
├─ di/AppContainer.kt            hand-written dependency container
├─ astro/                        AstroTime (JD, ΔT, GMST), Coordinates (precession, equatorial ↔ horizon,
│                                refraction, galactic), SolarSystem (Keplerian planets with light-time,
│                                Moon with topocentric parallax, Galilean moons), RiseSet, Sgp4
│                                (WGS-72, near and deep space) + PassPredictor, PlateSolver (StarSense)
├─ domain/                       settings models, OpenEndpoint + NetworkPolicy (see PRIVACY.md)
├─ data/
│  ├─ catalog/                   binary star catalogue with proper motion, names, constellations, DSOs
│  ├─ satellites/                CelesTrak sync, categories, SatelliteTracker (background SGP4)
│  ├─ location/                  LocationManager: GPS / network fixes, Nominatim names
│  ├─ sensors/                   rotation vector → smoothed attitude, magnetic declination
│  ├─ conditions/                Open-Meteo forecast, NOAA Kp
│  ├─ alerts/                    SkyEvents (passes, showers, conjunctions, oppositions, phases, aurora,
│  │                             dark sky) and WorkManager planner + per-event workers
│  ├─ update/                    GitHub releases check, download, PackageInstaller
│  └─ SimClock.kt                the shared simulated time every view follows
├─ render/                       OpenGL ES 3.0: SkyRenderer, GlobeRenderer, SolarRenderer, shaders
├─ ui/                           Compose screens: sky, starsense, earth, planets, tonight, settings;
│                                common (time bar, time machine, search, target sheet), components, theme
└─ widget/                       Glance Moon and Tonight widgets
```

## The design system (`ui/theme`)

`CosmosTheme(settings, accent) { ... }` wraps `MaterialExpressiveTheme` and provides four extra
composition locals, reachable as `CosmosTheme.environment / motion / telemetry / haptics`.

### Colour

| File | Role |
|---|---|
| `SchemeGen.kt` | Builds a full M3 scheme from a seed with material-color-utilities (HCT, 2025 spec, contrast levels). A spec can replace the tertiary palette with an accent and pin chroma for bodies that are honestly grey. |
| `CosmicPalettes.kt` | The colour identity of 14 celestial accents (Earth sapphire + continental green, Mars terracotta + dust sand, Saturn gold, deep-sky indigo + nebula magenta, ...) and 8 fixed palettes. |
| `ColorModes.kt` | `toOled()` (pure black, neutral ladder dimmed, accent containers untouched), `unbrown()`, and night vision. |
| `CosmosTheme.kt` | Picks the source (celestial / wallpaper / palette / custom), applies the mode, animates all 48 roles when the target changes. |

**Night vision** is a hand-built scheme, not a filter over the normal one. Pure red on black has a
contrast ceiling of 5.25:1, so the values are chosen so that every text role still meets 4.5:1 on
every surface it can sit on and outlines meet 3:1. `NightVisionTest` checks this, and that green and
blue are exactly zero in all 48 roles. Two helpers cover what the scheme cannot: `nightRedArgb()`
converts arbitrary colours (planet swatches, spectral star colours) to the red of the same lightness,
and `Modifier.nightVisionFilter()` is a colour-matrix safety net for content that is not ours to
recolour. The GL renderer will apply the same matrix in its final pass.

### Typography

`Type.kt` builds the 30-style M3 Expressive scale (15 baseline + 15 emphasized) on the variable
Google Sans Flex. Each style gets a font instance whose optical size matches its point size.
Emphasized styles are heavier (the M3 token) and wider (ours). The user can choose letter shape
(regular / chunky / tall), corners (sharp / rounded, the ROND axis), or replace the face with
**Lexend** or **OpenDyslexic**.

`TelemetryType` adds four sizes of chunky tabular numerals outside the scale, for the numbers in
data tiles. Tabular figures keep a ticking countdown from jiggling.

### Shape

- `Shapes.kt`: the M3 Expressive corner scale including LargeIncreased 20, ExtraLargeIncreased 32 and
  ExtraExtraLarge 48, and the nested-tile rule: an inner radius equals the outer radius minus the gap.
  The spacing scale is chosen so the rule lands on tokens at every level: sheet 48 − 16 = card 32,
  card 32 − 12 = tile 20, tile 20 − 8 = chip 12.
- `ShapeLibrary.kt`: all 35 `MaterialShapes` by name, a mapping from sky objects to shapes (the Sun
  is VerySunny, Pluto is the Heart, a galaxy is the Flower), three loading sequences, and two ways to
  morph: `MorphShape` for clipping, and `Modifier.morphBackground()` which reads its progress in the
  draw phase, so an animating badge costs one path rebuild per frame and no recomposition.

### Motion

`Motion.kt` uses `MotionScheme.expressive()` for every Material component and layers named roles on
top (`sheet`, `toolbar`, `press`, `morph`, `targetLock`, `flight`, `colorSweep`), so features ask for
"the target ring locking on" instead of spring constants.

Reduce Motion: when Android's "Remove animations" setting is on, or the user picks Reduced, a second
`MotionScheme` with no overshoot and minimal travel replaces the expressive one, and
`MotionTokens.ambient` turns off endless decorative animation (turning badges, twinkle, pulses).

### Symbols, haptics

- `Symbol.kt` draws **variable Material Symbols** with live FILL, wght, GRAD and opsz axes.
  `StatefulSymbol` animates fill and weight between inactive and active. The font is a 346 KB subset
  (162 icons, all four axes) generated by `tools/symbols/subset_symbols.py` from `symbols.txt`.
- `Haptics.kt`: ticks, toggles, confirm / reject, and the target finder's approach pulses and lock
  click, all gated by one setting.

### Accessibility

Edge-to-edge with safe-drawing insets; one column on compact and medium windows, two panes from
840 dp; every icon either carries a content description or is explicitly decorative; single-choice
groups expose radio-button semantics; tiles merge into one TalkBack announcement; numbers shrink
before they clip; state never rests on colour alone.

## Rendering engine

**OpenGL ES 3.0**, hand-written, no engine. Filament was considered and rejected: it adds about
10 MB of native code for a material system this app does not need, and the scenes (spheres, rings,
point sprites, lines) are better served by a small purpose-built renderer. 4× MSAA where available.

- **Sky** (`SkyRenderer`): a sky dome with twilight and the ESO Milky Way panorama in galactic
  coordinates; the whole star catalogue as point sprites from one static buffer, sized and coloured
  by magnitude and B−V, with refraction applied in the vertex shader; constellation lines as
  screen-space anti-aliased wide lines; planets, the Moon at its true phase and the Sun as billboards.
  In AR the GL surface is translucent over a CameraX `PreviewView`, using the camera's real field of view.
- **Satellites**: `SatelliteTracker` propagates all ~16,000 objects with SGP4 on a background thread
  and packs position and velocity into a GPU buffer; the vertex shader extrapolates between updates,
  so motion stays smooth at full frame rate.
- **Earth** (`GlobeRenderer`): day/night textures, city lights, clouds, ocean specular and an
  atmosphere rim in one fragment shader, orbits and ground tracks as GPU lines.
- **Solar system** (`SolarRenderer`): textured planets, Saturn's rings with analytic ring-on-planet
  and planet-on-ring shadows, a granulated Sun.
- **Lens flare**: a single full-screen pass in the style of an anamorphic lens: a horizontally
  squeezed glare, a long blue streak, and oval ghosts mirrored through the frame centre, faded when
  a body occludes the Sun.
- **Night vision**: `glColorMask` writes red only, and Compose applies a red colour matrix to the UI.

Performance rules: no allocation on the render thread after start-up; ephemeris and SGP4 work on
background threads, handed over as immutable snapshots; labels are drawn by Compose over the GL view
with collision avoidance.

## Building

```
./gradlew :app:assembleDebug          # debug APK (dev.vis.cosmos.debug)
./gradlew :app:assembleRelease        # minified release APK; debug-signed unless keystore.properties exists
./gradlew :app:testDebugUnitTest      # JVM unit tests
./gradlew :app:lintDebug
./gradlew :app:verifyNoProprietaryDependencies   # also runs before every build
python tools/symbols/subset_symbols.py           # after editing tools/symbols/symbols.txt
```
