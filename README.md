# BeMyEyes — Accessibility Assistant for Blind & Visually Impaired Users

**BeMyEyes** is a native Android accessibility application built in **Java and XML Views** (`com.bemyeyes.app`), designed to help blind and visually impaired users read printed documents, identify nearby objects, manage reminders, trigger emergency SOS calls, and interact with their device through accessible touch and voice workflows.

---

## Key Features

### 1. Smart Reader (Live Guided Document Capture & Main-Content OCR)
- **Intelligent Live Camera Guidance (`DocumentCaptureGuide`)**:
  - Evaluates upright CameraX preview frames (`250 ms` throttled) for lighting, specular glare, focus/blur (Laplacian energy), camera motion stability, 4-corner page boundaries, edge clipping, tilt/skew, and X/Y centering with dead zones and hysteresis.
  - Speaks clear directional instructions (e.g., move left/right/up/down, closer/farther, straighten phone) and announces `"Page ready hai. Capture button dabayein."` only after consecutive-frame stability is confirmed.
  - **Manual Capture Only**: Auto-capture is disabled so the user retains full control.
- **On-Device Preprocessing & OCR (`DocumentPerspectiveWarper`, `SmartReaderManager`)**:
  - Rotates upright, validates post-capture image quality, applies 4-corner perspective correction (`Matrix.setPolyToPoly`) and gentle contrast enhancement, and runs **on-device Google ML Kit Latin Text Recognition**.
- **Deterministic Main-Content Extraction (`DocumentLayoutEngine`)**:
  - Separates **Main Content** (genuine headings, body paragraphs, numbered/bulleted lists) from **Page Metadata & Non-Content** (running headers, book titles, page numbers, footers, ISBN/copyright notices, footnotes, watermarks, marginalia).
  - Supports multi-column (LTR/RTL) reading order, hyphenated word reconnection, and cross-page repeated header/footer filtering across successive pages.
- **Accessible Touch Controls**: `Capture Document`, `Read Main`, `Read Full`, `Pause / Resume`, `Repeat Paragraph`, `Stop Reading`, `Previous Paragraph`, `Next Paragraph`, `Clear Text`, `Flashlight`, and `Back`.

### 2. Object Detection (On-Device & Button-Only)
- Runs **100% on-device** using **TensorFlow Lite Task Vision (`EfficientDet-Lite2` / `EfficientDet-Lite0`)** and **ML Kit Object Detection** (`ObjectDetectionAnalyzer`, `TfLiteObjectDetector`, `ObjectDetectorBackend`).
- Estimates spatial direction (`left`, `center`, `right`), dominant color (`ColorClassifier`), and synthesizes non-repetitive scene descriptions (`SceneUnderstandingEngine`) with quiet tracking (`ObjectOverlayView`).
- Operates completely via accessible screen buttons (`Start/Stop Detection`, `Scan Scene`, `Repeat Description`, `Clear`, `Flashlight`, `Back`) without microphone/speech-loop interference.

### 3. Accessible Navigation (`AccessibleButtonHandler`)
- **TalkBack OFF**: 1st tap announces the button title and description; 2nd tap on the same button within a 4-second window interrupts speech and activates immediately.
- **TalkBack ON**: Integrates with Android `AccessibilityManager` touch exploration so standard TalkBack double-tap activates immediately without extra taps.

### 4. Voice Assistant & Local/Optional Cloud AI
- Supports `SpeechRecognizer` (`SpeechManager`), `TextToSpeech` (`TtsManager`), command routing (`CommandProcessor`), and wake-word service (`WakeWordService`, `WakeWordDetector`).
- Includes on-device LLM inference support via `llama.cpp` JNI (`LlamaEngine`, `LocalAiManager`, `ModelDownloadManager`) and configurable provider routing (`AiProviderManager`, `GeminiAiProvider`, `GroqAiProvider`).

### 5. Emergency SOS
- Large tactile **2-second press-and-hold** SOS trigger with vibration countdown ticks (`EmergencyActivity`, `EmergencyManager`), spoken verification of saved trusted contacts, and direct cellular dialer / Android safety settings integration.

### 6. Voice Reminders
- Create, list, complete, and schedule reminders locally (`RemindersActivity`, `ReminderManager`, `ReminderItem`, `ReminderReceiver`).

