<!--
Modrinth / CurseForge 用の紹介文。
- Summary（短い説明、Modrinth は 256 文字まで）は下の「Summary」をそのまま使う。
- Description（本文）は「Description」の見出しより下を貼り付ける。
-->

## Summary

Build Japanese-style elevators in Minecraft 1.21.1 with NeoForge. Customize the car and landings, add Japanese announcements and chimes, and coordinate up to eight elevators with group control.

---

## Description

# Real Elevator

**Real Elevator** brings realistic, Japanese-style elevators to Minecraft.

Call a car from the hall, choose a floor inside, and watch the doors start to open just before you arrive. The control panels, indicators and fittings use Minecraft's 16px pixel-art style.

> **Version 1.0.1** for Minecraft 1.21.1. Please back up your worlds before updating and report any issues you find.

## Features

### Realistic operation
- **Collective control**: the car answers hall calls and car calls in order along its direction of travel, just like a real elevator.
- **Smooth rides**: the car follows a deterministic S-curve motion profile (acceleration and jerk limits), carrying players and mobs with it.
- **Stops on the way** when a new call comes in and there is still room to slow down.
- **Double-press to cancel** a destination. Press an already lit floor button twice within half a second.
- Use the optional **Elevator Operation Switch** to take a car in and out of service with redstone.
- **Group control** coordinates up to 8 cars. A new hall call favors a car already serving that floor in the requested direction until its doors are more than 80% closed. Cars closing with the buzzer sounding are excluded from this preference. Otherwise, the group estimates which available car can arrive soonest. A hall lantern shows the assignment immediately.

### Doors
- Center-opening, two-speed side-opening and four-panel center-opening doors.
- Through-type (front and rear) and adjacent-side entrances.
- An optional door-open extension button holds the doors open for 60 seconds. Wheelchair controls give passengers more time to board and slow down normal closing.
- **Automatic nudging** sounds a buzzer and closes the doors slowly after five sensor-triggered reversals during normal closing or 60 seconds without fully closing. Tapping Close while the beam is blocked doesn't count as a reversal.
- **Hold Close for 5 seconds** while the beam is blocked to start closing slowly with the buzzer sounding. Keep holding to bypass the beam. Releasing the button or looking away restores the sensor. If the beam is blocked then or becomes blocked again, the buzzer stops and the doors reopen. If the beam stays clear, the doors finish closing slowly with the buzzer sounding.
- Both modes ignore requests to reopen the doors. Contact with a door's safety shoe always reopens them. Automatic nudging retries after reopening. In manual mode, the buzzer stops and you must release Close and hold it again for 5 seconds to retry.

### Models and installation
- Car sizes from P-6 to P-30, normal and high-speed specifications, and an observation (glass) car.
- **Wizard-style installation**: place the Installer, register stop floors with the Floor Marker, choose the model and design in the settings screen, check the hologram preview, and press *Install*. Guide rails, landing doors, buttons and indicators are placed all at once.
- Hold a full block in your off-hand during installation to build the shaft walls. If you don't have enough matching blocks, installation proceeds without the walls.
- Right-click a landing door frame with the **Maintenance Wrench** to change the design, adjust settings, manage permissions or dismantle the elevator. Dismantling returns the Installer, any fitted Power Module and the materials used for rails and landing doors. Shaft walls stay in place.
- Unlock **high-speed operation** by fitting a **Power Module** before installation. Craft it from Compressed Redstone, Blaze Rods, Nether Quartz and Gold Ingots.

### Design
- Choose materials for the car walls, transom, doors, floor, baseboards, landing frames and landing walls. Pick a ceiling lighting style, handrail layout and door window size.
- Built-in presets (Standard, Apartment, Office, Luxury, Observation) and data-pack presets.
- Different landing designs per floor.
- Original building blocks: woodgrain panels, stainless steel (hairline, mirror, etched), bronze and black stainless, vinyl flooring.
- Save and share settings with the **Specification** item or profile files.

### Indicators, chimes and announcements
- Floor indicators and hall lanterns with amber, white or blue lights.
- **Four chime types** — a soft bell and three melody-IC style electronic chimes — with a short shaft reverb baked in, so they sound like they are ringing in a real elevator hall. Chime settings are shared across a group.
- Japanese voice announcements ("◯階です。", "上へ参ります。", "ドアが閉まります。").
- **VOICEVOX integration** (optional): connect a locally running VOICEVOX engine to read announcements in any speaker's voice, including free-form floor names. Falls back to the bundled voice when the engine is not running.

## Getting started

1. Craft an **Elevator Installer** and place it in the landing wall at the lowest stop. This floor is registered automatically.
2. Right-click the Installer with a **Floor Marker** to link it. Stand on each additional floor within 16 blocks horizontally of the Installer and right-click to register it. Right-click again to remove it. Choose 2–18 stops in total, at least 4 blocks apart.
3. Right-click the Installer to open the settings screen and choose the model, doors, speed, floor names and design.
4. Clear any obstructions marked in red in the preview. In Survival, gather the iron ingots and redstone dust shown in the settings screen for the guide rails and landing doors. Press **Install**.

You can craft everything from vanilla resources. Recipes appear in the recipe book as you collect ingredients.

## Compatibility

- Minecraft **1.21.1** with **NeoForge 21.1.255** or later for that Minecraft version.

## Credits

- Bundled voice: **VOICEVOX:冥鳴ひまり** (VOICEVOX: Meimei Himari)
- When using the VOICEVOX integration, please follow the terms of use of each character.
- This mod is not affiliated with any real elevator manufacturer. No real manufacturer logos or sounds are used — all chimes are synthesized from scratch.

## License

MIT License — source code on [GitHub](https://github.com/Lausiv1024/RealElevator).
