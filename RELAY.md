# Hosting a private relay

> These steps describe older private connections. Pocket 1.11.3 uses [Pocket Cloud](CLOUD.md) in Wi-Fi & calling.

Use a shared relay for group calls, Snap or messages that wait for an offline friend. The host can see network addresses, messages, photos and call media. Only join a host you trust. If you just want to call one friend, try [Pocket Cloud](CLOUD.md) or [direct pairing](PAIRING.md).

## Host from Minecraft

1. Connect both computers to the same trusted LAN or private VPN. Open **Settings → Wi-Fi & calling**. Choose **Stay offline** if the Cloud notice appears.
2. Open **Guest invites & hosting → Host**. Pick the address on the network your group shares. Start hosting and enter a friend’s exact Minecraft username.
3. Send that person their invitation privately. Your friend opens **Guest invites & hosting → Join → Paste invite**. Compare the host fingerprint through another trusted channel before joining.
4. Add each other in Contacts. Wait for acceptance before calling. Every guest needs a separate invitation.

Keep the host’s Minecraft session open. Stopping the host disconnects guests. Starting a new session requires new invitations. Check the displayed ports. The usual guest port is TCP 24751 and the usual pairing port is 24752. Pocket doesn’t open router ports or set up a VPN for you.

## Run a standalone relay

The [standalone relay ZIP](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/download/v1.11.3/Pocket-1.11.3-relay.zip) for older private clients includes `relay.jar`. Extract it into its own folder outside `mods`. Run it with Java 25 and always use the same working directory. Back up the `pocket-relay` directory while the process is stopped. It contains the accounts, numbers and saved history.

For a local setup, replace the names with exact in-game usernames.

```text
java -jar relay.jar add Alice
java -jar relay.jar add Bob
java -jar relay.jar serve
```

Each `add` prints one personal token. Share it with the named player only. Names are case-sensitive and support 1–16 letters, digits and underscores. The relay uses the token to identify an account. Anyone with that token can use it.

The default listener accepts connections from the same computer. Under **Wi-Fi & calling → Advanced**, enter `127.0.0.1`, port `24751`, an empty fingerprint and your token. Choose **Connect**. Only one session can use an account at a time.

Stop the server with **Ctrl+C** before adding users. Never reassign an existing name to a different person. That name can still have a message history.

## Friends on separate computers

Remote connections need TLS. On a private LAN or VPN, create a certificate once with the JDK’s `keytool`. Choose a private password. Use the host’s actual LAN or VPN address in place of the example.

```text
keytool -genkeypair -alias pocket -keyalg EC -groupname secp256r1 -storetype PKCS12 -keystore pocket.p12 -validity 365 -dname "CN=Pocket"
java -jar relay.jar serve 24751 192.168.1.40 pocket.p12
```

Enter the keystore password when prompted. Keep both the password and `pocket.p12` private. On subsequent starts, run only the `serve` command. For unattended use, the server can read `POCKET_STOREPASS` from its environment.

- Share the host address, port and the **SHA-256 certificate fingerprint** printed at startup. Verify the full fingerprint independently. Limit inbound connections to the intended private network.
- In **Advanced**, enter the address without a URL prefix, the port and all 64 hexadecimal digits of the fingerprint. Paste the personal token last. Changing the host or fingerprint clears the token.
- A certificate change requires everyone to check the new fingerprint. Only leave the fingerprint empty on a remote connection if you have a publicly trusted certificate and a matching DNS name.

### Standalone invitations

For a new account on a reachable TLS relay, stop the relay and run the following in its working directory. Replace the example name, DNS hostname, port and fingerprint.

```text
java -cp relay.jar dev.pocket.RelayInvite Alex relay.example.org 24751 CERTIFICATE_SHA256
```

The hostname must be a full DNS name of up to 48 characters. Restart the server with the existing TLS settings. Give the printed invite to the named person only. On Windows, a guest who joined with a standalone `pocket-tls1` invitation can choose **Manage guest connection → Save network**. One saved network is available per profile. Rejoin from **Guest invites & hosting → Saved network**. **Forget** removes that saved invitation.

## When a connection fails

| Message | Check |
| --- | --- |
| Invalid account or token | Use the exact name and a fresh copy of that player’s token. Restart after adding an account. |
| Account already connected | Disconnect the other session and try again. |
| TLS failed | Compare the address, fingerprint, expiry and clock with the host. |
| Relay unavailable | Check the host’s working directory, address and listening port. A guest who uses `127.0.0.1` is connecting to their own computer. |

A shared relay supports group calls of up to five people including pending invitations. Everyone who joins can hear or see the streams you enable. The host can keep a limited message history. See [Privacy](PRIVACY.md) for details.

## Local TLS checks

For development only, use a fresh folder and a disposable certificate. Never use this fixture for hosting. Follow [Building Pocket](BUILDING.md) first.

```powershell
New-Item -ItemType Directory -Path build/nettest -Force
keytool -genkeypair -alias test -keyalg EC -keystore build/nettest/loopback.p12 -storetype PKCS12 -storepass test-only -dname CN=localhost -validity 2 -ext SAN=IP:127.0.0.1
$env:POCKET_TEST_CERT = (Resolve-Path build/nettest/loopback.p12).Path
python build.py --test
```
