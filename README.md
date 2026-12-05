<div align="center">

<img src="docs/images/logo.svg" width="96" alt="PintDown logo" />

# PintDown

**Save Pinterest images and videos at their original size, right on your Android phone.**

Images as lossless PNG · Videos as MP4 · No account · No ads · No tracking

![Android 10+](https://img.shields.io/badge/Android-10%2B-2E6A4F?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-2E6A4F?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-2E6A4F?logo=jetpackcompose&logoColor=white)
![No tracking](https://img.shields.io/badge/tracking-none-2E6A4F)

<a href="https://github.com/jotadev27/PintDownAPP/releases/latest"><b>⬇️ Download the APK</b></a>

</div>

---

## 📱 Screenshots

<div align="center">

| Paste a link | Get the original | Your history | Settings |
|:---:|:---:|:---:|:---:|
| <img src="docs/images/home.jpg" width="200" alt="Home screen" /> | <img src="docs/images/pin.jpg" width="200" alt="A pin ready to download" /> | <img src="docs/images/history.jpg" width="200" alt="Download history" /> | <img src="docs/images/settings.jpg" width="200" alt="Settings" /> |

| Dark theme | |
|:---:|:---:|
| <img src="docs/images/home-dark.jpg" width="200" alt="Home in dark theme" /> | <img src="docs/images/history-dark.jpg" width="200" alt="History in dark theme" /> |

</div>

## ✨ Features

| | |
|---|---|
| 🖼️ **Full size** | Finds the original upload, not the compressed preview. |
| 💎 **Lossless PNG** | Images are saved as PNG with metadata removed. |
| 🎬 **Videos** | Video pins are saved as MP4 in the best quality available. |
| 🗂️ **Multi-pin links** | A link with several pins opens as a carousel. Save one or all of them. |
| 📤 **Share to save** | Share a pin from the Pinterest app or a browser straight into PintDown. |
| 🕘 **History** | Grid or list view. Share, open the pin, or delete the file. |
| 📶 **Wi-Fi only** | Optional: downloads wait until you are on Wi-Fi. |
| 🌗 **Themes and languages** | Light, dark or system theme. English and Spanish. |
| 📐 **Phones and tablets** | Portrait and landscape layouts. |

## 🔒 Privacy

- **No account, no ads, no analytics, no crash reporting.** Nothing is collected.
- **Talks only to Pinterest.** Every request and redirect is checked against an allowlist of Pinterest hosts, over HTTPS only.
- **No storage permission.** Files go to `Pictures/PintDown` and `Movies/PintDown` through Android's MediaStore.
- **No cloud backup.** History and settings never leave the device.

## 🚀 Install

1. Open the [latest release](https://github.com/jotadev27/PintDownAPP/releases/latest) on your phone.
2. Download the `.apk` file.
3. Open it and allow installing from this source when Android asks.

Requires Android 10 or newer.

## 🛠️ Build from source

You need Android Studio (or JDK 17+) and the Android SDK.

```bash
git clone https://github.com/jotadev27/PintDownAPP.git
```

```bash
cd PintDownAPP
```

```bash
./gradlew :app:assembleDebug
```

The APK is in `app/build/outputs/apk/debug/`. Run the unit tests with:

```bash
./gradlew :core:pinterest:test
```

<details>
<summary><b>Signed release build</b></summary>

Create `keystore.properties` in the project root (it is git-ignored):

```properties
storeFile=/path/to/your-release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

```bash
./gradlew :app:assembleRelease
```

Without that file the release APK is built unsigned.
</details>

## 🧱 Project structure

```
app/              Android app: Jetpack Compose UI, MVVM, Hilt, Room, WorkManager
core/pinterest/   Pure Kotlin: link parsing, pin extraction, safe HTTP, image checks
tools/            Small helper scripts (icon conversion, macOS cleanup)
```

```mermaid
flowchart LR
    A[Pin link] --> B[core/pinterest<br/>resolve and extract]
    B --> C[Original image or video]
    C --> D[WorkManager download]
    D --> E[PNG / MP4 in MediaStore]
    E --> F[History]
```

## ⚠️ Disclaimer

PintDown is not affiliated with Pinterest. Save only what you have the right to use, and credit the people who made it.

## 🙏 Credits

- Icons from [Lucide](https://lucide.dev) (ISC License).
- Font: [Instrument Sans](https://fonts.google.com/specimen/Instrument+Sans) (SIL Open Font License).

<div align="center">

Made by [jotadev27](https://github.com/jotadev27)

</div>
