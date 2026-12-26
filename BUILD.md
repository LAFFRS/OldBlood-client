# Building the OldBlood desktop client

RuneLite 1.13.10 (BSD licence, `LICENSE`) with OldBlood's changes, plus the small `OldBlood.jar` launcher.
Players download only `OldBlood.jar`; it fetches the client from the game server, and the OldBlood HD
plugin downloads only when a player switches it on.

## How updates reach players

1. Push to this repo (LAFFRS/OldBlood-client, branch `main`).
2. Within about 5 minutes the VPS notices, builds the client and the launcher, and swaps them into its
   download folder (`deploy/windows-vps/update-client.ps1` in the server repo). No game server restart.
3. The next time a player opens OldBlood.jar, it downloads only the files that changed. If the launcher
   itself changed, it downloads the new launcher, closes, and the new one takes the old one's place and
   carries on. Players never need a new OldBlood.jar by hand.

The built jars are not put on GitHub: they include Jagex's injected client, and this repo is public.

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
- `:launcher:jar` makes `oldblood-launcher/build/libs/OldBlood.jar` (about 57 KB). The jar is reproducible:
  the same source always gives the same file, so its SHA-256 only changes when the launcher changes.
  `bootstrap.json`'s `"launcher"` entry holds that version, size and SHA-256. A launcher whose own jar
  differs updates itself. The version number (`launcherVersion` in `oldblood-launcher/build.gradle.kts`)
  is only for people to read.
- `oldblood/publish.sh [hd-folder]` puts both into `server/data/client-files/`. It builds the new set in
  `client-files.next`, checks every jar against `bootstrap.json`, and then swaps the folders, so a player
  never downloads half an update. It keeps everything else in the folder, such as OldBlood HD. With a
  folder given (at home the default is `D:/OldBlood-117HD/dist`), it also replaces OldBlood HD from there
  when `oldblood-hd.jar` matches `oldblood-hd.json`'s sha256. Pass `""` to leave HD alone. It is safe
  while the server runs. Players get the new client the next time they start the launcher, and the new
  HD the next time they switch it on.
