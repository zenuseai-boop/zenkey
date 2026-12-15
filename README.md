<p align="center"><img src="docs/icon.png" width="160" alt="PrismKey icon"></p>

# PrismKey (Android)

A floating **Glassmorphism** Android keyboard built with **Kotlin + Jetpack Compose**, featuring English & Myanmar Unicode layouts and daily productivity tools.

## How to Build APK via GitHub Actions
1. Unzip `PrismKey-Android.zip` and upload all files (including the `.github` folder) to your GitHub repository's `main` branch.
2. Open the **Actions** tab on GitHub — **Build PrismKey APK** runs automatically.
3. Download **PrismKey-APK** from the Artifacts section and install `app-debug.apk`.

## Design & Controls (v1.1)
- Keyboard UI follows the glass mockup: AI badge, Text Preview pill (EN⇄MM), suggestion chips + emoji, shortcut row, round glass keys, glowing shift, drag handle.
- Open the **PrismKey** app → live preview + controls: width, key height, key spacing, roundness, text size, one-handed Left/Center/Right, bottom margin, theme (Smoke/Light/Night), glass opacity, background blur, show/hide rows, haptic strength, click sound.
- Mic button uses the system speech recogniser (EN / my-MM).

## v1.3 changes
- Keyboard window is fully transparent (no grey frame); in Floating mode only the glass panel and drag handle take touches.
- Glass look re-tuned to the mockup (rim light, milky keys, darker function keys, pastel shift key, AI badge).
- New app icon layers (no dark box around the keyboard).
- Myanmar layout follows the Gboard-style 10/10/10/8 layout with a second (shift) page.
- Shift: tap = next letter only, double tap = caps lock, tap again = off.
- Window blur removed (it blurred the whole strip and created the frame).

## v1.6 changes
- Pressed key: no white glow / no side glow, text stays white (soft white veil only).
- Keys fire on finger-down (like Gboard) instead of on release; per-key animations and shadows removed.
- Myanmar layout is 3 rows like English. The old 4th row (ဈ ဝ ဋ ... and the ၁၂၃ digit row) and the ၊ ။ bottom keys are gone from the main page.
- "?၁၂၃" opens its own separate Myanmar layout (digits, extra letters, ၊ ။ ? ! . , :). Its left key cycles 1/3 -> 2/3 (English symbols) -> 3/3 -> 1/3.
- Typing speed: key grid is no longer recomposed on every keystroke, preview/suggestions are debounced, vibrator cached.
- CI now builds both Debug and Release (R8). Install the **PrismKey-APK-release-FAST** artifact for the smoothest typing.

## v1.7 changes
- Glass keys redrawn after the reference render: frosted disc, crisp + feathered rim light (bright top-left / bottom-right, dim between), no uniform white outline.
- Shift / return: iridescent violet -> periwinkle -> mint, soft aura, thin charcoal rounded arrow.
- Space bar shows "space" in Myanmar mode too.
- Real glass blur behind the keyboard (Android 12+, needs cross-window blur). New slider: Appearance -> Glass blur (0 = off).

## v1.32 changes (Offline Burmese MSpeech Integration)
- **100% Offline Burmese Voice-to-Text**: Powered by MSpeech Lite (`speech.ort`) + Silero VAD (`silero_vad_16k_op15.onnx`) via ONNX Runtime — speak in Burmese hands-free with live draft previews and automatic pause-to-commit text insertion, zero internet required.
- **Voice Smart Spacing & One-Tap Undo**: Automatically inserts spacing cleanly between English and Burmese text; tap **`↺ ဖျက်`** in the Voice Panel or press **Backspace** right after voice typing to undo the entire last spoken phrase.
- **55,000+ Myanmar Dictionary & Next-Word Predictions**: Integrated MBoard's sorted `BurmeseWords.txt`, `conversational.txt`, `BurmeseNextWords.tsv`, `EnglishNextWords.tsv`, `EnglishSpelling.txt`, and `contractions.txt` into `WordEngine` (loaded asynchronously off the main thread).
- **Burmese-Digit Inline Calculator**: Supports Burmese numerals in inline expressions (e.g., `၁၅၀၀+၅၀၀=` → `၂,၀၀၀`, `၃×4=` → `၁၂`) alongside ASCII math.
- **PrismKey UI & Themes Preserved**: Kept PrismKey's Glass/Mochi themes, key layouts, floating game overlay, hardware-blurred clipboard popup, and Voice Changer completely intact.
