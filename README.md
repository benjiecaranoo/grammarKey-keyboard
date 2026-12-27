# GrammarKey — a Grammarly-style keyboard for Android

A full replacement Android keyboard that checks your writing while you type, the way
Grammarly does, but with the grammar engine running **on device**.

*The keyboard is drawn from scratch: a full QWERTY layout with a suggestion strip,
a writing-assistant panel, and wavy underlines that appear inside the app you are
typing in.*

## What it does

| Grammarly feature | GrammarKey |
| --- | --- |
| Red squiggles under errors | Wavy underline drawn inside the host app's text field — red for spelling, blue for grammar/punctuation, purple for style |
| One-tap fix suggestions | Three suggestion chips above the keyboard; tap one to apply the correction in place |
| Full list of issues | The writing-assistant panel lists every detected issue with its fix |
| Tone rewriting | Formal, Friendly, Confident, Concise, Empathetic — works offline, upgraded by AI when a key is configured |
| AI rewrite / shorten / summarize / reply | Available in the panel when an OpenAI-compatible API key is set; the model is picked from the provider's own list |
| Grammar, spelling and clarity checks | 330+ offline rules plus a 390k-word dictionary with edit-distance suggestions |
| Works in every app | It is a real `InputMethodService`, so it works in Messages, WhatsApp, Gmail, docs — anywhere you type |
| Full keyboard feel | Key preview popup, haptics, long-press for accented characters (è é ê ë …), optional number row, editor-aware action key (GO/SEND/SEARCH/DONE), caps-lock indicator |

Extra typing helpers: double-space inserts a full stop, auto-capitalisation after a
sentence, shift-lock by double-tapping shift, clipboard history, long-press backspace
repeats, and an undo stack for every applied fix. Long-pressing a letter opens the
accent picker (à á â ã ä å, é è ê ë, ñ, ç, š …) — drag and release to choose.

## Install

1. Copy `app/build/outputs/apk/debug/app-debug.apk` to your phone and install it
   (you need "install from unknown sources" for the file manager you use).
2. Open **Settings → System → Languages & input → On-screen keyboard → Manage
   keyboards** and enable **GrammarKey Keyboard**.
3. Tap the keyboard switcher (globe icon) while typing and pick **GrammarKey**, or set
   it as the default in the same settings screen.
4. Type. Suggestions appear in the strip above the keys; tap the wand icon for the
   full writing assistant.

Minimum Android version: **Android 7.0 (API 24)**. Target SDK 34 (Android 14).

## AI actions (optional)

Everything except the AI panel works offline. To enable Rewrite, Shorten, Summarize
and Reply:

1. Open GrammarKey from the keyboard's gear icon (or the app's launcher icon).
2. Paste an API key for any OpenAI-compatible endpoint and set the base URL.
3. Tap **Load models from provider**. The app calls `GET {baseUrl}/models` and fills a
   picker with every model your account can use. Choose one, or pick **Custom model…**
   and type the model id yourself — some providers do not expose `/models`.
4. Turn on **Enable AI actions**, then use **Test AI connection** to verify.

Defaults target OpenAI (`https://api.openai.com/v1`); any OpenAI-compatible service
works — OpenAI, Anthropic, Gemini's OpenAI-compatible path, Ollama, LM Studio, vLLM.
The fetched list is cached, so the picker opens instantly next time and survives a
restart.

When AI is off, the tone buttons fall back to the built-in offline rewriter, so the app
never requires a key.

## Run a model inside the app (on-device)

GrammarKey can run the AI actions **inside the app on the phone** — no server, no
account, no data leaving the device. A small GGUF model (llama.cpp) is embedded in the
APK and executes on the CPU.

1. Open the settings screen from the keyboard's gear icon.
2. Scroll to **On-device model** and turn on **Use the on-device model**.
3. Pick a model to download. The smallest, **Qwen2.5 0.5B Instruct** (~400 MB), is the
   quickest to try; **Llama 3.2 3B** is the best quality but wants a recent phone.
   The download shows a percentage and is stored in the app's private folder.
   If you already have a `.gguf` file on the phone, use
   **Import a .gguf file from this phone** instead.
4. Tap **Use** next to the installed model to select it.

The model loads on first use (a second or two) and then stays warm between actions.
Rewrite, Shorten, Summarize and Reply all run through it.

The engines are built from llama.cpp for `arm64-v8a`, `armeabi-v7a` and `x86_64` and
ship in the APK (`libgrammarkey-llama.so`). The model file itself is downloaded after
install so the APK stays small; a 0.5B model needs about 500 MB of free space.

### Also possible: a model server on the same Wi-Fi

The **Local model server** section points GrammarKey at an Ollama or LM Studio
instance — on the phone itself (127.0.0.1:11434) or on a computer on the same
network. It can pull models with `/api/pull`. Use this when the phone is too slow
for on-device inference; the on-device engine takes priority when both are enabled.

## Project layout

