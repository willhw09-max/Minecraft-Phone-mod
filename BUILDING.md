# Building Pocket

Use Python 3.11 or newer and JDK 25. For Minecraft 26.3, start in the project root. Set `JAVA_HOME` to your JDK directory. Run `python dependencies.py` once or point `POCKET_TOOLS` at an existing dependency cache. Run `python build.py` to create `build/Pocket-1.11.4-allowance.2.jar` and `build/relay.jar`.

The 26.3 preview download adds the suffix -mc26.3 before the file extension. The JAR contents are unchanged.

## Minecraft 1.20.1 and 1.21.11

Run the pair of commands for your version from the source root. Each dependency script populates a separate cache under `POCKET_TOOLS`, which defaults to the parent of this checkout. Use an absolute path for the cache and run the dependency script once per version. Keep JDK 25 available for compilation and remapping.

| Minecraft | Prepare dependencies | Build and test | Output in `build/` |
| --- | --- | --- | --- |
| 1.20.1 | `python port120/deps.py` | `python port120/build.py --probe --test` | `Pocket-1.11.4-allowance.2-mc1.20.1.jar` |
| 1.21.11 | `python port121/deps.py` | `python port121/build.py --probe --test` | `Pocket-1.11.4-allowance.2-mc1.21.11.jar` |

The scripts compile the phone with version-specific rendering and controls, regenerate the recipe index, then remap the client and its tests to Fabric’s runtime names. The 1.20.1 build adapts temporary copies of the sources for Java 17. The 1.21.11 build targets Java 21. To run the 1.20.1 checks under Java 17 on Windows, place the runtime at `mc1201/runtime17` in the cache. Otherwise the script uses the configured Java runtime. Set `POCKET_PORT121_OUTPUT` to redirect the 1.21.11 build directory.

Use `--verify PATH-TO-JAR` on either port script to check a packaged mod with Fabric Loader. This checks the client entry point, resources and transformed hooks without joining a world. The public release instructions below apply to the corresponding published source tag.

### Test a pair of clients

Run `python tools/interop/check.py build/Pocket-1.11.4-allowance.2-mc1.20.1.jar build/Pocket-1.11.4-allowance.2-mc1.21.11.jar` with JDK 25. Any two 1.11.4-allowance.2 client JARs work, including the 26.3 client and packaged editions. The first JAR hosts the loopback relay. Reverse the arguments to swap hosts.

The first test sends synthetic HD frames through isolated Cloud peers in memory. The second starts a guest JVM and checks numbers, a pending contact, messages, bidirectional video and hang-up over a local socket. Both use temporary identities. The tests require no live account, game installation or microphone.

## Build with local models

Use a local Ollama store containing the Qwen2.5 models listed in [bundle_models.py](bundle_models.py). The script checks the expected files and writes a separate JAR.

```
python bundle_models.py --model-store PATH --jar build/Pocket-1.11.4-allowance.2.jar --output build/Pocket-1.11.4-allowance.2-mc26.3.jar
```

The model files and their license belong in the full edition only.

## Working on Pocket

`python build.py --test` builds the 26.3 client and runs the programs listed in [checks.py](checks.py). They use temporary game profiles and local network connections. Run from a checkout with access to loopback. The [relay guide](RELAY.md#local-tls-checks) covers the optional TLS fixture.

[GuideCheck.java](tools/GuideCheck.java) renders a temporary phone profile. Compile it against the built client and corresponding Minecraft and Fabric dependencies. Run `dev.pocket.GuideCheck` with a new scratch directory as its only argument. Keep it separate from your actual Minecraft profile.

The resources in `src/main/resources` include the finished artwork. To regenerate the original gallery, install Pillow and NumPy and run `python -B art/gallery.py`.

The [standalone relay](RELAY.md) is for older private connections. The current client uses Pocket Cloud. The hosted service runs separately.

## Reproduce the 1.11.3 downloads

Check out the `v1.11.3` tag in a Git clone. The [release workflow](.github/workflows/pocket-release.yml) runs on Windows with Python 3.11.9 and Temurin 25.0.2+10. Use the same versions for a byte comparison.

1. Build all three clients as described above. The 26.3 build also creates the standalone relay.
2. Run `python tools/package_release.py` to prepare the six JARs in an empty `build/release` directory. To use local model blobs, pass `--model-store PATH`. Use `--slim-only` for just the clients without models.
3. After a full build, run `python tools/release_extras.py`. It reads the source tree from the current Git commit, packages the legacy relay and adds both ZIPs to `SHA256SUMS.txt`.
4. Compare the finished files with the [published checksums](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/download/v1.11.3/SHA256SUMS.txt). [VERIFY.md](VERIFY.md) also covers GitHub’s signed build record.

## Run a release

The publishing workflow accepts stable version numbers only. The monthly credits preview uses the local build commands above.

For a fresh version, update all three clients, the download links and the notes under `docs/releases`. Test the changes before publishing. In **Actions → Build and verify Pocket → Run workflow**, select **main** and check **Publish a NEW version**. The workflow checks calls between the clients, signs the six JARs, both ZIPs and the checksum file, verifies their source commit and compares the draft uploads with the local files before publishing. It refuses to replace an existing tag.

To verify a published version, select its release tag and leave publishing unchecked. The build must match all nine public downloads, including the source archive. A checkout with later documentation changes has a different source archive.

## Older releases

The 1.11.0 tag predates the release tools. Use the [original verification commit](https://github.com/willhw09-max/Minecraft-Phone-mod/tree/0f9996957058fd2f125285265027aa60fc1d034a) and its [build instructions](https://github.com/willhw09-max/Minecraft-Phone-mod/blob/0f9996957058fd2f125285265027aa60fc1d034a/BUILDING.md) to reproduce those six clients.
