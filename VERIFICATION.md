# Build verification

I wanted people to actually be able to look at the code and check what they're downloading. The 1.6.3 source was built in a separate clean folder and passed the included Java tests. All 216 entries in the rebuilt slim JAR matched the published slim JAR byte-for-byte. The JAR file itself may hash differently because ZIP timestamps can change between builds.

These are the SHA-256 hashes for the two 1.6.3 downloads on GitHub:

```text
5727690e7ee896625afa3654b227c8cf3ff6d651bb5d1c2c3e53e37a1e63169f  Pocket-1.6.3-slim.jar
f52a4b778b8ecd936134c9fe458b618c101a2e09fdd708baa06e8f14e7f5f593  Pocket-1.6.3.jar
```

A matching hash tells you the file is the same one listed here. It doesn't replace checking the code. There are still things that need real gameplay testing, especially shader recording, actual YouTube playback, webcams and calling across remote servers.
