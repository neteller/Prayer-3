# Offline World Clock catalogue

The bundled GeoNames cities15000 snapshot contains 34,258 places across 244 country/territory codes. GeoNames defines this extract as cities with population >15,000 or capitals. This is an explicit coverage boundary, not a promise to include every settlement. Search includes the source's alternate names, accent-insensitive matching, administrative areas, country names/codes, and IANA timezone IDs. Exact names rank first, with population breaking ties. Results are capped at 200; narrow broad country queries with a city name.

Source documentation and CC BY 4.0 terms: https://download.geonames.org/export/dump/readme.txt
Attribution is bundled in assets/licenses/world-cities-notices.txt and shown in About → Licences.

## Refreshing

Download these three files from https://download.geonames.org/export/dump/ into a temporary directory:

- cities15000.zip
- countryInfo.txt
- admin1CodesASCII.txt

Run `python3 scripts/generate_world_cities.py /path/to/downloads`, then `./gradlew assembleDebug testDebugUnitTest`.
The generated manifest records source SHA-256 hashes, total count and counts per country/territory. Review country count decreases and the independent major-city/capital test fixtures on each refresh. The generator fails on missing timezone data; the application loader fails visibly rather than silently dropping unsupported zones. Android ICU canonical spelling is tried when java.time does not recognize a source timezone ID.

## Verification

Tests parse every bundled row, require unique IDs, valid timezone IDs and coordinates, compare counts for every country/territory with the snapshot manifest, and exercise the production search predicate for every name and alias. An independently maintained fixture tests complete search results for major cities/capitals across continents, including small island states. Other tests cover accents, country queries, legacy persistence, same-timezone clocks, duplicate exclusion and independent removal. These checks cannot guarantee accuracy or completeness of the upstream source; add independently reported missing cities to the fixtures before updating the dataset.

Device checks should cover loading/search, adding two cities in one timezone, independent selection and deletion, and force-stop/relaunch persistence. Check at least one non-ASCII name and an alternate spelling.

## Compatibility

New locations persist a GeoNames ID, latitude and longitude alongside existing zone/city/region fields. Legacy rows keep deterministic identities derived from their existing fields; names and zones are retained. Duplicate comparison also recognizes legacy rows with the same city name and timezone rules. New rows use GeoNames identities, so different places sharing a timezone remain independent. Existing representative-coordinate fallback remains for legacy clocks; new clocks use their actual coordinates for day/night shading. No network or location permission is added.

## Implementation verification — 2026-12-04

`./gradlew assembleDebug testDebugUnitTest`: successful, 144 tests, zero failures/errors. `git diff --check`: clean.

ADB device: Pixel 10 Pro XL. Installed the debug APK separately from the production application. Verified Mumbai and Delhi saved together, actual city names and clock selection, both cities after force-stop/relaunch, and deleting Mumbai without deleting Delhi. Verified Lahore search, Bombay finding Mumbai, and ASCII `Sao Paulo` finding São Paulo. Existing San Francisco/London/Tokyo legacy clocks remained intact. The final APK was installed after the final build. Wide layouts compile but were not tested on a tablet; exhaustive catalogue checks run in JVM tests, not through every individual device UI query.

Modified files (relative to repository):

- app/src/main/java/app/expressiveclock/core/Model.kt
- app/src/main/java/app/expressiveclock/data/ClockStore.kt
- app/src/main/java/app/expressiveclock/ui/ClockApp.kt
- app/src/main/java/app/expressiveclock/ui/ClockViewModel.kt
- app/src/main/java/app/expressiveclock/ui/screens/CityDaylight.kt
- app/src/main/java/app/expressiveclock/ui/screens/WideClockPages.kt
- app/src/main/java/app/expressiveclock/ui/screens/WorldClockHeader.kt
- app/src/main/java/app/expressiveclock/ui/screens/WorldClockPanel.kt
- app/src/main/java/app/expressiveclock/ui/screens/WorldClockScreen.kt
- app/src/main/java/app/expressiveclock/ui/sheets/About.kt
- app/src/main/java/app/expressiveclock/ui/sheets/AddCitySheet.kt
- app/src/test/java/app/expressiveclock/ui/sheets/LocationChoicesTest.kt

Created files:

- app/src/main/java/app/expressiveclock/core/CityCatalogue.kt
- app/src/main/java/app/expressiveclock/ui/sheets/OfflineCityCatalogue.kt
- app/src/main/assets/world-cities.tsv.gzip
- app/src/main/assets/world-cities-manifest.json
- app/src/main/assets/licenses/world-cities-notices.txt
- app/src/test/java/app/expressiveclock/data/WorldCityCodecTest.kt
- scripts/generate_world_cities.py
- docs/development/WORLD-CITIES.md

No files deleted. Branch: main. Changes remain uncommitted. Pre-existing debug-manifest changes, alarm probes, androidTest files and FGS investigation notes were preserved.

APK: ~/Downloads/ExpressiveClock-world-cities-debug-20261204.apk (the earlier ExpressiveClock-debug.apk was not overwritten).
