# WAiNK for Android · 1.0

An independent, personal-use scanner for real cars. The interface uses original artwork. No game data or game account is needed.

**[Download the Android APK](https://github.com/BabyCRTTV/WAiNK/releases/download/v1.0.0/WAiNK-1.0.apk)** · [Release files](https://github.com/BabyCRTTV/WAiNK/releases/tag/v1.0.0) · [SHA-256 checksums](SHA256SUMS)

Open the APK on Android 8.0 or newer. Android may ask you to allow installation from the browser or file manager you used. The camera is optional for photo imports and manual lookups.

Photo recognition and pricing were tested separately. An Android emulator installed a test build and opened its virtual camera, but the emulator became unresponsive before a full live scan could be confirmed. Physical device testing is pending.

## Scan a vehicle

Frame the whole car, ideally from a front or rear corner. A pink marker appears over a detected car or truck. Hold anywhere on the viewfinder or on the aperture until the ring fills. Photos opens the Android picker. The pencil next to the model opens alternative guesses. You can also select a make, model and year manually.

Swipe the result between Overview, Value and Details. Refine value lets you narrow the U.S. asking prices by model year, trim and mileage. A range across multiple years spans yearly medians. A single year shows the median and the 25th and 75th percentiles. Prices reflect used listings from October 17, 2026. They do not predict a sale or trade-in offer. Trim, options, title history, local demand and condition can materially affect the price.

Use VIN to scan the barcode on a U.S. vehicle label. You can also type a VIN. The decoder checks 17 characters and a check digit locally. After you choose Look up, an HTTPS request sends a partial VIN descriptor to NHTSA vPIC. The vehicle's serial number is omitted. The app has no accounts, analytics or cloud photo uploads. Saved vehicles and selected photos stay in private app storage. Delete them from Collection. Removing the app removes local data.

## Limitations

- The offline classifier recognizes 896 categories across 76 makes. Different generations, badges and trims can look alike. Model scores describe relative predictions. They are not measured accuracy. The year range is an approximate production period.
- The U.S. price index contains 834,646 unique listings. A price is available for at least one overlapping year for 601 of the 896 visual categories. The manual price index has additional models. Some photos and rare variants return no result.
- The scan cannot inspect locks, alarms, trackers or mechanical condition. No game-specific security information is shown.
- Android 8.0 or newer with an up-to-date Android System WebView. A rear camera is optional. Camera, image recognition, barcodes, prices and saved entries work offline. NHTSA lookups require internet.

## Build on Linux

The first build from a Git checkout downloads the 44 MB classifier from the [original AutoVision release](https://github.com/bmoldo/carvision/releases/download/v5.13.0/car_classifier.tflite) and verifies its SHA-256 digest. The app has the model built in. To build offline, use the [complete project ZIP](https://github.com/BabyCRTTV/WAiNK/releases/download/v1.0.0/WAiNK-1.0-source.zip) attached to the release. You can also place its unmodified `assets/car_classifier.tflite` in the same location in this checkout before building. The included build script uses the Android SDK directly. Install a JDK (tested with 21), Android SDK Platform 36, Android Build Tools 36.0.0, Python 3 and Bash. Set JAVA_HOME and ANDROID_HOME. From the extracted project directory run the following commands to generate your own signing key and build.

```sh
umask 077
export KS="$HOME/waink-signing.p12" PASS="$HOME/waink-signing.pass"
test ! -e "$KS" && test ! -e "$PASS" && openssl rand -hex 32 > "$PASS"
test -e "$KS" || keytool -genkeypair -keystore "$KS" -alias waink -keyalg RSA -keysize 3072 -validity 10950 -storepass:file "$PASS" -keypass:file "$PASS" -dname 'CN=Personal Build'
export TOOLS="$ANDROID_HOME/build-tools/36.0.0" JAR="$ANDROID_HOME/platforms/android-36/android.jar"
bash build.sh
```

Keep your signing key and password private. This archive excludes signing secrets. Android requires a matching signing certificate for an in-place update. Use a separate application ID if you want a custom build alongside the supplied APK.

## Source map

- The Java files under src handle the camera, barcode recognition, on-device inference, private storage, VIN decoding and pricing.
- The interface runs in a bundled local WebView. The native bridge only serves the app's own assets and car images. Remote page navigation is blocked.
- Under assets, the class map and two TensorFlow Lite models power detection and identification. The price index contains mileage-price pairs grouped by model year and trim. The scripts in tools reproduce the index from the pinned dataset. The raw listings are excluded.
- The tests directory contains JVM smoke tests for valuations, VIN validation and synthetic barcodes. Compile against the project classes, Android platform stubs and the bundled ZXing library. The VIN parser test also needs an Android-compatible org.json implementation for the JVM. Run CheckValuation from assets with ../tests/classes.tsv as its argument.

## Attribution and personal use

Required Notice: Copyright (c) 2026 AutoVision / Bogdan Moldovan

[AutoVision v5.13.0](https://github.com/bmoldo/carvision) supplies the make/model classifier and class map. It is provided under the PolyForm Noncommercial License 1.0.0. Commercial use requires separate permission from its author. See assets/legal/AutoVision.txt for full terms.

The price index is adapted from [AutoMarketAPI / KTHESAT STUDIO, USA Used Car Market Dataset](https://huggingface.co/datasets/KTHESAT/usa-used-car-market-cars-com) under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). It filters used listings by date and data quality, deduplicates by VIN, removes identifiers, rounds mileage to 100 miles and prices to 50 dollars, and groups model variants. Some grouped model families reuse the same observations.

Google LiteRT 1.4.1, TensorFlow EfficientDet-Lite0 and ZXing 3.5.3 are used under Apache 2.0. Barlow Condensed is used under the SIL Open Font License. See assets/legal. Vehicle descriptions come from [NHTSA vPIC](https://vpic.nhtsa.dot.gov/api/). This independent project has no affiliation with Rockstar Games.
