<p align="center"><img src="docs/images/logo.png" width="84" alt="Qingyan logo"></p>

<h1 align="center">Qingyan · 轻言输入法</h1>
<p align="center"><strong>Type in Chinese. Speak in two languages. Send a message in your own voice.</strong></p>
<p align="center">
  <a href="README.md">简体中文</a> · <a href="#install">Download</a> · <a href="docs/release.md">0.4 release notes</a> · <a href="#benchmarks">Benchmarks</a>
</p>

<p align="center">
  <img src="docs/images/show-typing.png" width="31%" alt="Full Pinyin with Chinese suggestions">
  <img src="docs/images/show-nine.png" width="31%" alt="Nine-key Pinyin with a pronunciation rail">
  <img src="docs/images/show-pink.png" width="31%" alt="Typing WiFi密码 without switching keyboards">
</p>

I started building Qingyan to chat with people on Japanese X. I wanted to write in Chinese and get a reply that sounded like something a local would actually say, with my sense of humor intact.

Today Qingyan is an Android keyboard for full Pinyin, nine-key Pinyin and English. You can type offline, dictate a long message, or translate a draft without switching apps. No ads or Qingyan account. The settings interface is in Chinese.

## Install

**[Download Qingyan 0.4.8 preview](https://github.com/luoxiao42/qingyan-input-method-android/releases/download/v0.4.8-preview/qingyan-arm64-preview.apk)** · Android 8+ · ARM64. One APK upgrades both previous editions in place. Keep the old app installed to preserve settings and downloaded models.

Typing and cloud ASR require no model downloads. For offline speech, open **语音输入 → 本机听写** and choose Paraformer (232 MiB), Qwen 0.6B (803 MiB, trimmed locally to 719 MiB) or Qwen 1.7B (1.47 GiB). Qwen requires Android 9+ and an ARM64 CPU with FP16 and dot-product support. Downloads start only after confirmation.

For manual installation, download [Qingyan’s 1.7B GGUF](https://github.com/luoxiao42/qingyan-input-method-android/releases/download/qwen17-v1/qingyan-qwen3-asr-1.7b-zh-en-v1.gguf), select **1.7B → 备用线路与本地导入** and choose the file. [Mirrors and verification](offline-asr/qwen/README.md#mirrors) · [Model license and changes](https://github.com/luoxiao42/qingyan-input-method-android/releases/tag/qwen17-v1)

Open 轻言, tap **去系统设置开启** to enable the keyboard, then **选择轻言输入法** to select it. This release includes [dictionary v32](docs/spoken.md#v32-现代词频校准) with **184,461 distinct Chinese words and phrases**, reweighting 2,363 existing two-character entries so everyday modern words outrank archaic or literary homophones, alongside cleaner short-word candidate strips. Speech models are separate downloads or imports.

For longer T9 input, a touch near the edge of a key and strong grammar evidence can move a correction to the first position. The original candidate stays available. Chinese QWERTY supports 288 mixed Chinese-English phrases. Type `yongclaudecode` to get 用Claude Code without switching keyboards.

## Choose how you dictate

| What you want | Choose in 语音输入 | What leaves the device |
|---|---|---|
| Live text and speech translation | **实时听写** · Tencent Hy-ASR or Doubao Seed-ASR | Audio and configured speech hotwords go to the provider. Translation also sends the draft. |
| A cleaned-up transcript | **智能整理** · Paraformer on your phone, then DeepSeek, Gemini or an OpenAI-compatible API | Transcript and relevant hints go to the selected model. Audio stays local. |
| Offline dictation | **本机听写** · Paraformer or Qwen | Both audio and text stay local by default after setup. |

For the full live experience, start with real-time ASR. Add your own Tencent AppID, SecretId and SecretKey, or a Doubao API key. Cloud providers may charge for usage. Tencent's optional second pass is enabled by default and can incur additional charges.

Qwen can format dates, times and measurements locally. With the 1.7B pack you can also opt into DeepSeek spelling suggestions. The transcript appears first. When a word is uncertain, two spellings and a short span of nearby transcript text may be sent for a second opinion. **Only a tap changes your text.** Leave this off for fully offline dictation.

## Type, translate and customize

- **Mixed typing.** Type `wifimima` for WiFi密码. English completions work alongside Chinese. Double-tap Shift to lock capitals in English. Automatic spaces after selecting English words are optional.
- **Pinyin recovery.** The keyboard checks adjacent taps, swaps, extra keys and missing letters. Try `celue` or `celve` for 策略. With nine keys, narrow the pronunciation from the left rail.
- **Personal learning.** Long-press a learned suggestion to forget it. Swipe left on Delete to select text, slide back to cancel or release to delete. Swipe up on Delete within three seconds to undo.
- **Translate in place.** Open 文A, choose a language and type or dictate in Chinese. Edit the original to update the translation in the message field. You control when to send. Choose a voice for your translations or write your own prompt.
- **Make it yours.** Adjust vibration, themes, gestures and toolbar shortcuts. Describe a color palette to your configured AI model, preview the result and save it.

<p align="center">
  <img src="docs/images/show-speech.png" width="31%" alt="Choosing dictation modes">
  <img src="docs/images/show-styles.png" width="31%" alt="Translation styles">
  <img src="docs/images/show-theme.png" width="31%" alt="Theme customization">
</p>

## Benchmarks

These developer tests use different builds and workloads. The numbers describe those runs only. [Detailed methodology and tables in Chinese](docs/benchmarks.md).

**Normal typing.** On an offline Android 14 emulator, Qingyan 0.3.8 with Wanxiang LTS and 4M matched 75 of 82 full-Pinyin sentences after one space press. WeChat and Sogou scored higher on nine-key input. Both competitors also did better on deliberately mistyped sentences in that comparison.

![Whole-sentence accuracy for full Pinyin and T9](docs/images/compare-typing.png)

**Typo recovery.** A separate Android replay compared the 0.3.9 baseline with a 0.4 development build. First-choice recovery improved from 23 to 51 of 92 reused cases. Normal full Pinyin went from 76 to 75 of 82. T9 went from 52 to 54 of 81.

![First-choice recovery by error type](docs/images/compare-repair.png)

**Dictation.** The same 187 synthetic clips included 125 with English and 43 at least eight seconds long. We normalized punctuation, case and some number and spelling variants. DeepSeek fixed 45 Paraformer transcripts and introduced three errors. Doubao 2.5 was a separate API test. Results on real voices will vary.

![Normalized exact matches on 187 synthetic clips](docs/images/compare-speech.png)

**Timing.** This earlier emulator study measures space release to committed text, excluding screen rendering. It uses 24 trials per layout and predates the 0.4 changes.

![Historical P95 commit time in milliseconds](docs/images/compare-commit.png)

## Build and inspect

The core uses Java and C++17 with a direct Android SDK/NDK build. See the [build guide](GUIDE.md#构建与验证), [Qwen engine build steps](offline-asr/qwen/README.md), [agent instructions](AGENTS.md) and [third-party notices](NOTICE.md). Original project code and documentation use [MITNC-1.0](LICENSE), a source-available license with a specific exclusion. Dictionaries, engines and model weights retain their own licenses.
