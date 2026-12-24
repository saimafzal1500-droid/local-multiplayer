# Local Multiplayer

Host your singleplayer world from your own device and play it with friends over the internet. Each friend gets a Session ID that works once. No server to rent and no port forwarding.

For Minecraft Java 1.21.11 with Fabric Loader 0.17.3 or newer. The host and every friend need the mod.

## Install

**[Download local-multiplayer-fabric-1.21.11-1.1.1.jar](https://github.com/saimafzal1500-droid/local-multiplayer/raw/main/download/local-multiplayer-fabric-1.21.11-1.1.1.jar)** and put it in your `mods` folder. Fabric API and e4mc are already inside it.

## Play

1. Host: click **Local Multiplayer** at the top left, then **Host World**, and pick a world.
2. Host: copy the Session ID and send it to one friend.
3. Friend: open **Local Multiplayer > Join Worlds**, paste the ID and send the request.
4. Host: click **Accept**. The ID resets, so the next friend needs a new one.

You can also stop hosting, kick players and copy a ready-made invite. Up to 8 players, including the host.

## Good to know

- While you host with this mod, Minecraft does not check accounts. Anyone with a valid ID can ask to join under any name, so only accept people you expect.
- The connection goes through the relay run by [e4mc](https://e4mc.link), or directly between players when possible. If the relay can't be reached, the ID works on the same Wi-Fi only.
- The world runs on the host's device. When the host closes the game, everyone leaves.
- "Open to LAN" from the pause menu stays on your local network, even if you have e4mc installed separately.

## Who should host?

These are suggestions, not measured requirements.

- Let the friend with the strongest PC and the most stable internet host.
- For several friends, 16 GB RAM and a modern 4-core CPU are a comfortable choice.
- On a weaker PC, invite 1 or 2 friends, set the render distance to 6 to 8 chunks and close other apps.

## Credits

- [e4mc](https://github.com/vgskye/e4mc-minecraft-architectury) by skyevg, MIT License. Bundled with one part removed so it runs next to Krypton.
- [Fabric API](https://github.com/FabricMC/fabric) by FabricMC, Apache License 2.0. Bundled unchanged.
- The code of this mod and this page were written with Claude (AI).
