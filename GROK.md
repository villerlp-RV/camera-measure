# Camera Measure: brief for Grok

Camera Measure is a **native Android phone app** (Kotlin, ARCore, OpenGL ES 2). All development is for Android. The older website code at the root of this repository is no longer being developed.

## Status: version 1.24, read this first

- **All six modes are built and work together in one installable app:** length, height, object, pit, depth and room. Depth is new in 1.6. No file is partial or missing. Do not start over, or rewrite a mode from this brief.
- Version 1.22 is on the `main` branch, approved by the user. 1.23 and 1.24 are on `claude/android-app`, where new work goes, and are not yet approved for `main`.
- `LOG.md` keeps the history: features by version, failures and their causes, readings, tests to do and decisions.
- Ignore any earlier brief that mentions `ArOverlay.jsx`, `useArMeasure.js` or other `.jsx` files. They belong to the old website.
- This brief leaves the code out so that it fits in one message. **Ask for the files you need** from the list below before proposing changes to them.
- Already in place: autofocus, anchors, taps handled on the GL thread, no readings or taps while tracking is lost, a unit choice that is remembered, undo, a mode switcher, a lock pulse, slow-down and low-light hints, saved rooms, and an AR details panel.
- **The next step is checking accuracy on a real phone**, not more features. See the readings below. There are too few to build a fixed correction into the app. The user sets their own with Calibrate.

## Versions

1.9 Calibrate. 1.10 drop-down list of modes. 1.11 refuses when AR's position cannot be trusted. 1.12 no second Object corner behind the first. 1.13 depth dial. 1.14 too-close check on more phones. 1.15 a finished length keeps its reading. 1.16 descriptions, saved list, new start screen. 1.17 pit gauge log. 1.18 live floor area. 1.19 ignores stretched flat surfaces, and warns of a base that is too near. 1.20 shows AR's later figure for a length. 1.21 Object depth fix, areas, 3D box, PDF report. 1.22 Corroded area. 1.23 room scan. 1.24 guessed walls stay marked, and Calibrate refuses a doubted reading. `LOG.md` has the details.

## What it does

- **Measure a length.** Point 1 locks to the real spot. A green line follows from it to the centre of the camera view, with the live distance just above the line. A second tap sets point 2.
- **Measure a height.** The first tap locks a base point, usually on the floor. The live reading is only the vertical distance from there up to where the ring is aimed. The second tap freezes it.
- **Measure an object.** Four taps give the width, height and depth of a box, cooler or piece of furniture: two bottom front corners, the top front edge, then the top back edge. All of them can be seen from the front.
- **Measure a pit.** Mark two corners along one edge of a pit, trench or hole, then the opposite edge, then a spot at the bottom. The app gives length, width, depth and volume. A dial shows the same depth as the figures, and is no more accurate. **Depth only** skips the length and width. Volume assumes a rectangle with straight sides and a flat bottom, and is shown in cubic metres, or in cubic feet and cubic yards.
- **Pit gauge log.** The user's pits are corrosion in metal, far too shallow for a phone camera to measure. So the depth is read off a real pit gauge and typed in. An inspection holds the part's name, wall thickness, minimum wall and gauge, and its pits, each with a depth, position, note, time and photo. The app shows the deepest pit on a dial, the wall left, the wall loss and which pits are below the minimum, and makes a PDF report. **Never fill these depths from AR**, and do not judge whether a part is fit for use. Depths are stored as whole 0.1 microns (`GaugeUnit`), so neither inches nor millimetres are rounded.
- **Corroded area.** From a photo, new or from the gallery, with something of known size lying flat beside the corrosion: a bank card, letter paper, a 3 in square note, or two marks on a ruler with the length between them typed in. Only the ruler takes a typed size, so use it when a note is not exactly 3 in. The user drags circles onto its corners. The app outlines rust by color, and gives the length and width of the tightest rectangle round each patch, and its area. A slider tightens or loosens the outline. A tap adds a spot of any color, and a finger stroke adds or rubs out. It saves like any other measurement, with the PDF report. It sees color and nothing else: it cannot tell rust from brown paint or dirt, gives no depth, and does not judge the part. **Keep AR out of it.**
- **Measure depth from a surface.** The first tap locks any flat surface, such as a wall, panel or floor. The second gives how far a spot is in or out from it, measured square to the surface.
- **Measure a room.** Mark each corner on the floor, close the outline, aim at the top of a wall for the height (or type it). The floor area shows in square feet from the third corner on, so the height is not needed for it. The height can also be taken early, by aiming straight up from the corner just marked. After that, add doors and windows. The app makes a floor plan, a 3D view that turns when dragged, floor area, perimeter, wall area and volume.
- **Scan a room.** In Room mode, **Scan the room automatically** finds the walls and ceiling while the user sweeps the phone round and walks a little. Lines, lengths, floor area and a small plan follow live. Green walls were seen, and amber ones are only guessed. A length is marked ? when its own wall or one beside it was guessed. The marks stay on the saved plan and what is shared, where a line explains the dashes and the ?, and says that the area, perimeter and volume are guesses too. Those totals have no ? of their own yet. Rooms saved by older versions open as before. **Finish scan** turns the result into an ordinary room, which can be undone, given doors and windows, and saved. If no ceiling was found, the height is aimed at or typed.
- **Saved measurements.** The camera button asks for a description, which can be left empty. The start screen lists them, to open, share, edit or delete. The figures stay as they were shown, in the unit used then.
- **Calibrate.** In Length mode, measure something at least 2 ft long, tap **Calibrate** and type its real length. Every mode is then corrected by that one factor, which is kept until it is reset. A correction over 10% is refused, as it means a point landed in the wrong place. So is a reading that the app doubts: one where AR has since moved the points enough to change it by over 3%, or 6 mm if that is more. The start screen and saved pictures say when readings are corrected.
- **Save a picture.** The camera button at the top right, in every mode, saves the camera view with its lines and labels to the phone's gallery, with a strip below for the mode, figures, date, app version and AR details. On Android 9 and older it opens the share sheet instead.
- Units: cm, mm, m, in, ft.

