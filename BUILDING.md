# Building Pocket

Use Python 3.11 or newer and a JDK 25 installation. Set `JAVA_HOME` to the JDK directory. Run commands from the root of this checkout. The JDK can build all three targets.

## Build one edition

| Minecraft | Prepare once | Build | Output in `build/` |
| --- | --- | --- | --- |
| 26.3 | `python dependencies.py` | `python build.py` | `Pocket-1.11.0.jar` and `relay.jar` |
| 1.21.11 | `python port121/deps.py` | `python port121/build.py --probe` | `Pocket-1.11.0-mc1.21.11.jar` |
| 1.20.1 | `python port120/deps.py` | `python port120/build.py --probe` | `Pocket-1.11.0-mc1.20.1.jar` |

The scripts use `deps`, `mc12111` and `mc1201` next to the checkout. Set `POCKET_TOOLS` to the parent of an existing cache to build with it. Keep downloaded Minecraft files, mappings and model weights out of the repository.

These commands build the slim client. Release filenames include the game version and `-slim` so you can tell them apart. The two ports adapt the same sources in `src/main` and remap them for the target game. Their runtime targets are Java 21 and 17 respectively. Use Java 25 for the 26.3 build and the standalone private relay.

## Build with local models

Use a local Ollama store containing the Qwen2.5 models listed in [bundle_models.py](bundle_models.py). The script checks the expected files and writes a separate JAR.

```
python bundle_models.py --model-store PATH --jar build/Pocket-1.11.0.jar --output build/Pocket-1.11.0-mc26.3.jar
```

For another Minecraft version, substitute its input JAR and choose a different output filename. The model files and their license belong in the full edition only.

## Working on Pocket

`python build.py --test` builds the 26.3 client and runs the programs listed in [checks.py](checks.py). They use temporary game profiles and local network connections. Run from a checkout with access to loopback. The [relay guide](RELAY.md#local-tls-checks) covers the optional TLS fixture.

[GuideCheck.java](tools/GuideCheck.java) renders a temporary phone profile. Compile it against the built client and corresponding Minecraft and Fabric dependencies. Run `dev.pocket.GuideCheck` with a new scratch directory as its only argument. Keep it separate from your actual Minecraft profile.

The resources in `src/main/resources` include the finished artwork. To regenerate the original gallery, install Pillow and NumPy and run `python -B art/gallery.py`.

For a private network, use [relay.jar](RELAY.md). The hosted Pocket Cloud service runs separately.

## Reproduce the published downloads

The [release workflow](.github/workflows/pocket-release.yml) uses a Windows GitHub runner with Python 3.11.9 and Temurin 25.0.2+10. Use the code at the [verified build commit](https://github.com/willhw09-max/Minecraft-Phone-mod/tree/0f9996957058fd2f125285265027aa60fc1d034a) to reproduce 1.11.0. The original tag predates the packaging tool.

1. Build all three clients using the commands above. The optional launch probes can be omitted.
2. From the repository root, run `python tools/package_release.py` to create all six JARs in an empty `build/release` directory. The tool fetches the model data from the Ollama registry. Use `--model-store PATH` to use existing model files or `--slim-only` to skip the model downloads.
3. For 1.11.0 the script checks each file against the [original SHA-256 list](tools/packaging/1.11.0/SHA256SUMS.txt). A single difference stops the build.

The files under `tools/packaging/1.11.0` record ZIP entry order, timestamps and text line endings from the original archives. They let a later build reproduce the original packaging. Java classes come from compilation. Full adds the pinned model data, license, model settings and upstream manifests. The workflow checks the public release digests before it signs anything.

## Running a release

In **Actions → Build and verify Pocket → Run workflow**, select **main**. Leave publishing unchecked for a verification run. The workflow compiles each client, builds Slim and Full, signs the results and checks every JAR against the repository, workflow and commit.

For a new version, update the version in all three builds, the output filenames and the download links before running the workflow. Test the new version first. Select **Publish a NEW version** only when the release is ready. The separate publishing job rechecks the signed JARs, uploads them with their checksums to a new draft, then publishes and verifies the release. It does not replace an existing tag. GitHub locks the assets after publication. The optional private relay is a separate build.

[Verify a download](VERIFY.md) · [Back to Pocket](README.md)
