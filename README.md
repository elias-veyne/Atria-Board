# Atria Board

Atria Board is a privacy-first custom Android keyboard (IME) built with Kotlin. It focuses on a clean, fast typing experience with no microphone, no autocorrect, and no network access.

## M1 features
- Custom InputMethodService (`AtriaImeService`) registered as a system keyboard
- Gboard-inspired layout built with custom Views (no Compose in the keyboard view for speed)
- Suggestion strip (placeholder slots, no mic icon)
- QWERTY letter layout with long-press digit commits on the top row
- Shift (tap), Caps lock (double-tap), backspace (tap + hold-to-repeat)
- `?123` / `=\<` symbol pages (numbers, operators, currency, brackets, math symbols)
- Comma key with a 1-second hold placeholder for a future media panel
- Font switcher key (tap cycles imported fonts, long-press opens font picker)
- Spacebar label shows the active font name
- Enter key adapts to `EditorInfo.imeOptions` (Send/Go/Search/Done/Next/Enter)
- Key preview popup and simple haptic feedback
- Sentence-start auto-capitalization only when the input field requests it
- Font import via SAF (`.ttf`, `.otf`, and `.zip` font packs), validated by loading a `Typeface` before acceptance, stored in app-private storage, and applied only to the keyboard UI (not to app text)
- Zip import extracts only `.ttf`/`.otf` entries at any depth, protects against zip-slip, enforces size limits, and offers a multi-select preview picker
- Font management screen: preview each font in its own typeface, set active, rename, delete; active selection syncs live to the running IME

## Privacy
- No `RECORD_AUDIO` permission
- No microphone code
- No `INTERNET` permission in M1
- Imported fonts and preferences stay on-device

## Project structure
- `app/src/main/java/com/atria/board/ime/` — IME service
- `app/src/main/java/com/atria/board/keyboard/` — keyboard layout/models/views
- `app/src/main/java/com/atria/board/font/` — font import, persistence, caching
- `app/src/main/java/com/atria/board/settings/` — onboarding/settings (Compose)
- `app/src/main/java/com/atria/board/theme/` — theme stub/model

## Build
Requirements:
- JDK 17
- Android SDK (API 35)

Build the debug APK:

```bash
./gradlew assembleDebug
```

The APK will be at:

```
app/build/outputs/apk/debug/app-debug.apk
```

## Install & enable
1. Install the APK on your Android device (sideload).
2. Open **Atria Board**.
3. Tap **Open input method settings** and enable **Atria Board**.
4. Tap **Choose keyboard** and select **Atria Board**.
5. (Optional) Tap **Import font** to import a `.ttf` or `.otf` file. The font applies only to the keyboard's own UI.

## Notes
- Autocorrect is intentionally not included.
- The keyboard view is implemented with custom Android Views for low-latency key handling.
