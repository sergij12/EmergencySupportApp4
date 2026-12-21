# 🆘 Emergency Support

An Android app that helps people act in an emergency **even with no internet connection**: instructions with sources, routes to shelters on a built-in map of Ukraine, and phone-to-phone SOS messages.

> 🇺🇦 Android-застосунок, який підтримує дії людини в надзвичайній ситуації без інтернету: інструкції з посиланням на джерело, маршрут до укриття на вбудованій карті України та SOS-повідомлення від телефона до телефона.

<p align="center">
  <img src="docs/screenshots/home.png" width="240" alt="Home screen">
  <img src="docs/screenshots/assistant.png" width="240" alt="Offline assistant answering with a source">
  <img src="docs/screenshots/route.png" width="240" alt="Route to a shelter on the offline map">
</p>
<p align="center">
  <img src="docs/screenshots/mesh.png" width="240" alt="Mesh network with SOS button">
  <img src="docs/screenshots/guide.png" width="240" alt="Action guide with risk levels">
  <img src="docs/screenshots/high-contrast.png" width="240" alt="High-contrast mode">
</p>

## Features

- 🤖 **Offline assistant (RAG)** — finds the matching instruction, answers only from it and shows the source. If confidence is low, it declines and shows emergency numbers. Gemini is used only when there is a connection and a key.
- 🗺️ **Routes to shelters** — walking routes on OpenStreetMap data for all of Ukraine, taking dangerous zones, shelter capacity and wheelchair access into account (Dijkstra, A*, bidirectional A*).
- 📡 **Mesh network** — messages hop between phones over Bluetooth and Wi-Fi Direct. SOS goes first, and every message is signed (ECDSA P-256).
- 📞 **112 in one tap** — opens the dialer; the call starts only after the user confirms it.
- 📋 **Preparation** — action plans, supply checklist, resources and an action guide with risk levels.
- ♿ **Accessible interface** — high-contrast mode, larger text, layouts for phones and tablets.

## Tech stack

Kotlin · Jetpack Compose · Material 3 · MVVM · Coroutines · Room · DataStore · Navigation Compose · Google Nearby Connections · MediaPipe LLM · Gemini API

minSdk 24, targetSdk 36

## Project structure

```
app/src/main/java/com/example/emergencysupport/
├── data/
│   ├── ai/          # Gemini and on-device LLM clients
│   ├── rag/         # knowledge base, search, answer checks
│   ├── mesh/        # message protocol, signatures, transport
│   ├── routing/     # map, route algorithms, shelter choice
│   ├── research/    # experiments and metrics
│   ├── local/       # Room database
│   └── repository/
└── ui/              # screens, components, navigation, theme
tools/build_ukraine_map.py   # builds the offline map from OpenStreetMap
```

## Run

The offline map (142 MB) is stored with [Git LFS](https://git-lfs.com), so install it before cloning. "Download ZIP" may not include the map.

```bash
git lfs install
git clone https://github.com/sergij12/EmergencySupportApp4.git
```

1. Open the project in Android Studio (Gradle JDK: Embedded JBR) and wait for Gradle sync.
2. Optional: to use Gemini online, add a key to `local.properties`:
   ```
   GEMINI_API_KEY=your_key_here
   ```
3. Run on a device or emulator. For smoother scrolling choose the optimized `demo` build variant.

A key added this way is built into the APK, so do not publish APKs built with your own key. Mesh needs at least two real phones; the emulator does not support it.

## Tests

```bash
./gradlew :app:testDebugUnitTest            # unit tests
./gradlew :app:connectedDebugAndroidTest    # device or emulator required
```

## Limitations

This is a research prototype, not an official emergency service. The instructions are short summaries, shelter data in OpenStreetMap is incomplete, and the key for "official" mesh alerts is a demo one. In danger, call **112**.

## Map data

© [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), available under the ODbL license.

## Author

Sergij — Android, front-end and automation developer. Open to freelance projects.
