# Copy Pasta

An Android app that imports recipes from a web address, converts them to metric and keeps them on your phone. There is no server.

## Recipes from Claude

Select the recipe in the chat and choose Share, then Copy Pasta, or copy it and paste it into the app. The app reads ordinary Claude replies, but it is most reliable with a fixed format. Save this in Claude's settings as an instruction:

````
When you give me a complete recipe, put the whole recipe in one code block in exactly this format, and keep comments and questions outside the block:

```
Recipe name
Serves: 2
Time: 30 min

Ingredients
- 400 g chickpeas, drained
- 1 tbsp oil
For the sauce:
- 2 dl yoghurt

Method
1. First step.
2. Second step.
```

Use metric amounts (g, dl, ml, tbsp, tsp, °C). Write one ingredient per line with the amount first, and one step per line. Use a line ending in a colon to name a part of the recipe, and leave it out when there is only one part. Put tips inside the step they belong to. Use plain text with no Markdown inside the block. Always repeat the full recipe after a change.
````

`RecipeParserTest` checks this format, so change both together.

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
