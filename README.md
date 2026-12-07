# Prism — image discovery for Android

Standalone Android 10+ image discovery app inspired by Google's Images tab, not affiliated with Google. Openverse and Wikimedia Commons provide openly licensed images. No sign-in, root or API key. Interests and bookmarks are stored locally. Search terms and network metadata go to the selected provider; Commons is not moderated safe search.

## Build
Open Actions > Build Android APK, then download Prism-APK from the successful run's artifacts. Unzip and install app-debug.apk. Local build: JDK 17, Gradle 8.9, SDK 35, build-tools 35.0.0. Run gradle assembleDebug. CI debug signing keys may change between runs, so uninstalling a prior version may be necessary and will erase its local data.

## Cue Launcher integration
Package: com.wayudiesa.prism. Launch via prism://discover or prism://discover?q=abstract%20wallpapers with an ACTION_VIEW intent explicitly targeting the package. For Android 11+ package visibility, declare the package in queries. No Cue Launcher code is changed here.

## Features and limitations
Masonry feed, search, local interests, favourites and collections, related searches, attribution, downloads, home and lock wallpapers, theme options. Bookmarks are metadata, not offline image copies. Provider availability and licenses vary; verify source rights before redistribution. Live Android testing remains necessary.
