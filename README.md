<p align="center">
  <img src="screenshots/01-main.png" width="280" alt="White Magic Camera interface">
</p>

# White Magic Camera

A professional-style Android camera interface with manual controls, 3D LUT grading, and telemetry.

## Highlights

- Photo and video capture modes
- Front and rear camera switching
- ISO, shutter, exposure, white balance, and focus controls
- Stabilization, resolution, FPS, aspect ratio, and bitrate settings
- 3D LUTs with adjustable intensity
- Grid and composition guides
- Flash and countdown timer controls
- Histogram and live camera telemetry
- Persistent app preferences

## Tech Stack

- Kotlin
- Jetpack Compose
- CameraX
- Camera2 extensions and interop
- OpenGL-style LUT processing support
- Coroutines

## Requirements

- Android 12+ (API 31)
- Android Studio with Android SDK 36
- JDK 17
- Physical camera hardware for full capture testing

## Build

```bash
./gradlew assembleDebug
```

Windows:

```powershell
.\gradlew.bat assembleDebug
```

## Permissions

- Camera — required for preview and capture
- Microphone — required for video recording

## License

License not yet specified. Contributions and reuse should be discussed before commercial use.

## Author

**Aaryan**
