# Chest Waypoints (Fabric, Minecraft 26.3)

Client-side only. Draws a beacon-style beam (plus a "Chest 42m" label) above the nearest chests
so you can find spots in your builds again. The nearest chest is gold, the rest are cyan.
Trapped chests count too. Nothing is sent to the server.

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
Options > Controls > Key Binds > "Chest Waypoints" > "Toggle Chest Waypoints" (default: B).
Rebind it like any other key. The on/off state is remembered between launches.

## Tweaks
The constants at the top of `ChestWaypointsClient.java` control how many chests get a beam
(default 5), search range (default 128 blocks), beam height, and whether labels show.
