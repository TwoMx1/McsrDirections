# MCSR Directions

A small standalone Minecraft Java Edition travel helper. Enter a target X and Z, then press F3+C briefly in Minecraft. The app reads the copied position and facing from your clipboard and shows horizontal distance, target yaw, and how far to turn. Press F3+C again to refresh while travelling.

## Run

Install Java 17 or newer, then double-click `McsrDirections.jar`, or run `java -jar McsrDirections.jar`.

1. Open a world in Minecraft Java Edition and enter the target X and Z in the app.
2. Briefly press F3+C in the game. Do not hold it: holding the keys can trigger Minecraft's debug crash.
3. Read the distance and aim guidance. Press F3+C again after moving or turning to update it.

Coordinates are used directly in the current dimension; this version does not convert between the Nether and Overworld. The target is horizontal (X/Z); altitude and pitch are not used. If automatic clipboard reading fails, use **Read clipboard**. Clipboard access requires a graphical desktop session. The app does not predict strongholds or track movement continuously.

## Build

With a JDK installed, from PowerShell:

```powershell
./build.ps1
```

This produces `McsrDirections.jar` without external dependencies.

Inspired by [Ninjabrain Bot](https://github.com/Ninjabrain1/Ninjabrain-Bot), particularly its clipboard-based travel guidance. This project is independently implemented.
