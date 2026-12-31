# Check your Pocket download

Get the JAR from [Pocket 1.11.0 on GitHub](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/tag/v1.11.0). You can check it before putting it in Minecraft. You don’t need to run the mod or connect to Discord.

## Check a file on Windows

1. Open the folder containing the JAR. Right-click an empty space and choose **Open in Terminal**. Use PowerShell.
2. Run the command below. Replace the example name with the file you downloaded.

```powershell
(Get-FileHash -LiteralPath '.\Pocket-1.11.0-mc26.3-slim.jar' -Algorithm SHA256).Hash
```

3. Compare all 64 characters with the matching filename in [SHA256SUMS.txt](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/download/v1.11.0/SHA256SUMS.txt). Uppercase and lowercase are equivalent. If the numbers don’t match, leave the file out of your mods folder.

## Verify the signed build

The [GitHub Actions rebuild](https://github.com/willhw09-max/Minecraft-Phone-mod/actions/runs/52941088780) compiled the public source for all three Minecraft versions and reproduced the six 1.11.0 downloads byte for byte. [View GitHub’s signed record](https://github.com/willhw09-max/Minecraft-Phone-mod/attestations/89322139).

For a check on your own computer, use a recent [GitHub CLI](https://cli.github.com/) and sign in with `gh auth login` if prompted. This example checks the 26.3 Slim JAR. Substitute any other 1.11.0 Pocket client JAR to verify it.

```text
gh attestation verify Pocket-1.11.0-mc26.3-slim.jar --repo willhw09-max/Minecraft-Phone-mod --signer-workflow willhw09-max/Minecraft-Phone-mod/.github/workflows/pocket-release.yml --source-digest 0f9996957058fd2f125285265027aa60fc1d034a --deny-self-hosted-runners
```

The command checks the signature, your file’s SHA-256, the repository, the workflow and the exact build commit. The signed build covers the three Slim and three Full client JARs. It doesn’t cover the private relay ZIP or the hosted Cloud service.

## What the check tells you

The original release came first. GitHub Actions rebuilt it later, after the [workflow](.github/workflows/pocket-release.yml) and [packaging script](tools/package_release.py) were added. The Java source is unchanged from the [1.11.0 tag](https://github.com/willhw09-max/Minecraft-Phone-mod/tree/v1.11.0). [See the changes since the original release](https://github.com/willhw09-max/Minecraft-Phone-mod/compare/v1.11.0...0f9996957058fd2f125285265027aa60fc1d034a).

A matching signature shows where the file came from. It can’t guarantee that the software is safe. If your antivirus flags a file, leave it blocked and [report the filename and detection name](SECURITY.md). Keep passwords and profile files private.

[Build Pocket yourself](BUILDING.md) · [Privacy](PRIVACY.md) · [Back to Pocket](README.md)
