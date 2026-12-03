<div align="center">

<img src="docs/icon.svg" width="128" alt="Cosmos icon" />

# Cosmos

**A private, open astronomy app for Android, built with Material 3 Expressive.**
A live sky map with AR, a 3D Earth with every tracked satellite, the solar system to fly through, and a nightly briefing for stargazers and astrophotographers.
No ads, no tracking, no API keys, no Google Play Services.

[![Latest release](https://img.shields.io/github/v/release/visiuun/cosmos?style=flat-square&label=download&color=4f8ef7)](https://github.com/visiuun/cosmos/releases/latest)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3ddc84?style=flat-square&logo=android&logoColor=white)](#compatibility)
[![License: CC BY-NC 4.0](https://img.shields.io/badge/license-CC%20BY--NC%204.0-lightgrey?style=flat-square)](LICENSE)
[![Build](https://img.shields.io/github/actions/workflow/status/visiuun/cosmos/build.yml?style=flat-square)](https://github.com/visiuun/cosmos/actions)

<img src="docs/screenshots/hero.png" alt="Cosmos: sky map, Earth with the ISS, the solar system, Saturn and the Tonight briefing" width="100%" />

### [⬇ Download the latest APK](https://github.com/visiuun/cosmos/releases/latest)

</div>

---

## The app

<table>
  <tr>
    <td><img src="docs/screenshots/app-sky.png" alt="Sky map following the phone, with constellations and Jupiter selected" /></td>
    <td><img src="docs/screenshots/app-guide.png" alt="Arrow guiding you to Jupiter" /></td>
    <td><img src="docs/screenshots/app-details.png" alt="Jupiter details: altitude, direction, distance, magnitude" /></td>
    <td><img src="docs/screenshots/app-earth.png" alt="3D Earth with the ISS orbit and 15,932 satellites" /></td>
  </tr>
  <tr align="center">
    <td>Sky map & AR</td>
    <td>Find anything</td>
    <td>Live details</td>
    <td>Earth & satellites</td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/app-solar.png" alt="Solar system overview with an anamorphic lens flare" /></td>
    <td><img src="docs/screenshots/app-saturn.png" alt="Saturn and its rings" /></td>
    <td><img src="docs/screenshots/app-photo.png" alt="Astrophotography planner: golden and blue hour, moonless dark, Milky Way core" /></td>
    <td><img src="docs/screenshots/app-settings.png" alt="Notification settings" /></td>
  </tr>
  <tr align="center">
    <td>Solar system</td>
    <td>Fly to any planet</td>
    <td>Astrophotography</td>
    <td>Notifications</td>
  </tr>
</table>

### Sky

- **The whole naked-eye sky**: about 10,000 stars down to magnitude 6.6 with their true colours and proper motion, the 88 constellations with lines and names, 360 deep-sky objects (Messier and the best NGC/IC), the Milky Way, the planets, the Moon at its real phase and the Sun
- **Every tracked satellite**: about 16,000 objects from CelesTrak, propagated on the phone with SGP4 and drawn on the GPU, coloured by type (stations, Starlink, GPS, weather, debris…)
- **Point your phone at the sky** and the map follows it, corrected for magnetic declination. Turn on the **camera** for AR: the sky is drawn over the live viewfinder with the camera's real field of view
- **Drag and pinch** to explore by hand. One tap on **Follow phone** snaps back to the sensors
- **Search** anything and an arrow guides you to it, then it locks on with a haptic pulse
- **StarSense**: aim at the sky and Cosmos recognises the stars in the camera image (plate solving, all on the phone) to show exactly where you're pointing, even where the compass is wrong. Align it once to your telescope's finder and it guides the scope to any target
- **Night vision**: everything turns red, the GPU included, to keep your dark adaptation
- Atmospheric **refraction** near the horizon, light-time for the planets, and topocentric parallax for the Moon

### Earth

- A **3D globe** with day and night, city lights, clouds, a sunlit ocean and the atmosphere
- **All satellites live** around it, filterable by type. Tap one for its orbit, ground track, altitude and speed, or **find it in your sky**
- **Visible passes** for your place: when the ISS, Tiangong, Hubble or any satellite crosses your sky in sunlight while it's dark where you are

### Planets

- **Fly through the solar system** with every planet, the Moon, Pluto and the Galilean moons at their real positions today, or on any other date
- **Saturn's rings** cast shadows on the planet and the planet on the rings; the Sun has a GPU **anamorphic lens flare**
- Every body has a details screen: where it is in your sky now, rise and set, distance and light-time, magnitude, phase, apparent size and facts

### Tonight

- **Observing conditions** from Open-Meteo: cloud cover by hour, humidity (with a dew warning for your optics), wind, temperature, and the **aurora Kp index** from NOAA
- **Darkness**: sunset, civil, nautical and astronomical dusk and the length of the truly dark night
- **Astrophotography**: golden and blue hour, the **moonless dark window**, when the **Milky Way core** is up and where, and an **exposure calculator** (500 rule and the sharper NPF rule) for full frame, APS-C, Micro 4/3 and phones
- **Moon** phase, rise and set, and the next new and full moon
- **Planets tonight**: when each is best placed, how high and how bright
- **Satellites to spot**: the next bright passes over your place

### Time travel

Tap the time bar to open the time machine. Scrub ±2 days, jump to tonight, sunset, sunrise, the next full or new moon, a day or a year either way, or pick any date and time. Run time at up to a day per second, forwards or backwards. Every view follows: the sky, the satellites, the planets and the Tonight briefing.

### Everything else

- **GPS or network location**, or let it use your last fix. The place name comes from OpenStreetMap
- **Light, dark, OLED black and night vision** themes with celestial accent colours, and **Lexend** or **OpenDyslexic** for readability
- **English and Spanish**, following your phone's language (or pick one per app in Android 13+ settings)
- **Widgets** for the Moon (3×1) and Tonight (4×2)
- **Automatic updates** straight from this repository's releases
- **Works offline**: the star catalogue, deep-sky objects, textures and a recent satellite set are inside the app

## Notifications

Everything is optional and set up in *Settings → Notifications*, with a **Send a test notification** button. Each alert has its own notification channel, so you can fine-tune sounds in Android settings.

| Alert | What it does |
|---|---|
| **ISS and space stations** | When the ISS or Tiangong will cross your sky in sunlight while it's dark where you are, a set time before (5, 10, 15 or 30 minutes) |
| **Bright satellites too** | The same for Hubble and about 150 other satellites you can see with the naked eye |
| **Meteor showers** | The evening of each major shower's peak, with how much the Moon will interfere |
| **Planets and the Moon** | Close approaches you can see after dark, like the Moon next to Jupiter |
| **Oppositions and elongations** | When a planet is at its best of the year: Jupiter or Saturn at opposition, Mercury or Venus at greatest elongation |
| **Moon phases** | New moon (dark skies ahead) and full moon |
| **Aurora** | When the Kp index is high enough for the aurora to reach your latitude |
| **Dark sky tonight** | At 17:00 on nights with at least 90 minutes of full darkness and no Moon, with the Milky Way core's hours |
| **Clear skies tonight** | When the forecast shows a clear night |

Everything is worked out on your phone from orbits and ephemerides. Nothing is pushed from a server.

## How to use

### Install

1. Open the **[latest release](https://github.com/visiuun/cosmos/releases/latest)** on your phone and download the `Cosmos-x.y.z.apk` file.
2. Open the downloaded file. If Android asks, allow your browser or file manager to **install unknown apps**.
3. Tap **Install**.

### First start

- Allow location so the sky matches where you are, or tap **Locate me with GPS** in Settings later. Cosmos works without it too.
- **Sky**: hold the phone up. Tap the camera button for AR, the StarSense button to plate-solve, and the layers button to choose what's drawn. Tap any star, planet or satellite for details.
- **Earth**: drag to spin the globe, pinch to zoom, tap a satellite or search for one.
- **Planets**: pick a body from the row at the top, or tap one in the overview.
- **Tonight**: your night at a glance. Pull the time bar to plan another night.
- The gear icon at the top right of every screen opens **Settings**.

### Updates

The app checks this repository's **Releases** when it starts (at most every 6 hours) and offers new versions in a dialog. Tap **Update** and Android will ask you to confirm the install. You can turn this off or check manually in *Settings → Updates*.

Nothing else is sent anywhere: the check is a single anonymous request to the public GitHub API.

## Privacy

- **No accounts, ads, analytics or trackers.**
- **No Google Play Services**: location uses Android's own `LocationManager`, sensors use `SensorManager` and the camera uses CameraX, so the app works on de-Googled ROMs such as GrapheneOS, LineageOS, CalyxOS and /e/OS. A build check fails if any proprietary library sneaks in.
- Your location is rounded to about 1 km before it's sent anywhere, and only to the weather and place-name services below.
- Camera frames are shown on screen and, for StarSense, analysed on the phone. They are never saved or sent.
- Network requests go only to:
  - [CelesTrak](https://celestrak.org) for satellite orbits (nothing about you is sent)
  - [Open-Meteo](https://open-meteo.com) for the observing forecast
  - [NOAA SWPC](https://www.swpc.noaa.gov) for the aurora Kp index (nothing about you is sent)
  - [OpenStreetMap Nominatim](https://nominatim.openstreetmap.org) to turn coordinates into a place name
  - [GitHub](https://github.com/visiuun/cosmos/releases) to check for updates (can be turned off)

The full list, with what each request contains and how it's enforced in code, is in **[docs/PRIVACY.md](docs/PRIVACY.md)**.

## Compatibility

| | |
|---|---|
| **Android** | 8.0 (API 26) and newer, tested up to Android 16 |
| **Graphics** | OpenGL ES 3.0 |
| **Sensors** | A rotation-vector sensor (accelerometer and magnetometer) for following the phone; without one, the sky is explored by touch |
| **Camera** | Optional, for AR and StarSense |
| **APK** | One universal APK for every CPU type (ARM, ARM64, x86, x86_64) |
| **Google services** | Not needed |

## Build it yourself

You need a **JDK 17 or newer**. Everything else (Gradle, the Android Gradle Plugin, libraries and the required Android SDK platform) is downloaded automatically on the first build.

```bash
git clone https://github.com/visiuun/cosmos.git
cd cosmos
./gradlew assembleRelease        # Windows: gradlew.bat assembleRelease
```

The APK ends up in `app/build/outputs/apk/release/`. Or open the folder in **Android Studio** and press *Run*.

If you don't already have the Android SDK, install [Android Studio](https://developer.android.com/studio) or the command-line tools once and point `ANDROID_HOME` (or `sdk.dir` in `local.properties`) at it.

<details>
<summary><b>Signing your own release builds</b></summary>

Without a key, release builds are signed with the debug key, which is fine for trying things out. To sign with your own key, create `keystore.properties` in the project root (it is git-ignored):

```properties
storeFile=keystore/release.jks
storePassword=your-store-password
keyAlias=your-alias
keyPassword=your-key-password
```

Or set the environment variables `SIGNING_STORE_FILE`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD`.

Note: Android only installs an update over an existing app if both are signed with the same key. Builds you sign yourself can't update the official release, and vice versa.

</details>

<details>
<summary><b>Project structure</b></summary>

```
app/src/main/java/dev/vis/cosmos/
├── astro/      time scales, coordinates, precession, refraction, planets, Moon, rise/set, SGP4, plate solver
├── data/       star catalogue, satellites, location, sensors, conditions, alerts, updates
├── domain/     the network allow-list and settings models
├── render/     OpenGL ES 3.0: sky, globe and solar system renderers, shaders, lens flare
├── ui/         Jetpack Compose screens: sky, StarSense, Earth, planets, tonight, settings
│   ├── common/       time bar, time machine, search, target sheet
│   ├── components/   pill navigation, tiles, controls
│   └── theme/        Material 3 Expressive colour, type, shapes, motion, symbols
└── widget/     Jetpack Glance widgets
tools/
├── data/       builds the bundled catalogues and textures from open data
└── symbols/    subsets the Material Symbols font
```

Built with Kotlin, Jetpack Compose, Material 3 Expressive, OpenGL ES 3.0, CameraX, Jetpack Glance and WorkManager. The only other library is [material-color-utilities](https://github.com/jordond/MaterialKolor) for colour schemes. More in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) and [docs/DATA.md](docs/DATA.md).

</details>

## Contributing

Bug reports, ideas and pull requests are welcome. Please [open an issue](https://github.com/visiuun/cosmos/issues) first for larger changes.

Translations are welcome too: copy the `strings*.xml` files from `app/src/main/res/values/` into `values-<language>/`, translate them, and optionally add `app/src/main/assets/catalog/i18n/<language>.json` for constellation, star and deep-sky names (see `es.json`). Then add the language code to `localeFilters` in `app/build.gradle.kts`.

## Credits

- Stars from the **[HYG database](https://github.com/astronexus/HYG-Database)** by David Nash, CC BY-SA 4.0.
- Constellation lines and names from **[Stellarium](https://stellarium.org)**'s modern sky culture.
- Deep-sky objects from **[OpenNGC](https://github.com/mattiaverga/OpenNGC)** by Mattia Verga, CC BY-SA 4.0.
- Satellite orbits from **[CelesTrak](https://celestrak.org)**.
- Planet, Moon and Sun textures by **[Solar System Scope](https://www.solarsystemscope.com/textures/)**, CC BY 4.0. Milky Way panorama by **[ESO/S. Brunier](https://www.eso.org/public/images/eso0932a/)**, CC BY 4.0.
- Weather data by **[Open-Meteo.com](https://open-meteo.com)**, CC BY 4.0. Space weather from **NOAA SWPC**. Place names © **[OpenStreetMap](https://www.openstreetmap.org/copyright)** contributors, ODbL.
- Fonts: **Google Sans Flex** and **Lexend** (SIL Open Font License), **OpenDyslexic** (SIL OFL). Icons: **Material Symbols** (Apache 2.0).
- Shapes, motion and colour from Google's **Material 3 Expressive**.

## License

**[CC BY-NC 4.0](LICENSE)**: you're free to use, change, fork and share this project for anything **non-commercial**, as long as you **credit it** with "Cosmos by visiuun" and a link to this repository, and say what you changed. Commercial use of any kind (selling it, paywalls, ads) is not allowed. The bundled data keeps its own licence (see Credits).

© 2026 visiuun