## Design direction

The user wants the kinds of features that room-measuring apps such as AR Plan 3D offer, **without copying them**. Use original code, wording, layout, icons and artwork. Do not take text, images or screen designs from another app.

## How it works

- `ArActivity` handles camera permission, installing ARCore, the session and the labels. `TapeActivity`, `HeightActivity`, `BoxActivity`, `PitActivity`, `DepthActivity` and `RoomActivity` build on it.
- `ArRenderer` draws the camera image and runs once per frame on the GL thread. `TapeRenderer`, `HeightRenderer`, `BoxRenderer`, `PitRenderer`, `DepthRenderer` and `RoomRenderer` build on it.
- `RoomCapture` (in `Room.kt`), `HeightCapture`, `BoxCapture`, `DepthCapture` and `PitCapture` (in `Pit.kt`) hold the logic for each mode with no Android or AR code, so they can be tested.
- The mode switcher is a drop-down list. It shows only before anything is placed, so a stray tap cannot lose a measurement.
- Holding a finger on the hint at the top shows AR details: app version, tracking state, number of surfaces, what the ring is aimed at and how far away, focus distance, tilt between AR's up and the phone's own, how far the phone has moved, autofocus and depth.
- `ArActivity.capture` copies the camera surface with `PixelCopy`, because drawing the views leaves it blank. `Snapshot` adds the labels and the strip, and saves the result.
- `PlanDrawing.kt` draws the plan and 3D view for both the screen and the shared sheet.

## Rules

1. Keep `focusMode = AUTO`. ARCore's default is fixed focus, which blurs anything close. This was the user's main complaint.
2. Points are ARCore anchors or are relative to one. Never store a point as a screen position.
3. ARCore objects may only be used on the GL thread. Queue taps with `onNextFrame`.
4. Show no reading and place no point while tracking is lost.
5. Room corners always land on the floor, so room mode cannot measure an object. Objects use the nearest level surface, which may be a table or truck bed. Room corners use the lowest floor surface extended to the walls, because ARCore's floor outline usually stops short of them.
6. ARCore often stretches the ground surface across a hole. `Pit.bottom` skips that false ground, and trusts measured depth when the phone has it. The rim corners use ground level itself, as the far side of a hole often has no surface to hit.
7. Height mode reads the top where the centre of the view crosses the upright line above the base. It does not use a surface hit there, because the top of a wall or post is an edge and the phone often hits what is behind it.
8. Depth mode takes the surface's direction from ARCore when it has found a flat surface. Otherwise it fits one to nine spots around the centre, and refuses if they are not flat. A fit within 5 degrees of level or upright is made exact.
9. Take no measurement when the phone is too close. `CloseCheck` compares where the lens is focused with where ARCore says the surface is, because ARCore can lock onto something behind a close target. Where the phone gives no real focus distance, it uses how near the lens is to its closest focus.
10. People aim at edges, where ARCore often sees what is behind. `EdgeCheck` compares distances around the aim ring and takes the nearer surface at an edge. A steep flat surface is not an edge.
11. A room's shape uses metres: x to the right and y down on the plan, seen from above.
12. In Room mode, aim is not carried through a wall to the floor behind it. The phone seeing something more than 1 m above the floor, nearer than that floor point, counts as a wall.
13. Everything on the GL thread is in uncorrected AR metres. `ArActivity.scale` is applied only where a length is shown, or a room saved. Never scale twice.
14. ARCore can report TRACKING while its idea of the room is wrong. `TrustCheck` refuses to measure when AR's up and the gravity sensor differ by over 3 degrees for half a second, or when the phone has moved less than 20% of the distance to the target (at most 60 cm). `findSurface` gives nothing while the distance jumps by over 10%. A finished length keeps the reading from the moment of the lock (`LockedLength`), as AR goes on moving its anchors.
15. Text the user sees goes in `strings.xml`.
16. Give complete files, not fragments.
17. `RoomScan` holds all the logic for finding a room, with no Android or AR code. `ScanEye` only feeds it raw depth and AR's flat surfaces. A wall that was not seen must stay amber, and is never shown as found. `Room.guessed` keeps that in the saved room.