### 7. Custom Data Structures (`dsa/`)
- `CustomQueue`, `CustomStack`, and `CustomTrie` integrated into navigation history, command matching, and playback workflows.

---

## Architecture & Project Structure

```text
app/src/main/
├── assets/models/
│   ├── detection/              # efficientdet_lite0.tflite, efficientdet_lite2.tflite
│   └── ocr/                    # ONNX OCR assets
├── cpp/                        # CMakeLists.txt & llama-android.cpp (JNI for llama.cpp)
├── java/com/bemyeyes/app/
│   ├── accessibility/          # BeMyEyesAccessibilityService, BeMyEyesNotificationListener
│   ├── activities/             # MainActivity, ReaderActivity, ObjectDetectionActivity,
│   │                           # EmergencyActivity, RemindersActivity, VoiceAssistantActivity,
│   │                           # SettingsActivity, HistoryActivity
│   ├── ai/                     # LlamaEngine, LocalAiManager, AiProviderManager, providers
│   ├── camera/                 # CameraHelper (shared lifecycle-aware CameraX controller)
│   ├── detection/              # TFLite & ML Kit detectors, SceneUnderstandingEngine, overlay
│   ├── dsa/                    # CustomQueue, CustomStack, CustomTrie
│   ├── emergency/              # EmergencyManager
│   ├── ocr/                    # DocumentCaptureGuide, DocumentPerspectiveWarper,
│   │                           # DocumentLayoutEngine, SmartReaderManager, TextRepeatFilter
│   ├── reminders/              # ReminderItem, ReminderManager, ReminderReceiver
│   ├── ui/                     # WaveformView
│   ├── utils/                  # AccessibleButtonHandler, ContactResolver, NavigationStackManager
│   └── voice/                  # SpeechManager, TtsManager, CommandProcessor, WakeWordService
└── res/                        # XML layouts, drawables, values, accessibility configs
```

---

## Tech Stack

| Component | Technology |
| :--- | :--- |
| **Language & UI** | Java 11 + XML Views (`AppCompat`, `Material Components`, `ConstraintLayout`) |
| **Camera** | AndroidX CameraX (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`) |
| **Document OCR** | Google ML Kit Text Recognition (On-Device Latin) |
| **Object Detection** | TensorFlow Lite Task Vision (`0.4.4`) + Google ML Kit Object Detection |
| **Local LLM Runtime** | `llama.cpp` via Android NDK (`arm64-v8a`, C++17, CMake `3.22.1`) |
| **Speech** | Android `SpeechRecognizer` & `TextToSpeech` |
| **Min / Target SDK** | API 26 (Android 8.0) / API 36 (tested on Android 13, MediaTek Helio G90, ARM64) |

---

## Setup & Build Instructions

### Prerequisites
- **Android Studio** (Ladybug or newer) with **Android SDK** and **NDK `26.1.10909125`** + **CMake `3.22.1`**
- **JDK 11+**
- Physical Android device (`arm64-v8a`) recommended for camera, TTS, and accessibility testing

### 1. Clone the Repository
```bash
git clone https://github.com/Ayesha-583/Bemyeyes.git
cd Bemyeyes
```

### 2. Configure `local.properties`
Create or verify `local.properties` in the project root (excluded from Git via `.gitignore`):
```properties
sdk.dir=C:\\Users\\<YourUser>\\AppData\\Local\\Android\\Sdk
# Optional keys for Voice Assistant cloud fallback (not used by Smart Reader or Object Detection):
# gemini.api.key=YOUR_GEMINI_KEY
# groq.api.key=YOUR_GROQ_KEY
```

### 3. Build & Run Unit Tests
```bash
# Run unit tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug

# Install on connected Android device
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Privacy, Safety & Limitations

- **On-Device Vision Processing**: Smart Reader (camera frames, captured documents, OCR text) and Object Detection run **100% locally on the device** with zero cloud uploads.
- **No Hallucinated Document Text**: Smart Reader uses deterministic geometric and structural layout classification rather than generative AI, ensuring only verified OCR text is spoken.
- **Assistive Companion Notice**: BeMyEyes is an assistive tool and is **not** a certified mobility aid, medical device, or guaranteed emergency dispatch system. Users should continue relying on a white cane, guide dog, or other mobility support for navigation.
#   n u r a - a i  
 