- `oldblood/build-windows.ps1` (PowerShell, JDK 21+) makes `oldblood-launcher/build/windows/OldBlood-Windows.zip`:
  an `OldBlood` folder with `OldBlood.exe`, the launcher and a cut-down Java 21 (`runtime\`), about 46 MB. It is
  for players whose Java is too old (java.com's "latest" is still Java 8, which gives "A Java Exception has
  occurred"): they unzip it and double-click `OldBlood.exe`. The launcher inside keeps itself up to date and starts
  the client with the bundled Java. Built with jlink and jpackage, no WiX, so it is a zip rather than an installer.
  `publish.sh` copies it into client-files when the build made one; the VPS builds it after every client build.

## Standard Client or Custom Client (the launcher's box)

After its own update check, and before it downloads the client, the launcher asks in its window which client
to start: **Standard Client** (this one) or **Custom Client (Alpha Release)**, OldBlood's optional 3D client
for 64-bit Windows. "Remember my choice" keeps the answer in `.oldblood/launcher.properties` (`client=standard`
or `client=custom`); the box is then skipped. "Change client" in the launcher's window or starting with
`--choose` brings the box back. On anything but 64-bit Windows the Custom button is greyed ("Windows only").

- "Change client" is there for as long as a remembered choice is being followed: the checks, the Standard
  client's download and the wait until the game's window appears. A press forgets the remembered choice.
  Before the Standard client's program has been started, the box comes up at once (a running download is
  stopped; what was already downloaded is kept). After that it says "You will be asked next time"
  (`ChangeClient`).
- A press stops a game file's download within a few milliseconds, however slow or silent the server is:
  the request runs on a thread of its own and is simply left behind (`Download`). Nothing is closed from
  another thread; doing that while the server's answer arrived made the JDK throw a NullPointerException
  and ended the launcher with "OldBlood could not start". The first request of all ("Checking for
  updates...", up to ten seconds when the server does not answer) is not cut short: the box needs its answer.
- The way back from a remembered Custom client: before it is started the window says "Starting the Custom
  Client..." for four seconds with "Change client" as a big button in the middle
  (`ClientChoice.CUSTOM_WAIT_MILLIS`, `Launcher.customWait`). And the choice is forgotten, so the next start
  asks again, when the Custom client does not start (not there, fails its check, closes at once) or its
  `OldBlood.exe` ends with an error within twenty seconds of its start (`ClientChoice.CUSTOM_WATCH_MILLIS`;
  the launcher stays on without a window for that long). Ending with code 0 does not count: `OldBlood.exe`
  ends by itself about twelve seconds after it has opened the game, and at once when it hands over to a
  newer `OldBlood.exe`.
- `--standard` answers "Standard Client" for one start: no box, nothing remembered or forgotten. For scripts
  and tests. `--choose` and `--standard` are never given to the client, and never to another launcher as
  arguments: when a launcher hands over to the server's launcher (which may be an older one, after a
  rollback) they travel as `-Doldblood.choose=true` / `-Doldblood.standard=true`, which an older launcher and
  the client ignore (`LauncherArgs`).
- Closing the box with the X closes the launcher; nothing is started (the owner's decision). That is one
  line: `ClientChoice.CLOSING_THE_BOX_STARTS_STANDARD` (true = start the Standard client instead). While
  the Custom client is being fetched, closing the window stops the fetch and closes the launcher too.
- The whole choosing step runs inside `ClientChoice.safely`: whatever it throws is logged in
  `.oldblood/launcher.log` and the Standard client starts as if the box did not exist.

- `ClientChoice`: the deciding and the settings file, no windows. `ChooserPanel`: the box. `CustomClient`:
  getting the Custom client's own small launcher, `OldBlood.exe`, into `.oldblood/custom` and starting it; from
  there that program fetches and updates the game itself (in `%LOCALAPPDATA%\OldBloodGodot`).
- A file is only started after a check: its SHA-256 is the one pinned in `CustomClient.LAUNCHER_SHA256`, or the
  one named in the Custom client's file list (`list.txt` + `list.sig`), which must be signed with the release key
  whose public half is `CustomClient.KEY_MODULUS`. The second way keeps things working when `OldBlood.exe` has
  replaced itself with a newer one, or a newer one is put up before this launcher is rebuilt. When the Custom
  client's `OldBlood.exe` is rebuilt, update the pinned SHA-256 anyway; when its release key changes, the key
  here must change with it or no download passes.
- Anything going wrong (no internet, a file that fails the check, a start that fails, a fetch that takes
  longer than `CustomClient.MOST_WAIT_MILLIS`, one minute) is one line in the box, and the player can pick
  the Standard client. What `OldBlood.exe` prints when started goes to `.oldblood/custom-start.log`.
- Where `OldBlood.exe` is downloaded from is `oldblood.customUrl` in `oldblood.properties`, bundled into
  the launcher (the owner's decision: the address is in this repo so the Custom button works everywhere).
  What is fetched from there is only ever run after the check above. `-Doldblood.customUrl=...` overrides
  it for a test; `"custom": {"url": ...}` in the server's bootstrap.json is used when the setting is empty.
- Tests: `gradle --offline :launcher:test`. They never open a window; the box and the progress view with
  "Change client" are painted into `oldblood-launcher/build/chooser/*.png` to look at. In tests the
  launcher's folder is `build/test-home`, never the real `.oldblood`. `DownloadTest` runs a small server on
  this PC (127.0.0.1 only) and presses "Change client" 360 times around the moment its answer arrives.

## OldBlood HD files

The HD plugin is built separately (117 HD plus OldBlood's trees and grass; see `D:\OldBlood-117HD`,
`tools\build-1.6.sh`). The contract is `dist/oldblood-hd.jar`, a normal RuneLite plugin jar, and
`dist/oldblood-hd.json`: `{ "version": "...", "sha256": "<sha256 of the jar>", "pluginClass": "rs117.hd.HdPlugin" }`.

**HD is updated by hand.** It isn't in any repo, and the VPS's automatic builds keep whatever is in
`client-files\hd`. To ship a new HD: at home, run `publish.sh` (it copies from `D:/OldBlood-117HD/dist`).
On the VPS, copy `oldblood-hd.jar` and `oldblood-hd.json` into `C:\OldBlood\server\data\client-files\hd`.
Copy the jar first and the json last: the json is what tells players a new version exists.

## What the server serves (`server/plugins/oldblood/clientfiles`)

`/api/client-files` on the game port: `launcher` (OldBlood.jar for players), `windows` (OldBlood-Windows.zip), `bootstrap`,
`repository/<jar>`, `gateway` (`{ port, modulus }`; only the gateway key's public modulus is read), and
`hd/manifest` / `hd/jar`. The jars are streamed through the content API's file answers
(`ContentApi.file`), which needed an engine change, so this needs a server restart to go live.

## What OldBlood changed in RuneLite

- `client/oldblood/OldBlood.java`: the host setting.
- `client/rs/ClientLoader.java`: loads only OldBlood's jav_config (no Jagex or RuneLite fallbacks), looks the
  host name up and gives the game client its IPv4 address (the OSRS client refuses host names that aren't
  Jagex's), and asks the server for the gateway port and key.
- `client/rs/OldBloodClassLoader.java`: loads the injected OSRS client with five constants changed: the login
  RSA modulus becomes the gateway's, port 43594 becomes the gateway port, the host check is opened, and the
  disk cache's largest group grows from 1,000,000 to 16,000,000 bytes (OldBlood's item definitions, index 2
  group 10, with the Ancient Curses, are 1.1 MB; the game refused to save them: "[cache io] ... 2,10,..."). The
  game only starts when its address is a Jagex domain, 192.168.1.x or 127.0.0.1 ("invalidhost"), so a real
  server's IP was refused. In the class holding that check, "127.0.0.1" becomes "", which every address
  ends with. No RSProx, hosts file or admin rights needed.
  The disk cache's index files may reach 16 MiB instead of 1 MiB: OldBlood's own models have ids up to 372,000, whose
  place in the model index lies past 1 MiB, and the game deletes an index file over its limit when it starts. Every start
  then downloaded all the models again (99 MB) and `jagexcache` grew by 123 MB, up to 1 GB.
  It also lets animations whose frames sit in groups above 32767 play: the client split frame ids with
  `id >> 16`, so such a group went negative and the game crashed ("Cannot read the array length",
  error_game_crash) the moment one played, e.g. the Chaotic and pre-EoC crossbows' attack (seq 24230,
  frame group 46965). Where that shift feeds the frame loader, `ishr` becomes `iushr` (35 sites in classes
  od, abf and nn; the log says how many in which class).
- `client/rs/CartPatches.java`, `client/rs/CartSeats.java`: up to six players ride a horse and cart on one tile,
  each posed into their own seat (idle sequences 50120-50137, as in the browser client's `cartSeats.ts`).
  `CartPatches` points eleven places in classes mc, eu, xy, dw and da at `CartSeats`: riders are let off the
  one-player-a-tile rule and the five-objects-a-tile limit, keep their pose in a crowd of over 200, have names
  and hits over their seat and are in the menu once each; zones just off the screen are drawn while a cart is
  near. `client/rs/CartTrailer.java` turns the horse first and lets the cart, with everyone in it, follow like a
  trailer (the browser's `cartTrailer.ts`). Everybody else is drawn as before. The places are checked before they are
  changed, and are for revision 243 only: after a new injected client, `CartSeatsTest` and `CartSceneTest` say which
  have moved.
- `client/ui/ClientUI.java`, `client/rs/RSAppletStub.java`: if the game ever fails to start, players get an
  OldBlood error dialog instead of a silent crash.
- `client/RuntimeConfigLoader.java`: doesn't fetch RuneLite's live runtime config. It carries Jagex outage
  notices and would mark this client "outdated" once Jagex moves past revision 243.
- `client/hiscore/HiscoreClient.java` (plus `HiscoreResponse`, `HiscoreResult`, `HiscoreEndpoint`): every
  hiscore lookup, including right-click Lookup, the HiScore panel and chat commands such as `!lvl`, asks
  the OldBlood server (`/api/hiscores/player/<name>` on the host setting's HTTP port), never Jagex. The
  endpoint enum has no web addresses left. `HiscoreResult` also carries the player's difficulty mode and
  account type.
- `client/plugins/hiscore/HiscorePanel.java`: no Normal/Ironman/Deadman/... selector and no boss, clue or
  activity rows (OldBlood has one table and only skills). A line under the search box shows the player's
  difficulty and account type, "<name> isn't on the OldBlood hiscores.", or "Can't reach the OldBlood
  hiscores right now."
- Own folder, fresh start: `RuneLite.RUNELITE_DIR` (and `OldBlood.DIR`, the launcher's folder and the
  log files in `logback.xml`) is `~/.oldblood`, never the player's real `~/.runelite`, so RuneLite's
  settings, profiles, plugins and sign-ins never come across. Nothing is copied from `~/.runelite` (the
  upstream jagexcache copy is gone). The Plugin Hub is off (`OldBlood.PLUGIN_HUB`): no Hub tab, and no Hub
  plugin loads even when a profile lists one. Test: `OldBloodHomeTest`.
- `client/plugins/oldbloodhd/`: the OldBlood HD switch (download, SHA-256 check, cache in
  `.oldblood/hd`, load and unload). `PluginManager.conflictsForPlugin` lets the switch and the HD
  plugin share the name "OldBlood HD".
- Branding: window title, icons and splash (`ui/runelite_*.png` from `oldblood/art`), error dialogs, Discord
  rich presence off.
- `runelite-client/build.gradle.kts`: bundles `oldblood.properties`; the `oldbloodClientFiles` task.
- `oldblood-launcher/`: the launcher (no libraries; Java 11+). It updates itself: it downloads the new
  OldBlood.jar into `.oldblood/launcher`, checks it, and starts it with `--oldblood-replace`. The
  new one waits for the old one to close (Windows locks a running jar) and then copies itself over the
  old file. If that copy fails, for example in a read-only folder, the game still starts with the new
  launcher, and the next start tries again. Its log is `.oldblood/launcher.log`.
- `oldblood/publish.sh`: publishes the build (above). `.gitattributes` keeps it LF so Git Bash can run it.
- `client/plugins/oldblood/OldBloodLoginPlugin.java` (hidden, always on): the login screen. The owner's art
  (`oldblood/art/login-screen.png`, bundled by `build.gradle.kts`) is the title-screen background, scaled to
  fill 765x503 without stretching, under the game's own login box. It then moves (`OldBloodLoginMovie.java`):
  each scene is `oldblood/art/login-*.frames`, 8 seconds of 765x503 JPEGs at 12 a second (picture count, then
  each one's length and bytes), named in `SCENES`; a thread unpacks them and it is all freed on logging in. The
  logo is only `oldblood/art/login-logo.png`: replace that file to change it (any shape, it is fitted). The
  "Moving background" tick at the bottom left (config `oldbloodlogin.movingBackground`) keeps the still picture. The first start of each day opens with
  the dragon film (`OldBloodOpeningFilm.java`, `oldblood/art/opening-*`: 20 pictures a second and two sounds);
  config `oldbloodlogin.openingFilmDay` holds the day it last played. The game's logo is blanked and painted
  over with the art each frame (`callback/Hooks.java` `oldBloodTitlePainter`), and the fire is off. The
  welcome screen (login screen 0) is skipped to the username/password box (screen 2), and the first-run
  terms screen (12) has its Accept pressed for the player. The world switcher button is painted over and
  its clicks are blocked. Revision 243 names used: `by.cg` (login screen number, multiplier -1968146077),
  `by.cx/cu/cf` (message lines), `br.ct` (logo sprite). Check them when updating RuneLite.
- `client/plugins/worldhopper/WorldHopperPlugin.java`: off and hidden (it lists Jagex's worlds).
  `client/plugins/loginscreen/LoginScreenPlugin.java`: leaves the background and fire alone unless its own
  background option is set.
- `client/plugins/oldblood/OldBloodPlugin.java` (+ `OldBloodConfig`, `OldHits`, `OldHitOverlay`, images in
  `resources/.../plugins/oldblood`): the "OldBlood" plugin, see the checklist below.

## OldBlood features checklist

What the browser client (`client/game/plugins/oldblood/`) and the old OldBlood RuneLite client (the jar
in this repo's history, commits d7fa533, 115b24c, e6e72d7, eefef21, f3cb631) had, and where each is now.

| Feature | Status |
|---|---|
| x10 hits and HP orb (option `x10`) | Ported: OldBlood plugin. Hitsplat values are multiplied as they arrive; the HP orb shows boosted HP x10. On by default. |
| Pre-EoC (Necrotic) health bars (option `necroticBars`) | Ported: sprite overrides 2176/2177 with `bar_front.png`/`bar_back.png`. On by default. |
| Pre-EoC hitsplats with style icons (option `oldHits`) | Ported: `OldHitOverlay` with the old `hit_*.png` pieces; the stock hitsplat is ended at once. On by default. |
| `::x10`, `::hpbars`, `::oldhits`, `::oldblood` | Ported: flip/list the options in chat, never sent to the server. |
| Teleports spell (Minigame Teleport renamed, own description and icon) | Ported: objs 33138-33141, params 597-602 set as they load. The server still opens its Teleports menu. |
| In-game Old Blood options (old client: Settings menu and Settings page rows) | Ported as right-click options on the Settings button; also the RuneLite plugin settings. The rows inside the game's Settings page were left out (built from widgets, fragile). |
| Login hint in chat | Ported: once per session after login. |
| OldBlood logo and window title (d7fa533) | Already covered: branding (window title, icons, splash). |
| Old login screen and its art (115b24c) | Left out on purpose: replaced by the owner's new art and the game's own login box. |
| Zeal icon, prayer-book tooltip, quick-prayer names (115b24c, f3cb631) | Already covered by the game: revision 243 has the Zeal prayer itself (its own sprites and varbits 16577/16578), and the server swaps it in for Piety. The old client's Piety-to-Zeal text and icon hack is not needed. `zeal.png` is kept in the resources. |
| Game frame option (2005 / 2010 frames) | Left out: the browser client didn't port it either; needs interface art. |
| Java 11+ (e6e72d7) | Nothing to port: this launcher and client already run on Java 11 and newer. |

## Updating RuneLite

Take the new RuneLite tag's source, re-apply the files above (search for "OldBlood"), and check that the
injected client still has exactly one 1024-bit hex modulus constant, the 43594 port constants and the "invalidhost" check
(`OldBloodClassLoader` logs "login key set in client class ..." and "host check opened in client class ..."). The gateway's
revision must match the injected client's.
