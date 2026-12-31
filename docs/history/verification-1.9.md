# Pocket 1.9.0 beta verification

## What passed

| Check | Minecraft 1.21.11 | Minecraft 26.3 |
| --- | --- | --- |
| Class target | Java 21 | Java 25 |
| Fabric Loader | 0.20.1 | 0.20.1 |
| Fabric API | 0.141.7+1.21.11 | 0.170.0+26.3 |
| Shared automated suite on Java 25 | 41 programs, remapped production JAR | 41 programs, compiled classes |
| Phone and projection assertions | 3,751 | 3,763 |
| Game checks | 11 original games, 8 Arcade rounds and replay checks, 87 relay checks | Same |
| Two-phone integration | 62 checks | 62 checks |
| Clip permissions and cancellation | 24 checks | 24 checks |
| Relay setup and protocol | 55 setup and 78 protocol checks with a temporary TLS certificate | Same |
| Offline guide | 270 checks, 945 distinct recipe outputs | 270 checks, 1,072 distinct recipe outputs |
| Video under synthetic load | 47 received frames in two seconds | 48 received frames in two seconds |

The frame counts describe the local relay test. They do not measure display refresh or actual Minecraft frame rate. The separate camera tests used generated frames. Camera controls, edits, clip trimming, audio alignment and live-photo capture were exercised without using any real devices.

**Cross-version call.** A 26.3 client and a 1.21.11 client in separate Java processes used a temporary relay on 127.0.0.1. The test verified contact approval, number availability, messages, a video call, synthetic frames in both directions and hangup.

**1.21.11 on Java 21.** A second pass using a local Java 21 runtime loaded the full JAR through Fabric, checked eight injected methods and resolved the client initializer. The phone, integration, transfer, game relay, FaceTime controls, offline assistant and Arcade tests also passed on that runtime. Game camera sharing works in the protocol tests. The physical webcam option is unavailable on this target.

**26.3 mod compatibility.** An isolated Fabric process loaded the full JAR with Atlas 1.3.46, Iris 1.11.7, Sodium 0.9.2 and Euphoria Patcher 1.11.8-r5.10.1. The client initializer, assets and six injection checks passed. Fabric logged third-party reference map warnings, an Iris mixin override and a Sodium NVIDIA driver workaround. The test never launched a world.

**Web apps.** Both builds passed isolated browser tests with local pages for mobile and wide viewports, native text input, animation, navigation, forced navigation failure, session handling and cleanup. No external videos, account sign-ins or CAPTCHA automation were used.

**Packaging.** The source archive was extracted to a fresh directory. Rebuilding both slim mods and relay.jar with the same dependency cache produced identical uncompressed contents for each entry. The full JARs passed ZIP integrity and model hash checks. Each full build contains all corresponding slim entries unchanged, plus the Qwen model resources and documentation. No game binaries, runtime, relay credentials or player files are in the source archive.

## Limits

The previews are direct phone renders from temporary profiles. No Minecraft window, real webcam, microphone, live shader pack, internet call or public server was used for validation. The results cannot establish real GPU frame rate, shader appearance, audio quality or reachability through another network. Neither profile was modified and no public relay was deployed.

Use one matching client JAR. Open the [installation guide](../../README.md) or the [feature guide](changes-through-1.10.md).
