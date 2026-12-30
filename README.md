# Anki Drive

Anki Drive reads your due **AnkiDroid** cards aloud through **Android Auto** and saves your grades to your real Anki schedule. It works with the phone screen locked.

## Setup
1. In AnkiDroid, turn on **Settings → Advanced → Enable AnkiDroid API**.
2. Install the APK from the [latest release](https://github.com/wilkiebear/anki-drive/releases/latest), open **Anki Drive**, and allow the AnkiDroid database and notification permissions.
3. In the Android Auto settings on your phone, tap **Version** 10 times, then turn on **Unknown sources** under `⋮` → **Developer settings**.
4. Pick a deck in Android Auto, or tap **Start** on the phone.

## Controls
| Control | On the question | On the answer |
| :--- | :--- | :--- |
| **Next (`>>`)** | Show the answer | Grade **Good** |
| **Previous (`<<`)** | Replay | Grade **Again** |
| **Play/Pause** | Show the answer | Replay |

The car screen also has these buttons:
- **Extra** (answer side): reads the note's `Extra` field, if it has text. A long Extra whose outer list has bold headings is read in sections.
- **Replay**, **Pause** and **Bury**.
- **Skip**: sets the card aside until tomorrow.
- **Close Anki Drive**: ends the session, so an accidental press or a Bluetooth reconnection cannot start it again. It can be under `⋯` on small screens.

The phone app shows the same card with full controls. Keyboard and clicker keys: `Space`/`Enter` (show the answer, then grade **Good**), `1`–`4` (**Again**, **Hard**, **Good**, **Easy**), `R` (replay), `E` (Extra), `S` (skip), `B` (bury).

## Features
- **Medical speech:** units, ions, gas tensions, dosing abbreviations, symbols and powers are read as words (`5 mcg/kg/min`, `HCO3-`, `PaO2`, `10⁹/L`).
- **Pronunciations:** more than 1900 anaesthesia terms have built-in Australian pronunciations. They are off by default: turn them on in **Settings → Pronunciation**, where you can also add your own as `word = how to say it`.
- **Equations:** MathJax and LaTeX equations are read aloud and shown on the car screen.
- **Voices:** choose the voice and speed, and a different pitch or voice for text in brackets.
- **Accidental presses:** a second press within 1.5 seconds is ignored (you can change the time).
- **Automatic pause:** the session pauses after 10 minutes without a press. **Play** or **Next** then reads the same card again and does not grade it.
- **Settings file:** save your settings and pronunciations to a file, and import them again.
- **Offline:** speech rules, pronunciations and equations need no internet.

Cards with images are buried until tomorrow, unless you turn this off in Settings. Cards with equations that cannot be read reliably are always buried. To review buried cards today, use **Unbury** in AnkiDroid.

If something goes wrong, see **Settings → Error log**. Its event lines hold card numbers, not card text.

## Development
```bash
./gradlew testDebugUnitTest assembleDebug
```
The APK is `app/build/outputs/apk/debug/app-debug.apk`. Its debug key is your own, so it cannot update an app installed from the releases page.

### Release builds
`./gradlew assembleRelease` makes `app/build/outputs/apk/release/app-release-unsigned.apk`. Sign it on Windows:
```powershell
powershell -ExecutionPolicy Bypass -File tools\release\sign_release.ps1 -Apk app-release-unsigned.apk
```
The script reads `%USERPROFILE%\AndroidKeys\anki-drive-release.jks` (or the file given with `-Key`) and asks for the password. Add `-UpdateFromOldKey` if the APK must update an app that has the old debug key (Android 9 or later). Gradle can also sign the APK if you set `ankiDriveKeystore`, `ankiDriveKeyAlias` and `ankiDriveKeystorePassword` in `~/.gradle/gradle.properties`.

Never put a key or a password in this repository.

### Pronunciation list
`app/src/main/assets/pronunciations.tsv` is generated. To change it:
1. Add terms to `tools/lexicon/terms.txt`. Put IPA that Wiktionary does not have in `tools/lexicon/manual_ipa.tsv`.
2. Run `pwsh tools/lexicon/fetch_wiktionary.ps1` (needs internet), then `pwsh tools/lexicon/build_lexicon.ps1`.

## Credits
- Pronunciations marked `wiktionary` come from [Wiktionary](https://en.wiktionary.org), under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/).
- Equations are drawn with [RaTeX](https://github.com/erweixin/RaTeX) (MIT licence), which includes the KaTeX fonts.
