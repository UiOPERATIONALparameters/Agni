# Agni

**Android AI agent. Cloud + local LLMs. Bring your own API key + base URL. Accessibility-driven multi-step phone automation.**

Agni is an open-source Android app that controls your phone via the AccessibilityService — it reads the on-screen UI, taps buttons, types text, and navigates apps to complete tasks you describe in plain English. Bring any OpenAI-compatible LLM provider (OpenAI, OpenRouter, DeepSeek, Groq, Mistral, Qwen, Doubao, local Ollama, llama.cpp server, LM Studio, …) — just enter a base URL + API key + model name.

Inspired by ByteDance's **Doubao AI Phone** (the "Daubao phone chinese" that started this project) and its **Obric** assistant — but as a standalone, sideloadable APK that runs on any Android 13+ device.

> ⚠️ **Honest trade-off**: Doubao uses three ZTE platform-signature permissions (`READ_FRAME_BUFFER`, `CAPTURE_SECURE_VIDEO_OUTPUT`, `INJECT_EVENTS`) and a headless `VirtualDisplay` to run truly in background while you use the phone normally. A regular APK cannot obtain these. Agni therefore runs **foreground-modal** — it brings the target app forward to tap it. Everything else — multi-step planning, vision, fast loop, BYO-key, safety guards — is fully achievable and implemented here.

## Download

