# Building the OldBlood desktop client

RuneLite 1.13.10 (BSD licence, `LICENSE`) with OldBlood's changes, plus the small `OldBlood.jar` launcher.
Players download only `OldBlood.jar`; it fetches the client from the game server, and the OldBlood HD
plugin downloads only when a player switches it on.

## The one setting

`oldblood.properties` (this folder) holds the server address, `oldblood.host` (now `oldblood.duckdns.org`),
and its HTTP port (`oldblood.httpPort`, 43705). The client and the launcher both bundle it. To use another
server without rebuilding, start the launcher with `java -Doldblood.host=localhost -jar OldBlood.jar`.
Everything else is asked from that host: the gateway's port and public login key come from
`/api/client-files/gateway`, so they never need a rebuild.

## Build

Needs JDK 11+ (built with Temurin 21) and Gradle 8.x. Gradle 9 doesn't work (RuneLite's build uses
`exec {}`). The wrapper wants Gradle 8.8, but any 8.x install works, e.g.
`C:\Users\PC\oldprojectold\OldBlood\build-tools\gradle-tools\gradle-8.12`. Every dependency is already in
the Gradle cache, so `--offline` works on this PC.

```bash
cd runelite-client
gradle --offline :client:oldbloodClientFiles :launcher:jar
bash oldblood/publish.sh            # copies everything into server/data/client-files
```

- `:client:oldbloodClientFiles` makes `runelite-client/build/oldblood/client/`: `repository/` (the client
  jar and its 48 libraries, about 31 MB) and `bootstrap.json` (their names, sizes and SHA-256).
- `:launcher:jar` makes `oldblood-launcher/build/libs/OldBlood.jar` (about 55 KB).
- `oldblood/publish.sh [hd-folder]` copies both into `server/data/client-files/`. It also copies OldBlood HD
  from `D:/OldBlood-117HD/dist` (or the folder given) if `oldblood-hd.jar` matches `oldblood-hd.json`'s
  sha256. It is safe while the server runs. Players get the new client the next time they start the
  launcher, and the new HD the next time they switch it on.

## OldBlood HD files

The HD plugin is built separately (117 HD plus OldBlood's trees and grass; see `D:\OldBlood-117HD`,
`tools\build-1.6.sh`). The contract is `dist/oldblood-hd.jar`, a normal RuneLite plugin jar, and
`dist/oldblood-hd.json`: `{ "version": "...", "sha256": "<sha256 of the jar>", "pluginClass": "rs117.hd.HdPlugin" }`.
Then run `publish.sh`.

## What the server serves (`server/plugins/oldblood/clientfiles`)

`/api/client-files` on the game port: `launcher` (OldBlood.jar for players), `bootstrap`,
`repository/<jar>`, `gateway` (`{ port, modulus }`; only the gateway key's public modulus is read), and
`hd/manifest` / `hd/jar`. The jars are streamed through the content API's file answers
(`ContentApi.file`), which needed an engine change, so this needs a server restart to go live.

## What OldBlood changed in RuneLite

- `client/oldblood/OldBlood.java`: the host setting.
- `client/rs/ClientLoader.java`: loads only OldBlood's jav_config (no Jagex or RuneLite fallbacks), looks the
  host name up and gives the game client its IPv4 address (the OSRS client refuses host names that aren't
  Jagex's), and asks the server for the gateway port and key.
- `client/rs/OldBloodClassLoader.java`: loads the injected OSRS client with two constants changed: the login
  RSA modulus becomes the gateway's, and port 43594 becomes the gateway port. No RSProx needed.
- `client/RuntimeConfigLoader.java`: doesn't fetch RuneLite's live runtime config. It carries Jagex outage
  notices and would mark this client "outdated" once Jagex moves past revision 243.
- `client/plugins/oldbloodhd/`: the OldBlood HD switch (download, SHA-256 check, cache in
  `.runelite/oldblood/hd`, load and unload). `PluginManager.conflictsForPlugin` lets the switch and the HD
  plugin share the name "OldBlood HD".
- Branding: window title, icons and splash (`ui/runelite_*.png` from `oldblood/art`), error dialogs, Discord
  rich presence off.
- `runelite-client/build.gradle.kts`: bundles `oldblood.properties`; the `oldbloodClientFiles` task.
- `oldblood-launcher/`: the launcher (no libraries; Java 11+).

## Updating RuneLite

Take the new RuneLite tag's source, re-apply the files above (search for "OldBlood"), and check that the
injected client still has exactly one 1024-bit hex modulus constant and the 43594 port constants
(`OldBloodClassLoader` logs "login key set in client class ..." when it patches one). The gateway's
revision must match the injected client's.
