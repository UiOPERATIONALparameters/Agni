# Doubao-Phone Replication Project — Master Research & Build Plan

> Compiled from four parallel deep-research agents (Daubao identification, Android feasibility, open-source survey, LLM gateway survey).
> Source artifacts: `/home/z/ai_phone_research/REPORT.md`, `/home/z/research/FEASIBILITY_REPORT.md`, `/home/z/my-project/LLM_GATEWAY_BYOK_RESEARCH.md`, plus the inline open-source survey (42 projects).

---

## 1. What the user is actually talking about

The "Daubao phone chinese" is **ByteDance's Doubao AI Phone** (豆包手机) — specifically the **ZTE nubia M153** running the custom **"Obric" Android OS** with the **Doubao Mobile Assistant (豆包手机助手)** preinstalled. Launched **December 1, 2025** at RMB 3,499. Western analysts (Asia Society, Jan 2026) called it the **"DeepSeek moment in hardware."**

"Daubao" = "Doubao" (豆包) = ByteDance's flagship consumer LLM. The phone is the first mass-market device where the AI agent has **system-level control** over the phone, not just chat.

Companion candidates that also fit the user's description:
- **Honor Magic7 YOYO Agent** (MagicOS 9.0, Oct 2024) — also does multi-step task automation
- **OPPO X-OmniClaw** (open-sourced May 2026) — the only open-source clone

---

## 2. How Doubao's AI agent actually works (the technical moat)

### 2.1 The "God Permissions" (cannot be replicated by a normal APK)
Doubao does **NOT** use Android's public `AccessibilityService` API. Instead it uses three **platform-signature** permissions:
- `READ_FRAME_BUFFER` — direct GPU frame-buffer read (instant, silent, no consent dialog)
- `CAPTURE_SECURE_VIDEO_OUTPUT` — can capture `FLAG_SECURE` content (it voluntarily honors the flag)
- `INJECT_EVENTS` — injects `MotionEvent`/`KeyEvent` directly into `InputManager` (indistinguishable from real touches, undetectable by app-side anti-bot)

These permissions require **ZTE's platform signing key** — only the OEM can grant them. This is exactly why ByteDance partnered with ZTE rather than shipping a standalone APK.

### 2.2 The "VirtualDisplay" trick (background execution mechanism)
The agent creates a **second headless Android display** via `VirtualDisplay`:
- Owner: `com.obric.autoaction`
- Same resolution as physical screen, brightness=0, `FLAG_TRUSTED | FLAG_ALWAYS_UNLOCKED | FLAG_OWN_FOCUS`
- Target apps render onto Display 99 while the user uses Display 0 normally
- Input events are injected into the virtual display's `InputChannel`

This is **display + input isolation at the Android Framework level**. The user can play a game on the real screen while the agent orders coffee on the parallel virtual screen. **A regular APK cannot do this.**

### 2.3 The cloud-edge action loop (~3–5 second cycle)
```
t0  screenshot → compress ~8 MB → ~240 KB JPEG
    POST ofa.obriccloud.com/auto_action/api/task/inference
    (payload: screenshot + context + device params + location + version)
    Cloud VLM (UI-TARS-2) returns ~1 KB JSON action:
        {action:"click", target:{x,y}, reason, confidence}
t1  execute action via INJECT_EVENTS into InputManager
t2  re-screenshot for feedback, loop until action_type=="stop"
```
- mTLS bidirectional auth; client private key protected by TEE
- Atomic ops: `OpClickUI`, `OpTypeText`, `OpSwipeUI`, `OpScrollWheelAction`, `OpOpenApp`, `call_user`, `clarify`, `take_notes`, `stop`
- `OpClickUI` has an Action Guard: records the top Activity at t0, skips the click if it has changed by t1' (so the agent won't tap a stale button)