Grab the latest APK from **[Releases](https://github.com/UiOPERATIONALparameters/Agni/releases)**:
- `app-release.apk` — recommended, minified, optimized
- `app-debug.apk` — debug build with `.debug` applicationId suffix

## Requirements

- Android **13+** (API 33) — required for `AccessibilityServiceInfo` screenshot capability
- An LLM provider account (OpenAI, OpenRouter, DeepSeek, Groq, Mistral, Qwen, Doubao, etc.) OR a local model server (Ollama, llama.cpp, MLC-LLM, LM Studio)

## Install

1. Download `app-release.apk` to your Android phone
2. Open it from your Files app → tap "Install" → allow "install unknown apps" for your file browser
3. Open Agni and follow the onboarding flow

### Android 14+ extra step ("Restricted Settings")

On Android 14+, sideloaded apps cannot enable accessibility by default. After install:

1. Long-press **Agni** in Settings → App info
2. Tap the **⋮** menu (top right)
3. Tap **"Allow restricted settings"**
4. Go back, open Agni, and enable accessibility

## How it works

```
User types: "Reply to the last WhatsApp message with 'ok'"
                    ↓
   Agni opens WhatsApp (via AccessibilityService.openApp)
                    ↓
   ┌─── Agent loop (up to 25 steps) ───────────────────┐
   │ 1. Snapshot: UI tree + screenshot                  │
   │ 2. Compress screenshot to ~100 KB JPEG             │
   │ 3. POST to your LLM provider /chat/completions     │
   │    with system prompt + numbered UI tree + image   │
   │ 4. Parse JSON action: {action, element_id, ...}    │
   │ 5. Safety guard: low confidence → halt & ask user  │
   │ 6. Execute: tap / type / swipe / open_app / stop   │
   │ 7. Wait ~800ms, re-screenshot, loop                │
   └────────────────────────────────────────────────────┘
                    ↓
   Final action: {"action":"stop","result":"Done"}
                    ↓
   Agni returns control to you, logs the task in History
```

## Privacy

- Your API key is encrypted at rest with AES-256-GCM via AndroidKeyStore (see [`KeystoreSecretBox`](app/src/main/java/com/agni/agent/core/security/KeystoreSecretBox.kt))
- When using a **cloud** LLM, screenshots of your screen are sent to that provider to figure out what to tap. Agni includes a regex PII redactor (OTP, email, phone, card numbers) but you should still be cautious with banking/2FA apps
- When using a **local** LLM (Ollama, llama.cpp, MLC-LLM), screenshots never leave your phone
- No telemetry. No analytics. No data leaves your phone except the LLM API calls you authorize.

## Architecture

```
com.agni.agent/
├── AgniApp.kt                  ← Application class + notification channels
├── ui/                         ← Jetpack Compose UI
│   ├── MainActivity            ← Single activity
│   ├── theme/                  ← Japanese-inspired warm-neutral palette
│   ├── screens/
│   │   ├── onboarding/         ← 6-page first-run flow
│   │   ├── chat/               ← Main task entry
│   │   ├── running/            ← Live task view (screenshot + log)
│   │   ├── providers/          ← BYO API key + base URL + presets
│   │   └── history/            ← Past tasks + token usage stats
│   └── components/             ← Reusable UI bits
├── core/
│   ├── accessibility/          ← AgentAccessibilityService (eyes + hands)
│   ├── agent/                  ← AgentEngine + ActionExecutor + PromptBuilder
│   ├── llm/                    ← LlmProvider + OpenAiCompatProvider + VisionEncoder
│   ├── runtime/                ← AgentForegroundService (specialUse type)
│   ├── security/               ← KeystoreSecretBox + PiiRedactor
│   └── storage/                ← Room: providers, tasks, memories, usage
└── di/                         ← Hilt modules
```

### Action protocol

The LLM is instructed (see [`PromptBuilder.SYSTEM_PROMPT`](app/src/main/java/com/agni/agent/core/agent/PromptBuilder.kt)) to reply with one JSON object per step:

```json
{
  "thought": "I see the WeChat conversation list. The most recent chat is '张三'. I'll tap it.",
  "action": "tap",
  "element_id": 12,
  "wait_after_ms": 800,
  "confidence": 0.92
}
```

Actions supported: `tap`, `long_press`, `swipe`, `scroll_down`, `scroll_up`, `type_text`, `press_back`, `press_home`, `press_recent`, `open_app`, `wait`, `stop`, `ask_user`, `take_screenshot`.

### Action Guard (inspired by Doubao)

Before executing any `tap`, Agni records the top Activity. If it has changed by the time the tap is about to fire (e.g. an ad popped up), the action is skipped and the agent re-plans. This prevents tapping stale buttons. *(Planned for v0.2 — not yet implemented in v0.1.)*

## Why sideload only?

Google Play's accessibility policy explicitly states:

> *"Any use of the Accessibility API that enables an app to autonomously initiate, plan, and execute actions or decisions is strictly prohibited."*

General assistants are excluded from the accessibility-tool exemption. Therefore Agni is distributed via GitHub Releases + F-Droid (planned). **Sideload only.**

## Comparison with the Doubao AI Phone

| Capability | Doubao (ZTE nubia M153) | Agni (this APK) |
|---|---|---|
| Tap UI elements | `INJECT_EVENTS` (platform-signed, undetectable) | `dispatchGesture` (indistinguishable from real touch, but uses accessibility) |
| Read UI tree | `READ_FRAME_BUFFER` (GPU frame-buffer) | `AccessibilityNodeInfo` tree |
| Screenshot | `READ_FRAME_BUFFER` (silent, includes `FLAG_SECURE`) | `AccessibilityService.takeScreenshot()` (silent, honors `FLAG_SECURE`) |
| Background execution | Headless `VirtualDisplay` (true parallel) | Foreground-modal (target app must be forward) |
| LLM | UI-TARS-2 (closed, ByteDance cloud) | Any OpenAI-compatible (BYO key + base URL) |
| Multi-step planning | ReAct + System-1/System-2 | ReAct-style loop with safety guard |
| Vision | Yes (UI-TARS-2 has 532M vision encoder) | Yes (screenshot JPEG sent to LLM) |
| Skill caching | Yes (memory module) | Planned for v0.2 |
| Distribution | Preinstalled on ZTE nubia M153 | GitHub Releases sideload |
| Source | Closed | Open source (Apache-2.0) |

## Build from source

```bash
git clone https://github.com/UiOPERATIONALparameters/Agni.git
cd Agni
./gradlew assembleDebug       # → app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease     # → app/build/outputs/apk/release/app-release.apk
```

Requirements: JDK 17, Android SDK 35 (Build-Tools 34+).

## Roadmap

- **v0.1.0** (current): MVP — walking skeleton, BYO key, accessibility + agent loop + cloud VLM
- **v0.2.0**: Action Guard (Activity-change detection), on-device OCR (ML Kit) for canvas/game screens, voice input
- **v0.3.0**: Skill library (named reusable action sequences), per-app memory
- **v0.4.0**: Shizuku integration (precise `input tap` for power users), on-device LLM (llama.cpp + Qwen2.5 1.5B) for fully offline mode
- **v0.5.0**: F-Droid submission

See [`RESEARCH_AND_PLAN.md`](https://github.com/UiOPERATIONALparameters/Agni/blob/main/docs/RESEARCH_AND_PLAN.md) for the full design document.

## License

Apache-2.0 — see [`LICENSE`](LICENSE).

## Acknowledgments

- **ByteDance UI-TARS** — the foundation model behind Doubao, open-sourced at [bytedance/ui-tars](https://github.com/bytedance/ui-tars)
- **Mobile-Agent** ([X-PLUG/MobileAgent](https://github.com/X-PLUG/MobileAgent)) — multi-agent framework patterns
- **AppAgent** ([TencentQQGYLab/AppAgent](https://github.com/TencentQQGYLab/AppAgent)) — grid-overlay tapping scheme
- **Droidrun / mobile-use** — accessibility-tree extraction patterns
- **OPPO X-OmniClaw** — the only production-quality open-source Kotlin clone of the Doubao pattern
