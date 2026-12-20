# Steno's AI Bridge

Clientside AI chatbot mod for Minecraft with bundled offline models (Qwen2.5-0.5B and SmolLM2-135M) and cloud API support (Gemini, OpenAI, Claude, Groq, OpenRouter, xAI, Ollama, and custom OpenAI-compatible URLs).

Download prebuilt JARs on Modrinth- https://modrinth.com/mod/ai-bridge

## Building from source
Requires JDK 25.

Build the **Cloud-only** JAR (~100 KB, no model weights needed)-
```sh
./gradlew build -Pedition=cloud
```

Build the **Full** JAR (~451 MB, requires the quantized model `.bin` files in `src/main/resources/assets/stenos_ai_bridge/models/qwen/` and `.../smol/`)-
```sh
./gradlew build -Pedition=all
```

Model `.bin` weights are excluded from git due to GitHub's 100 MB file limit. You can grab the prebuilt Full JAR from Modrinth.

## Credits & Licenses
- Mod source code is licensed under MIT (`LICENSE`).
- Bundled offline weights in the Full release are derived from Apache 2.0 models-
  - [Qwen2.5-0.5B-Instruct](https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct)
  - [SmolLM2-135M-Instruct](https://huggingface.co/HuggingFaceTB/SmolLM2-135M-Instruct)
