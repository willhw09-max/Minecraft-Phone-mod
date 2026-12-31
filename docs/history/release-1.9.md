# Pocket 1.9.0 Beta

Pocket now supports Minecraft Java 26.3 and 1.21.11. Both versions can call, text and play games together through a trusted Pocket 1.9 relay.

I did use some vibe coding assistance on this update. I also wanted the phone to support more powerful custom local LLMs, so you aren’t limited to the two models included with Pocket.

- 19 games, including eight new Arcade games, Game Center, replays and spectating.
- AirDrop, Find My, Circle, Voice Memos and other new apps.
- Live Photos, slow motion, time lapse, photo and video editing, and optional microphone audio.
- Passcodes, movable apps, folders, Control Center and adaptive refresh targets up to 144 Hz.
- Improved calling and video, with cross-version compatibility.

Download one JAR for your Minecraft version. The full versions include the two local models; slim versions include the phone and offline Minecraft guide without the model files. Conversational AI needs a local Ollama runner. Use Java 25 for 26.3 and Java 21 or later for 1.21.11. Both need the corresponding Fabric API.

All 41 automated test programs passed on both versions. Cross-version calls, messages and video were tested locally. Real shader rendering, microphone performance and public-network calls have not been verified. Physical webcam sharing is only available on 26.3.

Only add friends you trust. The relay host can see network addresses and relayed content.

See the installation guide, full changelog and verification notes in the repository. This is a beta; report bugs with your Minecraft and Pocket versions and steps to reproduce them.