```
app/src/main/java/com/mcode/grammarkey/
├── ImeService.kt              # keyboard lifecycle, input, underline painting, fixes
├── ai/AiClient.kt             # OpenAI-compatible chat completions client
├── engine/
│   ├── Analyzer.kt            # runs every check, de-duplicates, locates the sentence
│   ├── GrammarRules.kt        # grammar, punctuation and phrase rules + context rules
│   ├── StyleRules.kt          # passive voice, readability (Flesch / FK grade)
│   ├── ToneRewriter.kt        # offline tone transformations
│   ├── Dictionary.kt          # word list, inflection check, edit-distance suggestions
│   └── Issue.kt               # issue model, categories, tones
├── settings/                  # preferences + settings screen
├── ondevice/                  # llama.cpp engine, model catalog, model downloads
├── ui/                        # custom-drawn keyboard, suggestion strip, action panel
└── util/GrammarUnderlineSpan  # the wavy underline drawn inside the host app

native/
├── llama_jni.cpp              # the JNI bridge to llama.cpp
└── CMakeLists.txt             # builds libgrammarkey-llama.so for every Android ABI
```

The keyboard itself is drawn from scratch on a `Canvas` (`ui/KeyboardView.kt`) — no
legacy `KeyboardView` — so it supports multi-touch, shift/caps-lock state and a
symbols page with full control over the look. Suggestions and fixes are applied by
committing text back through the `InputConnection`, which is how an IME can draw
underlines inside another app's `EditText`.

## Versioning

Every build is stamped, and the app can tell you which one you are running:

- the settings screen shows the version, the build and the version code
- the writing-assistant panel carries the build in its footer, so you can read it
  without leaving the keyboard
- **Check for updates** reads the `VERSION` file at the top of this repository and
  tells you whether a newer build exists — the comparison uses the build stamp,
  which sorts chronologically as text

Every build is stamped:

- `versionName` = `1.0.0-build-<yyyyMMdd-HHmmss>` (e.g. `1.0.0-build-20261225-215000`)
- `versionCode` = the build's epoch seconds, so it always increases — Android accepts
  the upgrade instead of blocking it with "app not installed"
- the produced APK is copied to `app/build/outputs/apk/versioned/GrammarKey-<version>.apk`
  so the file itself identifies the build
- every build also produces zips that carry the same version:
  `app/build/outputs/apk/zip/GrammarKey-keyboard-<version>.zip` for the app,
  `GrammarKey-source-<version>.zip` for the sources, and
  `GrammarKey-keyboard-arm64-<version>.zip` for a single-ABI build
- the version and code are shown in the settings screen and in the keyboard panel
- `VERSION` at the top of the repository holds the latest published build, so the app
  can check for a newer one

## Build from source

```bash
export ANDROID_HOME=/path/to/android-sdk
echo "sdk.dir=$ANDROID_HOME" > local.properties

# the wrapper jar is stored as text, so unpack it once
base64 -d gradle/wrapper/gradle-wrapper.jar.b64 > gradle/wrapper/gradle-wrapper.jar

./gradlew :app:assembleDebug
```

The debug APK lands in `app/build/outputs/apk/debug/app-debug.apk`.

Requirements: JDK 17, Gradle 8.7 (the wrapper fetches it), Android SDK 34 with
build-tools 34.

### Signing

The build signs with a fixed key kept in `keystore/`, so every release of the app can
upgrade the one before it. Android refuses to replace an app signed with a different
certificate — that is what makes an update fail with "App not installed" — so the key
is part of the repository rather than something the machine generates on the fly.

The key is stored as `keystore/grammarkey-debug.keystore.b64` (a keystore is binary, and
binary files do not survive a plain-text repository). The build unpacks it on first
run; to do it by hand:

```bash
base64 -d keystore/grammarkey-debug.keystore.b64 > keystore/grammarkey-debug.keystore
```

Use your own key with `./gradlew :app:assembleDebug -PkeystorePath=/path/to/key.jks
-PkeystorePassword=... -PkeystoreAlias=...`.

### The on-device engine

The AI actions that run *inside* the app need `libgrammarkey-llama.so`, which is
compiled from llama.cpp and is not checked in. Build it once with the Android NDK
(r26), then build the APK as usual:

```bash
./native/build_native.sh --clone   # clones llama.cpp and builds every ABI
./gradlew :app:assembleDebug
```

Without this step the app still builds and every offline feature works — only the
on-device model is missing, and the settings screen says so.

### Packaging a release

```bash
./gradlew :app:zipVersionedApk :app:zipSource
```

Both zips are named after the build they contain. A smaller build for one device
family can be produced with the same version, so either one installs over the other:

```bash
./gradlew :app:zipVersionedApk \
  -Pabis=arm64-v8a -Pvariant=arm64 \
  -PbuildStamp=20261227-130538Z -PversionCode=1798376738
```

## What the offline engine can and cannot do

The rule set is deliberately conservative and explainable — it catches the mistakes
people actually make (missing apostrophes, `there`/`their`/`they're`, subject-verb
agreement, `a`/`an`, double words, `could of`, missing capitalisation, `i`/`I`,
space before punctuation, redundant and wordy phrases, clichés, passive voice) and
flags anything else it is unsure about as a style note rather than a hard error.

It is a heuristic engine, not a language model: it will occasionally flag a valid
sentence, and it does not understand nuance the way a hosted service does. That is
exactly why the AI panel exists — the offline engine gives you instant, private,
free feedback, and the cloud model handles the rewriting you actually want.

## Licence

Personal project, provided as-is.