### 2.4 The foundation model
- **UI-TARS-2** (closed-source mobile-optimized variant) — released Sep 2025
- Architecture: **532M vision encoder + 23B MoE LLM**
- Open-source sibling: **UI-TARS-1.5-7B** (Apache-2.0, 11.1k stars, https://github.com/bytedance/ui-tars)
- Four core capabilities: Perception, Action, Reasoning (System-1 + System-2), Memory
- Benchmarks: AndroidWorld 64.2 (beats OpenAI CUA, Claude 3.7)
- Two modes: Standard (fast, naive simulation) vs Pro (deep reasoning + tool use)

### 2.5 Obric multi-process architecture
- `com.obric.assistantaiagent` — interaction layer (UI, voice)
- `com.obric.aikernel` — on-device TFLite model loading/inference
- `com.obric.autoaction` — headless platform-signed execution service (the agent itself)
- `MemoryData` — long/short-term memory
- `AIVoiceService` — ASR + TTS
- Execution chain: `AutoOperateTask → AOSession → AOAgent / AOStep → Action / Operation`

---

## 3. Realistic replication levels for a standalone APK

| Level | Stack | Effort | What you give up |
|---|---|---|---|
| **L1** | ADB (PC) + UI-TARS-1.5-7B or AutoGLM-Phone-9B (cloud) | 1 day | Requires a host PC; not standalone |
| **L2** | APK + AccessibilityService + MediaProjection + cloud VLM | 1–2 weeks (MVP) | Detectable by apps; persistent notification; agent must bring target app to foreground |
| **L3** | Clone OPPO-Mente-Lab/X-OmniClaw (Kotlin) — hybrid grounding + behavior cloning + skill caching | 2–4 weeks | Best open-source starting point; ~80% of Doubao |
| **L4** | OEM partnership for platform signature + VirtualDisplay + INJECT_EVENTS | 6+ months, BD-gated | The true Doubao approach |

**Recommendation: ship L2 first, evolve toward L3.** L2 gives the user a real, working, sideloaded APK that can autonomously drive any app on their phone via cloud VLM (their own API key). L3 adds skill caching and behavior cloning later. L4 is out of reach without an OEM deal — be transparent with the user about this.

---

## 4. Android feasibility verdict

**Feasible as a sideloaded APK. NOT feasible via Google Play.**

The binding constraint is *distribution policy*, not technology. Every API needed already exists and is battle-tested.

### 4.1 AccessibilityService — the primary control engine ✅
- "God-mode" UI access: `AccessibilityNodeInfo` tree across all windows
- `performAction()` — click/scroll/`ACTION_SET_TEXT`
- `dispatchGesture()` — taps/swipes indistinguishable from real touches, even on permission dialogs
- `takeScreenshot()` (Android 11+, silent, no consent)
- `TYPE_ACCESSIBILITY_OVERLAY` — floats above everything, no `SYSTEM_ALERT_WINDOW` needed
- Must be user-enabled in Settings → Accessibility → [our app] → On
- Tasker/AutoInput & MacroDroid use exactly this pattern at scale

### 4.2 Shizuku (optional power-user enhancement) ✅
- Runs an ADB-privileged process; apps bind via IBinder
- Grants access to system/hidden APIs, `UiAutomator`, `input tap` shell — **no root**
- One-time wireless-ADB setup; dies on reboot (acceptable for power users)
- Use as enhancement, not core (we want zero-setup to work)

### 4.3 Screenshot + OCR + tap ✅
- Prefer `AccessibilityService.takeScreenshot()` (silent) over MediaProjection (per-session consent; Android 14 FGS type required)
- OCR via ML Kit v2 (Latin/CJK/Devanagari/Japanese/Korean) or PaddleOCR
- Tap via `dispatchGesture`
- Reserve this path for games/Canvas where the tree is empty

### 4.4 Background execution ✅
- An *enabled* AccessibilityService is **system-bound** and **exempt from Doze/background limits**
- Run the LLM brain in a `specialUse` foreground service (Android 14+ mandates a type)
- Request `IGNORE_BATTERY_OPTIMIZATIONS`

### 4.5 Concurrent user + agent operation ⚠️
- Injected gestures target the *foreground* app only
- Agent must bring target apps forward — it cannot drive a backgrounded app
- Treat tasks as foreground-modal takeovers (like the Chinese AI phones)
- Freeform/multi-window is fragile — skip it for MVP

### 4.6 Google Play policy 🚫
Play policy verbatim: *"Any use of the Accessibility API that enables an app to autonomously initiate, plan, and execute actions or decisions is strictly prohibited."* General assistants are explicitly excluded from the accessibility-tool exemption.

**→ We must distribute via GitHub Releases + F-Droid + direct APK download. Sideload only.**

### 4.7 Android 14+ "Restricted Settings" gotcha
Android 14 blocks accessibility for *sideloaded* apps by default. Users must tap "Allow restricted settings" in app info, or reinstall via SAI (Split APKs Installer). This is a one-time setup; onboarding must explain it clearly.

### 4.8 Targeting
- `minSdk = 30` (Android 11 — for `takeScreenshot()` on AccessibilityService)
- `compileSdk = 34` (Android 14)
- Watch: Android 17 may block most apps from accessibility entirely (prototype stage)

---

## 5. Open-source projects to borrow from

### 5.1 Architecture & agent-loop references (mostly Python+ADB, port to Kotlin)

| Project | Stars | License | Why borrow |
|---|---|---|---|
| **Mobile-Agent** (`X-PLUG/MobileAgent`) | ~8.9k | MIT | Multi-agent framework (planning/progress/reflection/memory); SOTA on 20+ GUI benchmarks |
| **AppAgent** (`TencentQQGYLab/AppAgent`) | ~6.8k | MIT | Two-phase exploration→deployment learning; **grid-overlay tapping scheme**; element documentation knowledge base |
| **AutoDroid** (`MobileLLM/AutoDroid`) | ~481 | MIT | View-hierarchy→text serialization; memory injection prompting; DroidTask eval dataset |
| **DroidBot-GPT** (`MobileLLM/DroidBot-GPT`) | ~157 | MIT | Cleanest "state→LLM→action" loop reference |
| **Droidrun/Mobilerun** (`droidrun/mobilerun`) | ~8.7k | MIT | **Has a "Portal" APK** that extracts accessibility tree on-device + tool-calling agent loop + multi-provider abstraction. Best production-style reference |
| **mobile-use** (`minitap-ai/mobile-use`) | ~2.6k | Apache-2.0 | **First to complete 100% of AndroidWorld**. Accessibility-tree navigation strategy; LLM-config override system; MCP integration |
| **AndroidWorld** (`google-research/android_world`) | ~811 | Apache-2.0 | Benchmark (116 tasks × 20 apps). Accessibility-forwarding-app + gRPC control pattern directly relevant to an on-device APK |
| **OPPO X-OmniClaw** (`OPPO-Mente-Lab/X-OmniClaw`) | n/a | TBD | **The only production-quality open-source Kotlin clone** of the Doubao pattern. Hybrid grounding + behavior cloning + skill caching |

### 5.2 Android automation engines (Java/Kotlin, embeddable)

| Project | License | Why borrow |
|---|---|---|
| **AutoX.js v7** (`aiselp/AutoX`) | GPL-2.0 | AccessibilityService implementation, Shizuku integration, selector traversal, screenshot+image-match. The reference for the control layer |
| **Auto.js** (`hyb1996/Auto.js`, archived) | MPL-2.0 + non-commercial | Original AccessibilityService selector API; designed to package JS scripts into standalone APKs |
| **Appium UiAutomator2 Server** (`appium/appium-uiautomator2-server`) | Apache-2.0 | UiAutomator wrapper code, element-location strategies (but instrumentation can't control production apps) |
| **Maestro** (`mobile-dev-inc/maestro`) | Apache-2.0 | YAML flow DSL, resilient-wait/flakiness-tolerance patterns, cross-platform action abstractions. Kotlin code — great architecture reference |

### 5.3 On-device LLM runners (optional, for offline mode)

| Project | License | Why borrow |
|---|---|---|
| **llama.cpp** (`ggml-org/llama.cpp`) | MIT | Native inference engine; Android JNI build template (`examples/llama.android`) |
| **MLC-LLM** (`mlc-ai/mlc-llm`) | Apache-2.0 | GPU-accelerated (OpenCL on Adreno/Mali); OpenAI-compatible API on-device |
| **PocketPal AI** (`a-ghorbani/pocketpal-ai`) | MIT | **AgentRunner + Talents (tools) pattern** — closest design to what we need. Reference APK |

### 5.4 Cloud LLM client libraries (Kotlin)

| Library | Maven coord | License | Why |
|---|---|---|---|
| **openai-kotlin** | `com.aallam.openai:openai-client:4.1.0` | MIT | KMP/Android, ktor 3, Kotlin 2.0, native streaming/vision/tools, **custom base URL via `OpenAIHost` = the BYO hook**. Works for OpenAI/OpenRouter/DeepSeek/Groq/Mistral/Ollama/etc. |
| **OkHttp + okhttp-sse** | `com.squareup.okhttp3:okhttp:5.1.0` + `okhttp-sse` | Apache-2.0 | For hand-rolled Anthropic & Gemini adapters |
| **okhttp-eventsource** | `com.launchdarkly:okhttp-eventsource:4.1.1` | Apache-2.0 | Auto-reconnect SSE for flaky mobile networks |
| **jtokkit** | `com.knuddelsgmbh:jtokkit:1.1.0` | MIT | OpenAI tokenizer (O200K/CL100K) for pre-flight cost estimates |

### 5.5 Screenshot + OCR

| Library | License | Why |
|---|---|---|
| **ML Kit Text Recognition v2** | closed/free SDK | Easiest, offline, supports Latin + Chinese + Japanese + Korean + Devanagari |
| **PaddleOCR + Paddle-Lite** | Apache-2.0 | Strong non-Latin OCR; on-device; C++/JNI |
| **tess-two (Tesseract)** | Apache-2.0 (archived) | Fallback OCR if ML Kit/Play Services unavailable |

---

## 6. LLM gateway architecture (Bring Your Own Key + Base URL)

### 6.1 The provider landscape
- **~14 providers are drop-in OpenAI-compatible** — just swap base URL + key:
  - OpenAI (`https://api.openai.com/v1`)
  - OpenRouter (`https://openrouter.ai/api/v1` — normalizes schema across 100s of models + server-side fallbacks)
  - DeepSeek (`https://api.deepseek.com` — also exposes Anthropic-format endpoint at `/anthropic`)
  - Together, Groq, Mistral, Fireworks, Anyscale
  - Qwen/DashScope (`https://dashscope.aliyuncs.com/compatible-mode/v1`)
  - Doubao/Volcengine Ark
  - Google Gemini (Google ships its own OpenAI-compatible shim)
  - Local: Ollama (`http://localhost:11434/v1`), llama.cpp `llama-server`, MLC-LLM, LM Studio
- **Adapters needed only for Anthropic & native Gemini**: Anthropic uses `/v1/messages`, `x-api-key` + `anthropic-version`, `input_schema`, `tool_use` blocks, `stop_reason:"tool_use"`. Native Gemini uses `:generateContent`, `functionDeclarations`, uppercase type names. Cohere too, rarely needed.

### 6.2 Canonical format = OpenAI Chat Completions
Build the gateway around the OpenAI shape (including `image_url` data-URI vision + `tools`/`tool_calls`). Adapters translate request→provider and response→OpenAI. **Tool-call argument buffering per `index`/`id` is the main streaming gotcha** — arguments arrive as JSON fragments.

### 6.3 Vision input
- Resize screenshot longest edge ≤1024 px, JPEG q60–75 → data-URI
- Low-detail 512px toggle = 85 tokens (planning); full detail for grounding/act
- Adapters convert OpenAI `image_url` → Anthropic `source.base64` / Gemini `inline_data`

### 6.4 Secure key storage
- `androidx.security:security-crypto` is deprecated (alpha07). Don't use.
- Recommend a ~40-line `KeystoreSecretBox` (AndroidKeyStore AES-256-GCM) instead
- Optional `BiometricPrompt.CryptoObject` gate (`setUserAuthenticationRequired(true)`)
- Keys live in memory only during a request

### 6.5 Local mode
- Ollama (`localhost:11434/v1`), llama.cpp `llama-server`, MLC-LLM
- Loopback needs no extra permission but **cleartext HTTP to localhost requires a `network_security_config.xml` exception**

### 6.6 Privacy (mandatory)
Screenshots leak passwords/2FA/messages. The APK MUST include:
- Cloud-warning dialog before first screenshot-to-cloud request
- Per-task local/cloud chip (user picks where each task runs)
- Regex PII redaction on text before sending
- Local-mode screenshot gate (block screenshots from being sent to cloud providers entirely)

---

## 7. Proposed APK architecture

```
com.daubao.agent                    // App ID (placeholder — user picks final name)
├── ui/                             // Jetpack Compose UI
│   ├── MainActivity                // Single activity (Compose Navigation)
│   ├── onboarding/                 // First-run: explain sideload + restricted settings
│   ├── chat/                       // Chat-style task entry
│   ├── settings/
│   │   ├── ProvidersScreen         // BYO API key + base URL + model name
│   │   ├── PermissionsScreen       // Accessibility / overlay / battery / notif
│   │   ├── PrivacyScreen           // PII redaction rules, local-mode toggle
│   │   └── UsageScreen             // Token/cost dashboard (Room + jtokkit)
│   ├── running/                    // Live task view: current step, screenshot, log
│   └── history/                    // Past tasks, replays
│
├── core/
│   ├── accessibility/
│   │   ├── AgentAccessibilityService   // The "eyes + hands"
│   │   │   ├── onAccessibilityEvent → snapshot UI tree → CachedTree
│   │   │   ├── takeScreenshot() → Bitmap
│   │   │   ├── performClick(node) / dispatchGesture(x,y)
│   │   │   ├── setText(node, text)
│   │   │   ├── scroll/swipe/back/home/recents
│   │   │   └── OverlayController      // floating "agent active" pill
│   │   └── UiTreeSerializer           // AccessibilityNodeInfo → compact JSON
│   │
│   ├── perception/
│   │   ├── OcrEngine                  // ML Kit v2 (Latin+CJK)
│   │   ├── ScreenHasher               // skip LLM call if screen unchanged
│   │   └── ElementIndexer             // number-label every tappable element (AppAgent pattern)
│   │
│   ├── agent/
│   │   ├── AgentEngine                // The loop: observe → plan → act → reflect
│   │   ├── PromptBuilder              // System prompt + UI tree + screenshot + history
│   │   ├── ActionParser               // LLM JSON → Action enum
│   │   ├── ActionExecutor             // Action → AccessibilityService call
│   │   ├── TaskPlanner                // Multi-step decomposition (ReAct-style)
│   │   ├── MemoryStore                // Room: long-term + working memory
│   │   └── SafetyGuard                // Block on: payments >$X, irreversible, unknown apps
│   │
│   ├── llm/
│   │   ├── LlmProvider (interface)    // chat(messages, tools): Flow<Delta>
│   │   ├── OpenAiCompatProvider       // openai-kotlin → OpenAI/OpenRouter/DeepSeek/Groq/Mistral/Ollama
│   │   ├── AnthropicAdapter           // OkHttp SSE → OpenAI shape
│   │   ├── GeminiAdapter              // OkHttp SSE → OpenAI shape
│   │   ├── ProviderRegistry           // load profiles from DataStore
│   │   ├── VisionEncoder              // Bitmap → base64 data URI (resized + JPEG q70)
│   │   ├── UsageTracker               // jtokkit token counting → Room
│   │   └── CostEstimator              // pre-flight cost preview
│   │
│   ├── runtime/
│   │   ├── AgentForegroundService     // specialUse type (Android 14+)
│   │   ├── TaskQueue                  // persistent, survives reboot
│   │   ├── TaskRunner                 // pops tasks → runs AgentEngine
│   │   └── NotificationController     // "Agent working on: …" with Stop button
│   │
│   ├── security/
│   │   ├── KeystoreSecretBox          // AES-256-GCM via AndroidKeyStore
│   │   ├── BiometricGate              // optional biometric unlock for keys
│   │   └── PiiRedactor                // regex-based redaction of OTPs, cards, emails
│   │
│   └── storage/
│       ├── AppDatabase                // Room
│       ├── ProviderProfileDao
│       ├── TaskDao
│       ├── MemoryDao
│       └── UsageDao
│
└── di/                                // Hilt
```

### 7.1 Action protocol (LLM → executor JSON)
```json
{
  "thought": "User wants to order coffee. I see the Meituan app homepage. Need to tap search.",
  "action": "tap",
  "target": {"element_id": 12, "label": "搜索", "coord": [540, 120]},
  "confidence": 0.92,
  "wait_after_ms": 800,
  "next_step_hint": "Type 'coffee' in search box"
}
```
Actions: `tap`, `long_press`, `swipe`, `scroll_down`, `scroll_up`, `type_text`, `press_back`, `press_home`, `open_app`, `wait`, `stop`, `ask_user`, `take_screenshot`.

### 7.2 Action Guard (borrowed from Doubao)
Before executing any `tap`, record the top Activity. After 50 ms, re-check. If it has changed (e.g. an ad popped up), skip the action and re-plan.

### 7.3 System prompt skeleton
```
You are an Android phone AI agent. You control the user's phone via accessibility.

Current screen:
- App: com.tencent.mm (WeChat)
- Activity: .ui.LauncherUI
- Orientation: portrait

UI tree (numbered, tappable elements marked with [T]):
[1] (TextView) "微信" (header)
[2] (ImageButton) [T] "搜索"  bounds=[0,80][144,176]
[3] (LinearLayout) [T] "张三"  bounds=[0,200][1080,330]  text="晚上一起吃饭？"
...

User task: Reply to the most recent WeChat message with "好的，几点？"

What's the next single action? Reply with the action JSON.
```

---

## 8. MVP feature scope (M1 — ship in ~1 week)

### M1.0 — Walking skeleton
- Single Activity + Compose UI
- Settings: one provider profile (OpenAI-compatible base URL + key + model)
- Encrypted key storage (KeystoreSecretBox)
- Onboarding flow with the "Allow restricted settings" instructions
- AgentAccessibilityService with: tree dump, tap, type, back, home, open_app
- AgentForegroundService (specialUse)
- Simple chat UI: user types a task → agent runs in foreground, shows live screenshot + step log → stops when done
- Vision enabled (send resized JPEG to cloud VLM)
- Action Guard
- Stop button (notification + in-app)

### M1.1 — Polish & safety
- Provider registry (multiple profiles, switch per task)
- Anthropic + Gemini adapters
- Token usage tracker + cost estimator
- PII redactor (OTP, card numbers, emails)
- Per-task "local mode" chip (block cloud screenshots)
- Biometric gate (optional)
- Task history with replay

### M1.2 — Power features
- Shizuku integration (optional, for `input tap` precision)
- ML Kit OCR for canvas/game screens
- Screen hash caching (skip LLM call if screen unchanged)
- Multi-step planning prompt (ReAct)
- Long-term memory (per-app facts)

### M2 — Beyond MVP (next 2–4 weeks)
- Skill library (named reusable action sequences, cached)
- Voice input/output (Whisper API or on-device Vosk)
- Background task queue (run while user does other things — limited to "tasks that don't need the foreground", e.g. text generation, summarization)
- OPPO X-OmniClaw behavior cloning (record user demonstrations → train per-task policy)
- F-Droid submission

---

## 9. Build & distribution plan

### 9.1 Repo layout
```
daubao-agent/
├── app/                            # The APK module
├── gradle/
├── build.gradle.kts
├── settings.gradle.kts
├── .github/workflows/
│   ├── build-apk.yml               # Build debug + release APK on push/tag
│   └── release.yml                 # Publish APK to GitHub Releases on tag
├── docs/
│   ├── PRIVACY.md                  # What screenshots are sent where
│   ├── SETUP.md                    # The Restricted Settings workaround
│   ├── PROVIDERS.md                # How to get a key for OpenAI / DeepSeek / OpenRouter / Gemini / Anthropic / Ollama
│   └── ARCHITECTURE.md
├── README.md
└── LICENSE                         # Apache-2.0 (permissive — best for community growth)
```

### 9.2 CI: GitHub Actions builds APK on every push
- Setup-android + JDK 17 + Gradle cache
- `./gradlew assembleRelease` with debug signing for now (release signing later)
- Upload APK artifact per commit
- Auto-publish to GitHub Releases on `v*` tags

### 9.3 Distribution channels
1. **GitHub Releases** — primary, immediate
2. **Direct APK download** from a simple landing page (GitHub Pages)
3. **F-Droid** — submit after M1.2 (review takes 2–4 weeks; requires FOSS license + reproducible build)
4. **NOT Google Play** — accessibility policy blocks us

### 9.4 Onboarding flow (critical for sideload)
1. Install APK (browser → "install unknown app" permission)
2. Open app → onboarding screens
3. Screen 1: "What this app does" — explain accessibility + cloud LLM
4. Screen 2: "Enable accessibility" → link to Settings → Accessibility → DaubaoAgent → On
5. Screen 3: "Allow restricted settings" — Android 14+ workaround
   - User must long-press the app in Settings → "Allow restricted settings"
6. Screen 4: "Add your AI provider" — base URL + API key + model + Test Connection
7. Screen 5: "Privacy" — toggle cloud screenshots on/off, set PII redaction rules
8. Done — drop into chat

---

## 10. License strategy

**Apache-2.0** for our code (permissive — best for community growth).

⚠️ License watch-outs from the survey:
- **AutoX.js / Auto.js** — GPL-2.0 + non-commercial clauses. Can study; cannot embed code without infecting our license. We'll write our own AccessibilityService code from scratch.
- **ChatterUI** — AGPL-3.0 — network copyleft. Reference only, do not embed.
- **Ferret-UI** — Apple sample-code license — non-commercial only. Skip.
- **LlamaTouch** — no license = all-rights-reserved. Reference only.

Safe to embed (permissive):
- openai-kotlin (MIT), LangChain4j (Apache-2.0), llama.cpp (MIT), MLC-LLM (Apache-2.0)
- PocketPal/Maid (MIT) — for design reference
- AppAgent/Mobile-Agent/Droidrun/AutoDroid (MIT) — for prompt/loop patterns
- AndroidWorld (Apache-2.0) — for evaluation
- PaddleOCR (Apache-2.0), ML Kit (closed/free SDK)

---

## 11. Open questions for the user (to decide before coding starts)

1. **App name + package ID** — "Daubao" is ByteDance's trademark; we can't use it directly. Suggestions: "PocketAgent", "AutoMate", "Handy", "Agni", "Maven", "Tako". Need user's pick.
2. **GitHub repo name** — same as app name, lowercase-kebab.
3. **GitHub username/org** to push to.
4. **Primary LLM provider for the default profile** — OpenAI? DeepSeek (cheapest)? OpenRouter (most flexible)? Or no default (force user to add their own)?
5. **Vision default ON or OFF**? On = more capable but more expensive per step (each screenshot sent as image); Off = UI-tree-only (cheaper, faster, but fails on canvas/games).
6. **On-device model** — bundle llama.cpp + a small Qwen2.5-1.5B for fully offline mode? Adds ~1 GB to APK. Or skip on-device for v1?
7. **Brand color / visual style** — Material 3 dynamic colors (system follow) or fixed brand palette?
8. **Icon** — generate one with image-generation skill, or user provides?

---

## 12. Next actions (waiting on user)

1. **User provides GitHub token** with `repo` and `workflow` scopes.
2. **User answers the 8 open questions** above (or says "you pick" for any).
3. I create the repo, push the skeleton (Gradle project + module structure + CI workflow + README + onboarding screens placeholder).
4. I implement M1.0 — walking skeleton — and push.
5. User pulls + builds the APK locally (or grabs from GitHub Actions artifact) to test on their phone.
6. We iterate on M1.1 → M1.2 → M2.

The moment the token lands, I start pushing.
