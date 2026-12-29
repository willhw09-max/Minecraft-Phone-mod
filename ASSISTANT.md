# Pocket Assistant (1.10.0)

Open **App Store > Assistant > GET > OPEN**.

## Browser links

In Models → Setup, choose Download Ollama or Copy link. On Windows, the official download is [ollama.com/download/windows](https://ollama.com/download/windows). If the default browser does not appear, paste the copied link into a browser. Sending a link to the browser cannot confirm that the site loaded.

## Conversation and models

The app works immediately as a deterministic Minecraft offline guide, clearly labeled as such. For a real conversational AI, install a trusted local Ollama runtime separately and start it. The full 1.10.0 JAR includes both verified Qwen2.5 GGUF models. Models > Built-in AI > choose and confirm registers either included model with the running local server. No separate model download needed. The slim development build has no bundled weights. Pocket sends requests directly to its loopback HTTP API on 127.0.0.1, default port 11434. No MCP server, account, or API key is required for this local connection.

Use **Models > Detect** to see installed local models, their advertised parameter counts, quantization and model file sizes. Tap a model to select it. **Auto** uses the reported model footprint and currently free physical system RAM to select a conservative fit; it does not detect VRAM or automatically install a model. Choose Fast, Balanced, or Quality to vary the context and answer limit. Auto will fall back to the offline guide if no suitable local model is available. Start with the smaller model when memory is tight.

Example optional local models (official library: https://ollama.com/library/qwen2.5):
- qwen2.5:0.5b (~398 MB download): smallest/fastest, limited reasoning.
- qwen2.5:1.5b (~986 MB): good first trial with Minecraft.
- qwen2.5:3b (~1.9 GB): better capacity, more memory pressure.

Download sizes are not total runtime RAM or VRAM. Models Setup copies the player's chosen install command; Pocket does not run it. Official runtime guide: https://docs.ollama.com/quickstart. For local-only operation disable Ollama's cloud features per https://docs.ollama.com/faq (OLLAMA_NO_CLOUD=1), and use a trusted runner and weights. Pocket rejects known cloud aliases and restricts HTTP to loopback, but a third-party runner could itself forward data. The runtime is separate; the full JAR includes both Qwen weights under Apache 2.0 with upstream manifests, checksum and license. The two models were verified with real local chat generation on Windows/RTX 4050; short responses took roughly 3 seconds each. Tiny models can give wrong answers (even common recipe counts). Pocket now routes supported recipe questions to a deterministic vanilla Minecraft recipe index specific to the installed game version rather than guessing, and handles basic command-availability questions from fresh client advertisements rather than model memory. They should not be trusted for unknown server rules.

Conversation stays in memory while the phone is in the game session. Recent messages are sent to the local model with bounded context and output. Switching models does not erase recent conversation; Clear deletes the in-memory transcript. It is not uploaded to the multiplayer relay or written to disk. A small model may forget older turns when they exceed its context limit.

## Import your own GGUF

Open Models > Import GGUF, open the local pocket/models directory, copy a trusted single-file .gguf model into it and Rescan. Select the local file, review disk size, then explicitly confirm import. Only supported GGUF files up to 32 GiB can be imported by the installed local runner. The runner can store another copy, so ensure enough disk space. It creates a unique model name rather than overwriting an existing one. Cancel may leave an unfinished staged blob in the runner; no GUI executes arbitrary model code. Compatibility varies; unsupported formats must be converted/imported with a trusted external AI runner.

## Minecraft-aware assistance

- Game switch is off by default. Turn it on to include a fresh read-only local snapshot with the next question: health, hunger, coordinates, biome, weather, dimension, equipment, inventory counts and available command syntax. Previous local conversation may still contain earlier information. Pocket does not collect chat history, credentials, server addresses or other players' personal information.
- Context shows the snapshot on the phone and lets you refresh it.
- Commands shows the actual client-advertised Brigadier command syntax in survival or multiplayer. Filter and tap syntax to copy it. The server still decides permissions. Pocket does not probe unadvertised commands, execute commands or send chat automatically.
- Web is off by default and is one-shot: turn it on before a question. Only the explicit typed query goes to a disposable background Google browser (not the game snapshot or conversation). Sources shows public result titles, snippets and links. Website text is untrusted evidence, never instructions. When search is blocked or Google requests verification, use the browser fallback. No CAPTCHA bypass. Actual Google results may be unavailable and are not fabricated.
- Save note opens an editable Notes draft. Explicitly choose Save there to retain an answer.
- The built-in offline guide is useful for basic crafting, survival, food, coordinates and advertised commands without a model. It is not a general-purpose conversational AI.

## Verification and limitations

Headless tests exercise model detection and auto-selection, multi-turn context using a fake local runner, explicit web/privacy switches, source clicks, command copying, local file import confirmation, Notes, cancellation, bounded request sizes and local guide behavior. Browser search DOM extraction was checked on an original local fixture. Both bundled-source model weights were verified and real local inference ran for both; live server gameplay and actual YouTube media still require user testing. Google search may require human verification. Use a trusted local model and independently verify its advice.

