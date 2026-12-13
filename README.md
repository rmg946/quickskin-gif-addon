# Quick Skin GIF (addon)

Import an animated GIF as a skin from Quick Skin's own menu. Fabric 26.3 down to 1.21.11 (built with Java 25; the 1.21.11 jar targets Java 21), Quick Skin installed.

## Use
- Skin menu: the import dialog lists `.gif` files, and you can drop a `.gif` onto the menu.
- After the import the skin is worn at once, through Quick Skin's own apply: in a world it is sent to the server like any skin change (others then see its first frame).
- The GIF shows as a normal skin tile (first frame) and animates in the list, the preview and on your player.
- Copies are kept in `config/quickskin-gif/<hash>.gif`; delete one to turn that skin back into a still skin.
- Each GIF frame is read as a 64x64 skin texture (other sizes are stretched). Limits: 8 MiB, 256 frames, 16 GIF skins.

## Everyone sees the animation (addon on the server too)
Install the addon (and Quick Skin) on the Fabric server. Whenever you wear a GIF skin, your client sends the GIF to the
server in chunks (`quickskin_gif:chunk`), and the server relays it to every player who has the addon; players who join later
get it too. Changing to another skin sends `quickskin_gif:clear`. Players without the addon keep seeing the first frame.

- Only GIFs up to 1 MiB are shared (about 35 packets); a bigger one stays local and the log says so.
- The server keeps one GIF per online player in memory only, drops it when the player leaves, and accepts one finished upload per 2 s per player.
- The server does not decode the GIF: each client decodes it with its own limits and ignores a broken one.

## Build
One jar per Minecraft version: 26.3 (default), 26.2, 26.1.2, 26.1.1, 26.1 and 1.21.11.

```
# put that version's Quick Skin Fabric jar in libs/<version>/ , then:
gradle build -Pmc=26.2
# every version, one after the other:
for v in 26.3 26.2 26.1.2 26.1.1 26.1 1.21.11; do gradle build -Pmc=$v || break; done
```
Run Gradle with Java 25 (Loom needs it) for every version, 1.21.11 included. Jars land in `build/libs/quickskin-gif-<version>-<addon version>.jar`. Use `gradle wrapper` once if you want `./gradlew`.

What differs between versions is kept small: `build.gradle` holds the pins (loader, Fabric API, Java, remap), `src/net-old` and
`src/net-new` hold the two names of Fabric's packet registry, and the dialog mixin copes with both of Quick Skin's file dialogs.
26.4 is not supported (its texture API changed).

CI: `.github/workflows/build.yml` builds all six versions in parallel (each downloads its Quick Skin jar from Modrinth) and uploads one artifact per version.
Self-checks (decoder and packet chunking): `javac -d out src/main/java/dev/quickskin/gif/GifFrames.java src/main/java/dev/quickskin/gif/GifTransfer.java checks/dev/quickskin/gif/*.java && java -ea -cp out dev.quickskin.gif.GifFramesCheck && java -ea -cp out dev.quickskin.gif.GifTransferCheck`

fully vibe coded
