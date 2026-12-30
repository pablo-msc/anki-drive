# Anki Drive

**Anki Drive** is a lightweight Android Auto media companion app for **AnkiDroid** that lets you review due flashcards hands-free with your phone screen locked/off while updating your real Anki schedule via `FlashCardsContract`.

## Features
- **Android Auto Media Integration (`MediaBrowserServiceCompat` + `MediaSessionCompat`):** Shows up in Android Auto alongside navigation/music and keeps working when your phone is locked.
- **Direct AnkiDroid Schedule Sync (`FlashCardsContract`):** Reads due cards from AnkiDroid and submits real review grades (`Again`, `Hard`, `Good`, `Easy`, `Bury`) directly to AnkiDroid's database.
- **Medical TTS Cleanup:** Strips HTML tags cleanly (e.g., `CO<sub>2</sub>` → `CO2`), reads powers as words (`10⁹/L` → "10 to the power of 9 per litre", `kg/m²` → "kilograms per metre squared") and keeps superscripts on screen, expands medical symbols (`↑`, `↓`, `→`, `≥`, `≤`, `µ`, `α`, `β`, `°C`, etc.) for speech, and reads only Question & Answer for Basic notes (Extra is read on request, Source is skipped). Decimals and thousands separators (`0.5`, `1,000`) are read as numbers, not split into sentences.
- **Medical Notation Read Aloud (offline):** Units (`5 mg` → "5 milligrams", `mcg/kg/min` → "micrograms per kilogram per minute", `mmHg`, `cmH2O`, `%`), ions (`Na+`, `Ca2+`, `HCO3-` → "sodium", "calcium", "bicarbonate"), gas tensions (`PaO2`, `PAO2`, `EtCO2`, `SpO2`, `FiO2`), dosing abbreviations (`bd`, `tds`, `QID`, `PRN`, `nocte`) and `e.g.`/`i.e.`/`vs` are spoken in full. `IV` is read as "I V" except as a Roman numeral (`type IV`, `CN IV`).
- **Extra on Request:** If the note type has a field with the name `Extra`, and it has text, the answer side has an **Extra** button (car and phone, or key `E`). It reads the Extra text; the same button then goes back to the answer. Pictures and their captions are left out. An Extra with an equation that can't be read has no button, and the card is not buried. A long Extra whose outer list has bold headings (`<li><b>Heading</b> …`) is read in sections, one after the other: the button goes to the next section, and Pause continues at the start of the same section. In sections, the app says where there is a diagram.
- **Short Deck Names:** The car shows `05 Respiratory System`, not `Med::Primary::05 Respiratory System`. Two decks with the same last name also show the parent deck.
- **Built-in Medical Pronunciations (offline):** 1929 anaesthesia/ANZCA terms (drugs, eponyms, anatomy, British spellings like *oedema*/*phaeochromocytoma*) are bundled with their Australian pronunciations. In **Settings → Pronunciation**, tap **Check phonetic support**: if the voice says "banana", choose **Phonetic** (exact IPA sent to the voice); otherwise choose **Respelled** (approximate English respelling) or leave it **Off** (the default). Your own fixes still take priority.
- **Custom Pronunciations:** In **Settings → Pronunciation**, add fixes one per line as `word = how to say it` (e.g. `suxamethonium = sux a meth oh nee um`). Lower-case entries match any capitalisation; entries with capitals match exactly. They override the built-in rules, apply from the next card, and can be tried out with the **Speak** test box.
- **Capitalised Words Read as Words:** Words written in capitals for emphasis (`does NOT`, `PHASE 0`, `CONTRACTION`) are read as words, while abbreviations and receptor names (`ECG`, `NMDA`, `NSTEMI`, `GPIIbIIIa`) are still spelled out.
- **Number Ranges Read Naturally:** A hyphen, en dash or em dash between two numbers is read as "to" (e.g., `10-20` → "10 to 20", `2–4 mg` → "2 to 4 mg").
- **Bracketed Text at a Different Pitch:** Text inside `( )` or `[ ]` is read at an adjustable pitch so you can hear that it's an aside. Uses the same voice by default; a separate bracket voice can be chosen.
- **Voice Choice:** The default voice is Australian English (then British, then American, if the phone has no Australian voice). Pick the normal voice (and optionally the bracket voice) from the English TTS voices installed on the phone, with a **Preview voices** button.
- **Equations (MathJax / LaTeX):** Equations are read aloud (`\frac{P_aCO_2}{R}` → "PaCO2 over R"), with the same rules and custom pronunciations as normal card text. The phone draws them, and Android Auto shows them as one line of text and as the cover picture. Chemical equations in `\ce{...}` work too. A card with an equation that can't be read with confidence (e.g. a matrix) is buried until tomorrow. Works offline.
- **Image & Equation Skip:** Detects `<img` cards and buries them until tomorrow, so the rest of the deck keeps flowing (use **Unbury** in AnkiDroid to review them today). Settings has one switch for image cards (on) and one for equation cards (off).
- **Bluetooth Audio Keep-Alive:** Maintains a silent audio stream during active sessions to keep Android Auto media focus and prevent Bluetooth head units from clipping the first syllable of TTS.
- **Close Button:** Ends the session in the app or on the Android Auto screen so it can't be restarted by an accidental button press (see below).
- **Accidental Double Presses Ignored:** After you press a card control in the car, on headphones or on the phone, further presses are ignored for a short time, so a double press can't show the answer and grade it at once. **Settings → Review → Ignore repeated presses within** sets the time: 0.4, 1, 1.5 (the default), 2 or 3 seconds. **Pause** and **Close** always work immediately.
- **Automatic Pause:** If nobody presses a button for 10 minutes, the session pauses, so a forgotten session does not use the battery. A card that is being read is not cut off, and a phone call does not count. Press **Play** or **Next** to hear the same card again; that press does not grade it.
- **Phone Backup Screen:** Mirrors the live card Question/Answer (scrollable for long cards), the number of cards reviewed, remaining and skipped, and full controls (plus keyboard/clicker shortcuts: `Space`/`Enter`, `1`–`4`, `R`, `E`, `S`, `B`).
- **Settings Screen (⚙ on the main screen):** TTS speed (`0.7x`–`1.5x`), the bracket-voice switch, voices, bracket pitch (`0.70`–`1.30`, drag the slider or tap the number to type an exact value), image and equation skip, keep screen on, the time for repeated presses, and the error log.
- **Save and Import Settings:** **Settings → Save and import** writes all settings and your own pronunciations to a small JSON file in a place you choose (Downloads, Google Drive), which stays there if you uninstall the app. The import checks the whole file and asks before it replaces anything; a damaged file changes nothing. If a voice in the file is not on the phone, the app says so and uses the default voice. The error log and deck data are not in the file.
- **Error Log:** Errors, crashes, hangs and unexpected app shutdowns are saved with timestamps under **Settings → Error log**, with **Copy log** and **Clear log** buttons for troubleshooting. **Log level** sets how much is recorded: **Off**, **Errors** (the default), **Warnings**, **Info** or **Debug**. The size is limited, and event lines hold card numbers, not card text.
- **Stability Safeguards:** Grades are saved even if another card becomes due while you listen (no repeated cards), a card whose grade can't be saved is buried until tomorrow, AnkiDroid calls time out instead of hanging the session, TTS reconnects if the speech engine dies, and audio focus is handled for calls and navigation prompts.
- **Restricted Control:** Only Anki Drive itself and known media surfaces (Android Auto, system media controls, Bluetooth, Google Assistant) can browse or control the session.

## Steering-Wheel / Android Auto Controls
| State | Control | Action |
| :--- | :--- | :--- |
| **Question** | **Play/Pause** or **Next (`>>`)** | Flip & speak Answer |
| **Question** | **Previous (`<<`)** | Replay Question |
| **Answer** | **Next (`>>`)** | Grade **Good** & advance |
| **Answer** | **Previous (`<<`)** | Grade **Again** & advance |
| **Answer** | **Play/Pause** | Replay what was read last (Answer or Extra) |
| **Answer** | **First custom icon** | **Extra**, then **Next section** if Extra has sections, then **Answer** again (only if the card has Extra text; if not, **Replay**) |
| **Any** | **Custom Icons** | **Replay**, **Skip** (set aside until tomorrow), **Bury**, **Pause**, **Close Anki Drive** |

**Closing at the end of a drive:** press **Close Anki Drive** in Android Auto (it may be under the `⋯` overflow on smaller screens) or **Close** in the phone app. This stops speech, removes the notification and releases the media controls, so a bumped steering-wheel button or Bluetooth reconnecting can't start reviewing again. It stays closed (even after a phone restart) until you pick a deck again in Android Auto or tap **Start** on the phone.

## Setup on Phone
1. Enable **AnkiDroid → Settings → Advanced → Enable AnkiDroid API**.
2. Install the APK from the [latest release](https://github.com/wilkiebear/anki-drive/releases/latest), open **Anki Drive**, and grant AnkiDroid database + notification permissions.
3. In Android Auto settings on your phone, tap **Version** 10 times to unlock Developer Settings, then enable **Unknown sources** under the `⋮` → **Developer settings** menu.
4. Optional: tap **⚙** on the main screen to set speech speed, voices and bracket pitch. Use **Preview voices** to hear the result.

## Building from Source
```bash
./gradlew testDebugUnitTest assembleDebug
```
The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`. It has your own debug key, so it cannot update an app that you installed from the releases page.

To install the app without a build, download the signed release APK from the [latest release](https://github.com/wilkiebear/anki-drive/releases/latest).

### Release builds
`./gradlew assembleRelease` makes `app/build/outputs/apk/release/app-release-unsigned.apk`. No key is necessary for this. To sign the APK on Windows:
```powershell
powershell -ExecutionPolicy Bypass -File tools\release\sign_release.ps1 -Apk app-release-unsigned.apk
```
The script reads the key at `%USERPROFILE%\AndroidKeys\anki-drive-release.jks` (use `-Key` for a different file) and asks for the password. Add `-UpdateFromOldKey` to let the APK update an app that has the old (debug) key, on Android 9 or later.

As an alternative, Gradle can sign the APK. Set `ankiDriveKeystore`, `ankiDriveKeyAlias` and `ankiDriveKeystorePassword` in `~/.gradle/gradle.properties`, or as environment variables with the prefix `ORG_GRADLE_PROJECT_`. Never put a key or a password in this repository.

### Updating the pronunciation list
The bundled list lives in `app/src/main/assets/pronunciations.tsv` and is generated from `tools/lexicon`:
1. Add terms to `tools/lexicon/terms.txt` (and hand-written IPA for anything Wiktionary lacks to `tools/lexicon/manual_ipa.tsv`).
2. Run `pwsh tools/lexicon/fetch_wiktionary.ps1` (needs internet) and then `pwsh tools/lexicon/build_lexicon.ps1`.

Pronunciations marked `wiktionary` come from [Wiktionary](https://en.wiktionary.org) and are licensed under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/); entries marked `manual` were written for this project.

### Equation drawing
Equations are drawn with [RaTeX](https://github.com/erweixin/RaTeX) (MIT licence), which includes the KaTeX fonts. The speech and the one-line text are in `app/src/main/java/com/ankidrive/app/anki/math`.
