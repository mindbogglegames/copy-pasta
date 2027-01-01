# Copy Pasta

An Android app that imports recipes from a web address, converts them to metric and keeps them on your phone. There is no server.

## Parts

- `recipe/`: plain Kotlin, no Android. Reads a recipe from a page or pasted text and converts it to metric.
- `app/`: the Android app, built with Jetpack Compose and Room.

## Build

You need JDK 17 or later and the Android SDK.

```
./gradlew test                  # all tests
./gradlew :app:assembleRelease  # app/build/outputs/apk/release/app-release.apk
```

Release builds use the key described by `signing.properties` in the project root, which is not in the repository:

```
storeFile=/path/to/copy-pasta.jks
storePassword=...
keyAlias=copypasta
keyPassword=...
```

Without that file the build uses your local debug key, and the result can't update an app that was installed with the real key.

Raise `versionCode` in `app/build.gradle.kts` for every APK that is handed out.