## Build and test

In `android/`: `./gradlew testDebugUnitTest lintDebug assembleDebug`. The app file is `app/build/outputs/apk/debug/app-debug.apk`. It needs Android 8 or later and a phone that supports ARCore.

## Not checked yet

The maths, saving, drawing and screen layouts are covered by tests. Accuracy is not proven in any mode. The user's readings are in the table below and, in full, in `LOG.md`.

- **Seen working on a phone:** sharp focus, points locked in place, the live label, saved pictures, and in 1.19 the locked reading with its warning.
- **Length:** tried on rulers, small items, a cabinet and a table. It has missed the targets more than once.
- **Height:** tried on a leaning laptop lid, and on two real walls that both read wrong (390.9 in and 35.5 in). The fixes have not been tried on a phone.
- **Object:** one cabinet, with a wrong depth. Fixed in 1.21, not confirmed.
- **Room:** tried once by hand, in 1.8. Scanning has not been tried.
- **Pit:** tried once, on a zip tie, which is too small for it. **Depth**, Calibrate and Corroded area have no checked reading.
- Only one reading, the table, is known to be from 1.19. None is from 1.20 or later.

## Not built yet

Pits with sloped sides or odd shapes, finding doors and windows by itself in a scan, several rooms in one home plan, moving a corner after saving, side views of walls, material costs, and DWG export.

## Phone checklist

The user runs this on 1.24. **Reset Calibrate first, and leave it reset for every test**, so that the readings show the phone's own error. Do each test three times, placing every point again. Write down the tape's figure, the app's figure, and any warning. When a length shows a warning, wait a few seconds and save a picture, as the warning gives AR's later figure. That also answers T19.

1. **Length.** About 12 in, 3 ft and 6 to 7 ft. Aim for within 1/2 in on the first two and 1 in on the longest. These are targets, not proven results.
2. **Height.** A real upright wall or door frame. Walk up to the wall first with its foot in view, so that AR sees the floor there. Then measure from about 5 ft and about 10 ft back. If the two differ, AR's level or floor is off.
3. **Object.** A box or cabinet with its width, height and depth taped.
4. **Room.** A simple four-sided room, marked by hand once and scanned three times. Tape two walls and the ceiling height.
5. **Depth.** From a wall to the front of something that stands out from it, such as a cabinet.
6. **Pit.** A square box or trench at least 6 in deep. For a round bucket use **Depth only**, as the volume assumes a rectangle.
7. **Corroded area.** Cut an L out of orange or brown paper: a 4 in square with a 2 in square taken from one corner. Lay it flat beside a bank card. It should read 4 by 4 in and 12 in². Then try real rust. This mode does not use AR or Calibrate.
8. **Basics.** Things 4 to 12 in away look sharp. A point is still in place after walking away and back. Covering the camera for 5 seconds takes the reading away.

Calibrate only after all of this, and only if the lengths are all off by about the same percentage.

Keep every reading rather than an average. Off by the same percentage points to the phone's sense of scale, off by the same amount to points landing beside the spot, and scattered both ways to weak tracking.

## Readings so far

All are from the user's screenshots, and none is known to have used calibration. `LOG.md` has every one, R1 to R22.

| What | App | Real size | Version |
|---|---|---|---|
| 12-inch ruler, Length, two tries | 11.5 and 11.2 in | 12 in | 1.11 |
| Eight small items, Length | six within about 0.2 in, two out by 0.5 and 0.7 in | 0.9 to 3.1 in | 1.11 |
| Built-in cabinet, Length | 73.1 in | 70 in | 1.9 or 1.10 |
| Padded table, Length, with the app's warning showing | 26.3 in | 28 in | 1.19 |
| Laptop screen, Height, aimed at sticky notes | 9.6 in | about 9.1 in | 1.5 or later |
| Wall by a door, Height, AR had lost its level | 390.9 in | about 60 to 70 in | 1.9 or 1.10 |
| Wall by a door, Height, base probably too near | 35.5 in | 77-5/8 in | 1.16 or later |

## Known limits

