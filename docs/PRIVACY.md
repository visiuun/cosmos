# Cosmos: privacy and network manifest

No ads. No analytics. No crash reporting. No account. No API keys. No Google Play Services.
This page lists everything the app is allowed to do, and how each promise is enforced in code rather
than merely stated.

## Permissions

| Permission | Why | Notes |
|---|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Optional refresh of open data and update checks (table below) | The app works with the network off |
| `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION` | What is above your horizon depends on where you stand | Platform `LocationManager` (GPS or network) only, only while the app is open. Background alerts reuse the last place you saw in the app |
| `CAMERA` | Live viewfinder behind the AR sky, and StarSense | Frames are shown on screen and, for StarSense, analysed in memory on the phone. Never stored or sent |
| `POST_NOTIFICATIONS` | Sky alerts | Asked for only when you turn an alert on |
| `REQUEST_INSTALL_PACKAGES` | Installing an update you chose to download | Android asks you to confirm every install |
| `VIBRATE` | Haptic feedback, the target-lock pulse | |

Not requested: background location, advertising ID, contacts, storage, microphone, Bluetooth, phone state.

All hardware is declared optional except OpenGL ES 3.0: without a camera, a compass or a GPS the app
is still a full planetarium.

## Network manifest

These are the only servers the app may contact. All are keyless, open services.

| Host | Used for | Sends about you | Refresh | Licence |
|---|---|---|---|---|
| `celestrak.org` `/NORAD/elements/` | Satellite orbital elements. Positions are then computed on the phone with SGP4 | Nothing | At most every 6 h | Public data, CelesTrak terms |
| `api.open-meteo.com` `/v1/` | Cloud cover, humidity, wind and temperature for the observing forecast | Location rounded to 0.01° (about 1 km) | At most hourly | CC BY 4.0 |
| `services.swpc.noaa.gov` | Planetary Kp index | Nothing | At most every 15 min | US public domain |
| `nominatim.openstreetmap.org` `/reverse` | Name of your observing place | Location rounded to 0.01° | Once per place, cached 30 days | ODbL, © OpenStreetMap contributors |
| `api.github.com` `/repos/visiuun/cosmos/releases` | Checking for a new version (can be turned off) | Nothing | At most every 6 h | GitHub terms |
| `github.com` `/visiuun/cosmos/releases/download/`, `release-assets.githubusercontent.com`, `objects.githubusercontent.com` | Downloading an update you chose to install | Nothing | On request | GitHub terms |

Every server necessarily sees your IP address. None receives an identifier, requests carry no
cookies, and precise coordinates never leave the device.

## How it is enforced

1. **Build time: no proprietary code can be linked.** The `verifyNoProprietaryDependencies` Gradle
   task resolves the complete release classpath, transitive dependencies included, and fails the build
   if anything from Play Services, Firebase, ARCore, ML Kit, Play Core, or a known ad / analytics /
   crash-reporting SDK is on it. Repositories are restricted to Google Maven and Maven Central.
2. **Run time: a host allow-list in code.** `NetworkPolicy.requireAllowed(url)` accepts only HTTPS
   URLs on the hosts and path prefixes above and rejects everything else, including look-alike hosts,
   credentials in URLs, unusual ports and path traversal. Every request goes through it, and the
   updater checks each redirect hop against it too.
   `NetworkPolicy.coarsen()` rounds coordinates before they are put into a request. Both are covered
   by `NetworkPolicyTest`.
3. **Platform: HTTPS only.** `network_security_config.xml` disables cleartext traffic for the whole
   app and trusts system certificate authorities only, so a user-installed interception certificate
   is not honoured.
4. **Backups: nothing goes to a cloud.** `data_extraction_rules.xml` excludes all app data from cloud
   backup.
5. **Transparency in the app.** *Settings → Privacy* shows the manifest above, generated from the same
   `OpenEndpoint` list the allow-list uses, so the screen cannot drift from the behaviour.

## Stored on the device

| What | Where |
|---|---|
| Settings, alert choices, StarSense alignment | App-private `SharedPreferences` |
| Your last place and its name | App-private `SharedPreferences` (`cosmos_location`) |
| Cached forecast and Kp | App-private `SharedPreferences` (`cosmos_conditions`) |
| Satellite orbital elements | App-private files (`tle/`) |
| A downloaded update | App cache (`updates/`), until it is installed |

## Bundled third-party assets

| Asset | Licence |
|---|---|
| HYG star database | CC BY-SA 4.0 |
| Stellarium modern sky culture (constellation lines and names) | GPL-2.0+ / CC BY-SA |
| OpenNGC deep-sky catalogue | CC BY-SA 4.0 |
| Solar System Scope textures | CC BY 4.0 |
| ESO Milky Way panorama (eso0932a) | CC BY 4.0 |
| Google Sans Flex, Lexend, OpenDyslexic | SIL OFL 1.1 (`assets/licenses/`) |
| Material Symbols Rounded (subset) | Apache 2.0 (`assets/licenses/`) |
