# Nura — AI-Powered Visual & Voice Assistance for Android

<p align="center">
  <strong>See More. Understand More. Live More Independently.</strong>
</p>

<p align="center">
  <img alt="Platform" src="https://img.shields.io/badge/Platform-Android%20(API%2026%2B)-1B7A43?style=for-the-badge&logo=android&logoColor=white" />
  <img alt="Language" src="https://img.shields.io/badge/Language-Java%2011%20%2B%20XML-0B3D2E?style=for-the-badge" />
  <img alt="AI" src="https://img.shields.io/badge/On--Device%20AI-ML%20Kit%20%7C%20TFLite%20%7C%20llama.cpp-2E9E5B?style=for-the-badge" />
  <img alt="Voice" src="https://img.shields.io/badge/Voice-Urdu%20%26%20English-4CAF50?style=for-the-badge" />
</p>

---

## Overview

**Nura** is an accessibility-first native Android application built in **Java + XML** to empower blind and visually impaired users with real-time scene understanding, intelligent document reading, bilingual voice assistance (English & Urdu), offline Pakistani Urdu voice guidance, emergency SOS, and local document history.

Designed with a high-contrast **Dark Green & Light Green** accessible interface, **Nura** supports both **TalkBack** and a custom **two-tap explore-then-activate** interaction model (first tap announces the control; second tap within 2.5 seconds activates it).

---

## Key Features

- **Smart Reader (On-Device OCR & Layout Engine)**
  - Real-time camera guidance for page alignment, blur, lighting, and stability.
  - Pure on-device Latin text recognition using **Google ML Kit** and perspective correction.
  - Geometric layout analysis separates **headings, main paragraphs, and lists** while filtering out running headers, footers, and page numbers.
  - Verbatim paragraph-by-paragraph playback (`Read Main`, `Read Full`, `Pause/Resume`, `Repeat`, `Previous`, `Next`).

- **Object Detection & Scene Understanding**
  - Real-time object detection powered by **TensorFlow Lite** & **ML Kit** with bounding-box overlay.
  - Spatial zone grouping (**Left / Center / Right**) and duplicate-announcement cooldown filtering.
  - On-demand **Scan Scene** narration in Urdu and English.

- **Voice Assistant & `"Nura"` Wake Word**
  - Background wake-word listener triggered by **"Nura"** (including phonetic and Urdu script variants).
  - Hybrid conversational pipeline supporting **Gemini**, **Groq**, and on-device **Qwen 2.5 1.5B (`llama.cpp` JNI)**.
  - Accessible contact lookup, app launching, and system navigation.

- **History & Saved Documents**
  - Automatic local persistence of scanned Smart Reader pages and Object Detection scene summaries.
  - Search by keyword, filter by category (`All`, `Documents`, `Scenes`), read aloud, or delete individual/all records.

- **Emergency SOS & Voice Reminders**
  - High-contrast **Emergency SOS** screen with configurable emergency contact and quick-trigger support.
  - Local **Voice Reminders** scheduling with `AlarmManager` and notification alerts.

- **Hybrid Urdu & English Voice Pipeline**
  - Bundled offline **Pakistani Urdu (`ur-PK-AsadNeural`)** audio clips for instant, zero-latency menu and button feedback.
  - Optional **ElevenLabs** integration with local MP3 caching and automatic fallback to Android's built-in `TextToSpeech`.

---

## Data Structures & Algorithms (DSA)

Nura implements core data structures from scratch (without `java.util` collection wrappers) alongside real-time algorithms:

| Component | Data Structure / Algorithm | Where Used | Complexity |
| :--- | :--- | :--- | :--- |
| `CustomQueue<T>` | Circular Array Queue (FIFO) with dynamic resizing | `TtsManager` speech & audio playback queue | `O(1)` amortized enqueue, `O(1)` dequeue |
| `CustomStack<T>` | Dynamic Resizing Array Stack (LIFO) | `NavigationStackManager` screen history | `O(1)` amortized push, `O(1)` pop |
| `CustomTrie` | Prefix Tree using Left-Child Right-Sibling (LCRS) nodes | `CommandProcessor` & `ContactResolver` | `O(L)` insert/search, `O(P)` prefix match |
| `DocumentLayoutEngine` | Coordinate Sorting (`TimSort`) & Median Line-Height | Smart Reader reading-order & column parsing | `O(N log N)` |
| `TextRepeatFilter` | `HashSet` Jaccard Similarity (`\|A ∩ B\| / \|A ∪ B\|`) | Duplicate scanned page detection | `O(W)` per page |
| `ObjectAnnouncementFilter` | `HashMap` timestamp cooldowns & zone grouping | Preventing repetitive object speech | `O(1)` average lookup |
| `TtsManager` / Cache | SHA-256 Hash Indexing | Instant offline `.mp3` asset/cache lookup | `O(1)` file lookup |

---

## Tech Stack

- **Language:** Java 11, XML Views, C/C++ (NDK / JNI for `llama.cpp`)
- **Build System:** Gradle (Android Gradle Plugin, `minSdk 26`, `targetSdk 36`)
- **Vision & OCR:** CameraX, Google ML Kit Text Recognition, TensorFlow Lite
- **AI & Speech:** `llama.cpp`, Gemini API, Groq API, Android `SpeechRecognizer`, `TextToSpeech`, `MediaPlayer`
- **UI:** Material Components, `ConstraintLayout`, `RecyclerView`

---

## Getting Started

### 1. Clone the Repository
```bash
git clone https://github.com/muhammad-exe/nura-ai.git
cd nura-ai
```

### 2. Optional API Configuration
Create or edit `local.properties` in the project root if you want to enable cloud AI providers:
```properties
gemini.api.key=YOUR_GEMINI_API_KEY
groq.api.key=YOUR_GROQ_API_KEY
```

### 3. Build & Run
Open the project in **Android Studio** or build from the command line:
```bash
./gradlew assembleDebug
```
The generated APK will be located at:
```text
app/build/outputs/apk/debug/app-debug.apk
```

---

## Project Structure

```text
app/src/main/
├── assets/
│   ├── models/          # On-device TFLite / OCR assets
│   └── urdu_voice/      # Offline Pakistani Urdu audio clips
├── cpp/                 # Native JNI bridge for llama.cpp
├── java/com/bemyeyes/app/
│   ├── accessibility/   # Accessibility & notification listeners
│   ├── activities/      # MainActivity, Reader, Detection, History, Settings, SOS, Reminders
│   ├── ai/              # Local llama.cpp, Gemini, Groq, model download manager
│   ├── camera/          # CameraX helper
│   ├── detection/       # TFLite & ML Kit object detection + scene understanding
│   ├── dsa/             # CustomQueue, CustomStack, CustomTrie
│   ├── emergency/       # Emergency SOS manager
│   ├── ocr/             # SmartReaderManager, DocumentLayoutEngine, capture guidance
│   ├── reminders/       # ReminderManager & AlarmManager receiver
│   ├── utils/           # AccessibleButtonHandler, HistoryManager, ContactResolver, NavigationStackManager
│   └── voice/           # TtsManager, SpeechManager, WakeWordDetector, WakeWordService, CommandProcessor
└── res/                 # Dark/Light Green layouts, drawables, adaptive icons, strings
```

---

## License

This project is developed for academic and accessibility research purposes.
