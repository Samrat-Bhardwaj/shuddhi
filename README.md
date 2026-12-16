<p align="center">
  <img src="website/assets/icon.svg" width="96" alt="Shuddhi icon">
</p>

<h1 align="center">Shuddhi <sub>शुद्धि</sub></h1>

<p align="center"><b>A lighter gallery. A clearer mind.</b><br>
Swipe left to let go, swipe right to keep: a private photo cleaner for Android that works entirely on your phone.</p>

<p align="center"><a href="https://samrat-bhardwaj.github.io/shuddhi/"><b>Website &amp; download →</b></a></p>

<p align="center">
  <img src="website/assets/home.jpg" width="230" alt="Home screen with collections">
  <img src="website/assets/delete.jpg" width="230" alt="Swiping a photo left to delete">
  <img src="website/assets/trash.jpg" width="230" alt="Trash screen with restore and delete forever">
</p>

## Features

- **Swipe to decide.** Left marks a photo for deletion, right keeps it. Undo is one tap.
- **Smart collections.** People, Food, Nature, Animals, Screenshots, WhatsApp, Videos, sorted on-device.
- **Biggest first.** Sort by size to free the most space fastest.
- **Safe.** Nothing is deleted until you confirm. Items go to Android's Trash for 30 days.
- **Trash screen.** See everything in Android's Trash (which many phone makers' gallery apps hide), restore what you need, or empty it to free the space immediately.
- **Private by design.** The app has **no internet permission**, so Android blocks it from sending anything anywhere.

## Privacy

Shuddhi collects no data. Photo sorting uses Google's [ML Kit image labeling](https://developers.google.com/ml-kit/vision/image-labeling) in its *bundled* offline form, so the ~3 MB model ships inside the APK and runs on the phone. The manifest explicitly strips any network permission that libraries try to add:

```xml
<uses-permission android:name="android.permission.INTERNET" tools:node="remove" />
```

Check any APK yourself with `aapt dump permissions Shuddhi-x.y.z.apk`. See the full [privacy policy](https://samrat-bhardwaj.github.io/shuddhi/privacy.html).

## Repository layout

```
android/    Android app (Java, no AndroidX UI libraries, minSdk 30)
  app/src/main/java/app/shuddhi/
    MainActivity.java   home screen: collections, sort order, trash
    SwipeActivity.java  swipe deck
    Repo.java           MediaStore access, state, trash requests, image loading
    Classifier.java     on-device labeling -> collection mapping
    Ui.java             palette and small UI helpers
  build.sh            build script
website/    static download site (plain HTML/CSS, no external resources)
```

## Building

Requirements: JDK 17, Android SDK with `platforms;android-34` and `build-tools;34.0.0`, Gradle 8.7.

```bash
cd android
ANDROID_HOME=/path/to/android-sdk GRADLE=gradle ./build.sh
# -> dist/Shuddhi-<version>.apk
```

Without a signing config the release APK is signed with your local debug key. Official releases are signed by setting `SHUDDHI_SIGNING` to a `keystore.properties` file (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). Keys are never committed.

## Website

`website/` is a static site with no build step. Serve it with any static host (GitHub Pages, Netlify, Cloudflare Pages…). It uses no cookies, analytics, external fonts or third-party scripts.

## Roadmap

- [ ] Google Play release
- [ ] iPhone version (Swift, Apple Vision framework, no network access)
- [ ] Duplicate and similar-photo detection
- [ ] Blurry photo detection

## Contributing

Issues and pull requests are welcome. Please keep the core promise: **no network access, no data collection.**

## License

[Apache License 2.0](LICENSE). Copyright © 2026 The Shuddhi authors.

ML Kit is provided by Google under the [ML Kit terms of service](https://developers.google.com/ml-kit/terms); it is not covered by this project's license.
