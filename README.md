# Chest Waypoints (Fabric, Minecraft 26.3)

Client-side only. Draws a beacon-style beam (plus a "Chest 42m" label) above the nearest chests
so you can find spots in your builds again. The nearest chest is gold, the rest are cyan.
You can also pick any entities (mobs, players, item frames, ...) and they get lime green beams
that follow them around. Nothing is sent to the server.

## Build
Needs JDK 25.

    ./gradlew build

The mod jar is `build/libs/chestwaypoints-1.0.0.jar`. Drop it in your `mods` folder next to
Fabric API for 26.3 (and Fabric Loader 0.19.5 or newer).

## Build with GitHub (no setup on your PC)
1. Create a new GitHub repository and upload everything in this folder (keep the hidden `.github` folder).
2. Open the **Actions** tab. The build starts on its own after the upload, or click **build** > **Run workflow**.
3. When the run finishes, open it and download **chestwaypoints-jar** under Artifacts.
   Unzip it and use `chestwaypoints-1.0.0.jar` (ignore the `-sources` jar).

## Controls
Options > Controls > Key Binds > "Chest Waypoints" > "Open Chest Waypoints Menu" (default: B).
Rebind it like any other key. Pressing it opens a menu where you can:

- turn all waypoints on or off
- choose which blocks get waypoints: chests, trapped chests, ender chests, barrels, shulker boxes
- pick which entities get waypoints: "Select Entities..." opens a searchable list of every entity type
- change the detection range (16 to 256 blocks, in steps of 16)

Your choices are saved to `config/chestwaypoints.properties` and remembered between launches.
Each beam starts at the block the chest is in and goes straight up.

## Tweaks
The constants at the top of `ChestWaypointsClient.java` control how many waypoints show at once
(blocks: 5, entities: 10), beam height, and whether labels show.
To add another block type to the menu, add one line to `WaypointTarget.java` and one line to the lang file.
