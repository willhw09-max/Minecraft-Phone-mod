# Pocket Assistant

Open **App Store → Assistant → GET**, then **OPEN**. Try asking how to make a compass. The offline guide can look up recipes and explain basic Minecraft mechanics on either edition of Pocket.

The **User Guide** in Settings covers the phone itself. For help finding your number or setting up a call, start there.

## Chat with a local model

1. Install [Ollama](https://ollama.com/download) on the same computer as Minecraft and start it.
2. Open **Assistant → Models**. On **Full**, choose **Built-in AI** and confirm the model you want. The smaller Qwen2.5 0.5B model uses less memory. Try 1.5B if you have room.
3. If you already have models in Ollama, choose **Detect** and pick one from the list. This works with **Slim** too.
4. Return to the conversation and ask a question. **Save note** opens a draft in Notes. Tap **Save** there to keep it.

Pocket looks for Ollama on `127.0.0.1`, normally port `11434`. If the list stays empty, check the local runner and port. **Auto** looks at model size and available system memory. It can fall back to the offline guide. A model’s file size is only part of the memory it uses.

## Import a GGUF file

Put a trusted, single-file model in `pocket/models` in the current game profile. Open **Models → Import GGUF**, rescan and check the filename and size before confirming. The import limit is 32 GiB. Leave room for the runner to store its own copy. Compatibility depends on your local runner.

## What the switches share

- **Game** includes a snapshot of your current world, inventory, player status, coordinates and available command syntax with a question. Check **Context** to see it first.
- **Web** sends the question you type to Google for that search. Keep private messages, coordinates and codes out of the query.
- **Commands** shows command syntax advertised to your client. Tap to copy. The server decides which commands you can run.

Game and Web start off. Switching models keeps the recent conversation in memory. **Clear** removes it from Pocket. Check your runner’s own logging and cloud settings. A model can give you a believable answer for the wrong Minecraft version.

[Privacy](PRIVACY.md) · [Pick a download](README.md#downloads)
