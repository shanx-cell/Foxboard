# Fox Keyboard



**Fox Keyboard** is Sri Lanka's premier open-source Sinhala keyboard app for Android. Designed with privacy in mind to help users avoid government tracking, it promotes open-source collaboration and is entirely donation-based. This lightweight, fast-performing keyboard supports Android 5.0 and above, ensuring broad compatibility across devices.

Available on **[F-Droid](https://f-droid.org/)** for easy, secure installation without reliance on proprietary app stores.
---
<a href='#'><img alt='Get it on Google Play' src='https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png' height=80/></a> <a href="https://f-droid.org/en/packages/unicode.sinhala.com"><img src="https://fdroid.gitlab.io/artwork/badge/get-it-on-en.svg" alt="Get it on F-Droid" height=80/></a> <a href="https://f-droid.org/en/packages/unicode.sinhala.com"></a>

---

## Key Features

### Multi-Language Typing Support
- Sinhala typing using the **Wijesekara standard layout**.
- Singlish typing (transliteration from English to Sinhala for intuitive input).
- Full English typing mode.
- Integrated emoji keyboard for expressive communication.

### Themes and Customization
- Dark mode and light mode for comfortable use in any lighting.
- Customizable text size and keyboard height to suit your preferences.
- Modern, user-friendly UI for a seamless experience.

### Performance and Privacy
- Fast and lightweight design – minimal resource usage for smooth operation.
- Open-source codebase to foster community contributions and transparency.
- No tracking or data collection, prioritizing user privacy.

---

## Installation

1. **Download from F-Droid**  
   Search for **"Fox Keyboard"** on F-Droid.

2. **Enable the keyboard**  
   `Settings > System > Languages & input > Virtual keyboard > Manage keyboards`

3. **Select Fox Keyboard** as your default input method.

**Manual Installation**  
Download the APK from the [releases page](#) and sideload it.

---
---

## Input Method & Privacy Notice

Fox Keyboard is an Android input method (IME).  
Like all keyboard apps, it must process user input in order to function.

Important privacy guarantees:
- No internet permission
- No keystroke logging
- No analytics or tracking
- No data is stored or transmitted

All input processing happens locally on the device and only in memory.
---
## Usage

- Switch between layouts (Sinhala, Singlish, English, Emoji) via the **globe key** or **settings menu**.
- Customize themes and sizes in the app's **settings**.
- For developers: fork the repo and contribute via pull requests!

---

## Local Android APK Build

The repository includes a Gradle Wrapper, so a system-wide Gradle installation is not required. The project uses Android Gradle Plugin `8.13.2`, Gradle `8.13`, Java `17`, and Android SDK platform `34`.

### Requirements

- Java Development Kit (JDK) 17. JDK 21 also works with the current Gradle version, but JDK 17 is the recommended project toolchain.
- Android SDK with these packages installed:
  - `platform-tools`
  - `platforms;android-34`
  - `build-tools;35.0.0`
- Android SDK command-line tools or Android Studio.

Android Studio users can install the SDK packages from **Tools > SDK Manager**. Command-line users can run:

```bash
sdkmanager "platform-tools" "platforms;android-34" "build-tools;35.0.0"
```

Set `ANDROID_HOME` or `ANDROID_SDK_ROOT` to the SDK directory if it is not detected automatically. If Gradle cannot find the SDK, create `local.properties` in the repository root with the SDK path:

```properties
sdk.dir=/absolute/path/to/Android/Sdk
```

On Windows, use escaped backslashes or forward slashes, for example `sdk.dir=C:/Users/YourName/AppData/Local/Android/Sdk`.

### Build a debug APK

Linux/macOS:

```bash
chmod +x ./gradlew   # only needed once after a fresh checkout
./gradlew :app:assembleUnicodeDebug
```

Windows PowerShell:

```powershell
.\gradlew.bat :app:assembleUnicodeDebug
```

The APK is generated at:

```text
app/build/outputs/apk/unicode/debug/app-unicode-debug.apk
```

### Run checks and install on a connected device

```bash
./gradlew :app:lintUnicodeDebug
./gradlew :app:testUnicodeDebugUnitTest
adb install -r app/build/outputs/apk/unicode/debug/app-unicode-debug.apk
```

After installation, enable **Fox Keyboard** in the device's keyboard settings and select it as the active input method. To build a clean APK, run `./gradlew clean :app:assembleUnicodeDebug`.

The first Gradle run downloads the pinned Gradle distribution and dependencies. Later builds use the local Gradle cache and are faster.

---

<div align="center">
<img alt="App image" src="https://raw.githubusercontent.com/xzunk/Foxkeyboard/refs/heads/main/media/image/1.jpeg" width="30%">
<img alt="App image" src="https://raw.githubusercontent.com/xzunk/Foxkeyboard/refs/heads/main/media/image/2.jpeg" width="30%">
<img alt="App image" src="https://raw.githubusercontent.com/xzunk/Foxkeyboard/refs/heads/main/media/image/3.jpeg" width="30%">
</div>



---
## Contributing

We welcome contributions! This project is open-source to encourage collaboration from the Sri Lankan developer community and beyond.  


---

## Donations

Fox Keyboard is free and donation-based. Support the project to help us maintain and improve it: see **Settings > Donate** in the app.

---

## License

This project is licensed under the **GNU General Public License v3.0**. See the [LICENSE](LICENSE) file for details.

---
[![GPLv3 License](https://img.shields.io/badge/License-GPL%20v3-yellow.svg)](https://opensource.org/licenses/)
---
## Contact

- **Issues:** Report bugs or suggest features on GitHub Issues.
- **Email:** fox@unicodesinhala.com

Thank you for using **Fox Keyboard** – empowering Sinhala typing with privacy and openness!