- Expect errors of about half an inch at best, so small items such as zip ties and screws cannot be measured. Hold the phone at least 12 in (30 cm) away. The app refuses anything closer than 25 cm (10 in).
- Dark, glossy or very plain things, such as a switched-off screen, may not be seen at all, or may be placed at the wrong distance. A sticky note or a piece of tape on the spot helps. The edge check cannot help there.
- Height mode is for upright things. On something that leans back, looking down at it makes the reading too big. Use Length there.
- Calibration uses one reading, and corrects the phone's sense of scale and nothing else. Half an inch of aim error on 2 ft puts every later reading off by 2%, so use something long. The phone's sense of scale can also shift a little each time the app is opened, so check it against a tape now and then.
- On phones that do not report real focus distances, the lens check is rougher. It only catches a near focus with a far surface.
- Small holes, such as bolt holes, and shallow grooves cannot be measured. Pit mode ignores anything less than 3 cm (1.2 in) deep.
- AR's up can be off by up to 3 degrees before the app refuses. The base is locked to AR's floor surface, which is level in AR's own terms, or to a depth spot when there is none. By calculation, on a 78 in wall, 3 degrees costs about 1 to 2 in if AR has the floor right at the wall, and about 6 in from 5 ft back or 9 to 11 in from 10 ft back if it has the floor right only near the phone. The app cannot tell which case it is in, so no distance is best for both.
- Height mode needs the top to be straight above the base. If it is set back or leans, the reading is wrong.
- Object mode is for things with corners. A round object, such as a candle or pipe, has none. Use Height for its height, and Length across it.
- Object mode measures width at the bottom, so it reads low on an object that is wider at the top.
- Corroded area needs a flat surface and a photo from straight above. On a pipe, sizes round the curve read too small. The further the patch is from the card, and the bigger it is beside it, the less sure the size.
- A room scan only knows walls that meet at right angles, and takes walls less than 8 in (20 cm) apart as one. Slanted and curved walls need corners marked by hand. Plain, dark, glossy and glass walls may not be seen, and a tall wardrobe or cabinet looks like a wall. It reaches about 23 ft (7 m) from the phone. Phones without depth have only AR's flat surfaces to go on, so they will find less.
- Pit length and width are taken at the level of the first corner, so sloping ground throws them off.

## Ideas not decided

- A small-items mode for things under about 6 in. Corroded area in 1.22 already sizes a photo from a card, so it could be built on `FlatScale`. The user has not asked for it yet.

## Files

All are `.kt` files in `android/app/src/main/java/app/camerameasure/`.

- `ArActivity`: permission, ARCore setup, mode switcher, moving labels, AR details, remembered unit
- `ArRenderer`: camera image, frame loop, finding surfaces, lock pulse, tracking problems
- `TapeActivity`, `TapeRenderer`: length mode
- `HeightActivity`, `HeightRenderer`, `HeightCapture`: height mode
- `BoxActivity`, `BoxRenderer`, `BoxCapture`: Object mode
- `PitActivity`, `PitRenderer`, `Pit`: Pit mode
- `GaugeLog`, `GaugeLogActivity`, `InspectionActivity`, `GaugePitActivity`, `GaugeReport`: the pit gauge log: figures, checks and storage, its three screens, and the PDF
- `Corrosion`: sizing a flat photo from a card or ruler, finding patches by color, and measuring them. No Android code
- `CorrosionActivity`, `CorrosionView`: the corroded area screen, its handles, outlines and finger corrections
- `Photos`: turning a photo upright
- `UnitBox`: typed lengths with a changeable unit
- `DialView`: the dial in Pit mode and in the pit gauge log
- `DepthActivity`, `DepthRenderer`, `DepthCapture`: depth mode
- `RoomActivity`, `RoomRenderer`, `Room`: room mode and the saved room format
- `RoomScan`, `ScanEye`: finding a room's walls and ceiling by itself, and what the phone sees for it
- `BoxDrawing`: the 3D drawing of an object
- `MeasurementStore`, `MeasurementActivity`, `MeasurementReport`, `Describe`: saved measurements, their descriptions and their PDF report
- `RoomStore`: saved rooms, one JSON file each
- `PlanActivity`, `PlanDrawing`, `PlanExport`, `RoomView`: floor plan, 3D view, PDF and picture
- `Calibration`: the correction factor and its limits
- `Snapshot`: making and saving the picture of a measurement
- `DistanceCheck`: ignoring stretched flat surfaces, and checking a locked base
- `TrustCheck`: refusing to measure when AR's position cannot be trusted
- `AimAverage`: averaging the distance to a point, and keeping a finished length from changing
- `CloseCheck`: refusing to measure from too close
- `EdgeCheck`: choosing the object, not the background, at an edge
- `Geometry`: points, lines of sight, projection, label placement
- `LengthUnit`: all number formatting
- `Shapes`: OpenGL drawing
- `MainActivity`: start screen

Layouts and text are in `android/app/src/main/res/`, and tests in `android/app/src/test/`.
