# Check your Pocket download

Start with the [Pocket 1.11.3 release](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/tag/v1.11.3). You can do these checks before opening the file or putting it in Minecraft.

## Check the file on Windows

Open the folder containing your download, right-click an empty space and choose **Open in Terminal**. In PowerShell, replace the example filename with yours.

```powershell
Get-FileHash -Algorithm SHA256 -LiteralPath '.\Pocket-1.11.3-mc26.3-slim.jar' | Select-Object -ExpandProperty Hash
```

Find that exact filename in [SHA256SUMS.txt](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/download/v1.11.3/SHA256SUMS.txt). All 64 characters should match. Capitalization doesn’t matter. Slim and Full have different hashes, even for the same Minecraft version.

On macOS use `shasum -a 256 Pocket-1.11.3-mc26.3-slim.jar`. On Linux use `sha256sum Pocket-1.11.3-mc26.3-slim.jar`.

**If the hash differs**, leave the file out of your mods folder. Check the version and edition, then download the file again from the release page.

## Verify the signed build

The [GitHub Actions build](https://github.com/willhw09-max/Minecraft-Phone-mod/actions/runs/53032450097) ran from [commit 30cd6f8](https://github.com/willhw09-max/Minecraft-Phone-mod/commit/30cd6f86837d4496a216b2f883283332e800179a). Open its [signed build record](https://github.com/willhw09-max/Minecraft-Phone-mod/attestations/89539098) to find the digest for your download. The record covers the six client JARs, the standalone relay ZIP, the Pocket source ZIP and the checksum file. GitHub’s automatically generated source archives and the hosted Pocket Cloud service are separate.

To check your own copy, use a recent [GitHub CLI](https://cli.github.com/). Sign in with `gh auth login` if prompted. These PowerShell commands check your file against the [Pocket release workflow](.github/workflows/pocket-release.yml).

```powershell
$repo = 'willhw09-max/Minecraft-Phone-mod'
$commit = '30cd6f86837d4496a216b2f883283332e800179a'
gh attestation verify Pocket-1.11.3-mc26.3-slim.jar --repo $repo --signer-workflow "$repo/.github/workflows/pocket-release.yml" --source-digest $commit --deny-self-hosted-runners
```

To check the release itself and confirm the file belongs to it, run these two commands in the same folder.

```powershell
gh release verify v1.11.3 --repo $repo
gh release verify-asset v1.11.3 Pocket-1.11.3-mc26.3-slim.jar --repo $repo
```

A matching signature identifies the build that produced the file. If your antivirus flags something, leave it blocked and [report the filename and detection name](SECURITY.md). Keep passwords and profile files private.

## Checking an older copy

The [1.11.0 signed record](https://github.com/willhw09-max/Minecraft-Phone-mod/attestations/89322139) covers its six JARs. The [original instructions](https://github.com/willhw09-max/Minecraft-Phone-mod/blob/0f20f2c0b4ce6621532e8a2f7fd37138153a0eed/VERIFY.md) use the later rebuild commit, which differs from that release’s tag.

[Build Pocket yourself](BUILDING.md) · [Privacy](PRIVACY.md) · [Back to Pocket](README.md)
