# Camera Measure: brief for Grok

Camera Measure is a **native Android phone app** (Kotlin, ARCore, OpenGL ES 2). All development is for Android. The older website code at the root of this repository is no longer being developed.

## Status: version 1.4, read this first

- **All four modes are built and work together in one installable app:** length, object, pit and room. No file is partial or missing. Do not start over, or rewrite a mode from this brief.
- This brief leaves the code out so that it fits in one message. **Ask for the files you need** from the list below before proposing changes to them.
- Already in place: autofocus, anchors, taps handled on the GL thread, no readings or taps while tracking is lost, a unit choice that is remembered, undo, a mode switcher, a lock pulse, slow-down and low-light hints, saved rooms, and an AR details panel.
- **The next step is checking accuracy on a real phone**, not more features.

## What it does

- **Measure a length.** Point 1 locks to the real spot. A green line follows from it to the centre of the camera view, with the live distance just above the line. A second tap sets point 2.
- **Measure an object.** Four taps give the width, height and depth of a box, cooler or piece of furniture: two bottom front corners, the top front edge, then the top back edge. All of them can be seen from the front.
- **Measure a pit.** Mark two corners along one edge of a pit, trench or hole, then the opposite edge, then a spot at the bottom. The app gives length, width, depth and volume. **Depth only** skips the length and width. Volume assumes a rectangle with straight sides and a flat bottom, and is shown in cubic metres, or in cubic feet and cubic yards.
- **Measure a room.** Mark each corner on the floor, close the outline, aim at the top of a wall for the height (or type it), then add doors and windows. The app makes a floor plan, a 3D view that turns when dragged, floor area, perimeter, wall area and volume.
- Rooms are saved on the phone. A plan can be shared as a PDF or a picture.
- Units: cm, mm, m, in, ft.

## Design direction

The user wants the kinds of features that room-measuring apps such as AR Plan 3D offer, **without copying them**. Use original code, wording, layout, icons and artwork. Do not take text, images or screen designs from another app.

## How it works

- `ArActivity` handles camera permission, installing ARCore, the session and the labels. `TapeActivity`, `BoxActivity`, `PitActivity` and `RoomActivity` build on it.
- `ArRenderer` draws the camera image and runs once per frame on the GL thread. `TapeRenderer`, `BoxRenderer`, `PitRenderer` and `RoomRenderer` build on it.
- `RoomCapture` (in `Room.kt`), `BoxCapture` and `PitCapture` (in `Pit.kt`) hold the room, object and pit logic with no Android or AR code, so they can be tested.
- The mode switcher shows only before anything is placed, so a stray tap cannot lose a measurement.
- Holding a finger on the hint at the top shows AR details: tracking state, number of surfaces, what the ring is aimed at and how far away, autofocus and depth.
- `PlanDrawing.kt` draws the plan and 3D view for both the screen and the shared sheet.

## Rules

1. Keep `focusMode = AUTO`. ARCore's default is fixed focus, which blurs anything close. This was the user's main complaint.
2. Points are ARCore anchors or are relative to one. Never store a point as a screen position.
3. ARCore objects may only be used on the GL thread. Queue taps with `onNextFrame`.
4. Show no reading and place no point while tracking is lost.
5. Room corners always land on the floor, so room mode cannot measure an object. Objects use the nearest level surface, which may be a table or truck bed. Room corners use the lowest floor surface extended to the walls, because ARCore's floor outline usually stops short of them.
6. ARCore often stretches the ground surface across a hole. `Pit.bottom` skips that false ground, and trusts measured depth when the phone has it. The rim corners use ground level itself, as the far side of a hole often has no surface to hit.
7. A room's shape uses metres: x to the right and y down on the plan, seen from above.
8. Text the user sees goes in `strings.xml`.
9. Give complete files, not fragments.

## Build and test

In `android/`: `./gradlew testDebugUnitTest lintDebug assembleDebug`. The app file is `app/build/outputs/apk/debug/app-debug.apk`. It needs Android 8 or later and a phone that supports ARCore.

## Not checked yet

The room maths, saving, drawing and screen layouts are covered by tests. On a real phone, a user's screenshot of version 1.0 showed a sharp camera image, points in place and a live label. Accuracy has **not** been checked against a tape measure, and object mode (version 1.1) and pit mode (versions 1.2 and 1.3) have not been confirmed on a phone.

## Not built yet

Saving objects and pits, pits with sloped sides or odd shapes, automatic room scanning, several rooms in one home plan, moving a corner after saving, side views of walls, material costs, and DWG export.

## Phone checklist

1. Something 4 to 12 inches away stays sharp.
2. A placed point is still in the right spot after walking away and back.
3. Covering the camera removes the reading and blocks taps.
4. Three known lengths, each measured three times, compared with a tape measure.

## Files

All are in `android/app/src/main/java/app/camerameasure/`.

| File | What it holds |
|---|---|
| `ArActivity.kt` | Permission, ARCore setup, mode switcher, moving labels, AR details, remembered unit |
| `ArRenderer.kt` | Camera image, frame loop, finding surfaces, lock pulse, tracking problems |
| `TapeActivity.kt`, `TapeRenderer.kt` | Length mode |
| `BoxActivity.kt`, `BoxRenderer.kt`, `BoxCapture.kt` | Object mode |
| `PitActivity.kt`, `PitRenderer.kt`, `Pit.kt` | Pit mode |
| `RoomActivity.kt`, `RoomRenderer.kt`, `Room.kt` | Room mode and the saved room format |
| `RoomStore.kt` | Saved rooms, one JSON file each |
| `PlanActivity.kt`, `PlanDrawing.kt`, `PlanExport.kt`, `RoomView.kt` | Floor plan, 3D view, PDF and picture |
| `Geometry.kt` | Points, lines of sight, projection, label placement |
| `LengthUnit.kt` | All number formatting |
| `Shapes.kt` | OpenGL drawing |
| `MainActivity.kt` | Start screen |

Layouts and text are in `android/app/src/main/res/`, and tests in `android/app/src/test/`.
