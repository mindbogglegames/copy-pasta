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

Builds are signed with the key described by `signing.properties`. Put that file and `copy-pasta.jks` in the project root. Neither is in the repository:

```
storeFile=copy-pasta.jks
storePassword=...
keyAlias=copypasta
keyPassword=...
```

With them, Android Studio's Run button and the release APKs can update each other on a phone. Without them, builds use your computer's own debug key, and Android refuses to install them over an app signed with the real one.

Raise `versionCode` in `app/build.gradle.kts` for every APK that is handed out.
