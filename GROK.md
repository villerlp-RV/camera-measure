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

## Versions, oldest first

- **1.9** Calibrate button, and wall height straight up from a room corner.
- **1.10** The mode buttons became a drop-down list.
- **1.11** Refuses to measure when AR's position cannot be trusted.
- **1.12** Object mode no longer takes a second corner that is behind the first.
- **1.13** Depth dial in Pit mode.
- **1.14** The too-close check works on phones that do not report real focus distances.
- **1.15** A finished length keeps its reading. Averages the distance to each point, and asks for more movement before measuring.
- **1.16** Typed descriptions with date and time, a list of saved measurements, and a new start screen with original icons (`ic_mode_*.xml`).
- **1.17** Pit gauge log, and a unit button on every typed length.
- **1.18** Live floor area in a room, always in square feet.
- **1.19** Points no longer land on a flat surface that AR has stretched past its edge. Warns when a height's base is too near.
- **1.20** Says what AR makes a finished length now, when that differs. The reading stays as locked: do not swap it for the later figure until T19 in `LOG.md` shows that it is better.
- **1.21** Object mode no longer takes the space in front of an object as its depth. Gives the top and front area, a plain 3D drawing of the box, and a PDF report of any saved measurement.
- **1.22** Corroded area, from a photo and not from AR.
- **1.23** Automatic room scanning. Only tried on made-up rooms, never on a phone.
- **1.24** Walls that a scan only guessed stay marked in the saved room, on the plan and in what is shared. Calibrate refuses a reading that the app itself doubts.

## What it does

- **Measure a length.** Point 1 locks to the real spot. A green line follows from it to the centre of the camera view, with the live distance just above the line. A second tap sets point 2.
- **Measure a height.** The first tap locks a base point, usually on the floor. The live reading is only the vertical distance from there up to where the ring is aimed. The second tap freezes it.
- **Measure an object.** Four taps give the width, height and depth of a box, cooler or piece of furniture: two bottom front corners, the top front edge, then the top back edge. All of them can be seen from the front.
- **Measure a pit.** Mark two corners along one edge of a pit, trench or hole, then the opposite edge, then a spot at the bottom. The app gives length, width, depth and volume. While the depth is measured, a dial in the top right corner follows it: one turn of the long hand is 1 ft and the small hand counts feet, or 1 m in metric units. It shows the same reading as the figures and is no more accurate. **Depth only** skips the length and width. Volume assumes a rectangle with straight sides and a flat bottom, and is shown in cubic metres, or in cubic feet and cubic yards.
- **Pit gauge log.** The user's pits are corrosion in metal, far too shallow for a phone camera to measure. So the depth is read off a real pit gauge and typed in. An inspection holds the part's name, wall thickness, minimum wall and gauge, and its pits, each with a depth, position, note, time and photo. The app shows the deepest pit on a dial, the wall left, the wall loss and which pits are below the minimum, and makes a PDF report. **Never fill these depths from AR**, and do not judge whether a part is fit for use. Depths are stored as whole 0.1 microns (`GaugeUnit`), so neither inches nor millimetres are rounded.
- **Corroded area.** From a photo, new or from the gallery, with something of known size lying flat beside the corrosion: a bank card, letter paper, a 3 in square note, or two marks on a ruler. The user drags circles onto its corners. The app outlines rust by color, and gives the length and width of the tightest rectangle round each patch, and its area. A slider tightens or loosens the outline. A tap adds a spot of any color, and a finger stroke adds or rubs out. It saves like any other measurement, with the PDF report. It sees color and nothing else: it cannot tell rust from brown paint or dirt, gives no depth, and does not judge the part. **Keep AR out of it.**
- **Measure depth from a surface.** The first tap locks any flat surface, such as a wall, panel or floor. The second gives how far a spot is in or out from it, measured square to the surface.
- **Measure a room.** Mark each corner on the floor, close the outline, aim at the top of a wall for the height (or type it). The floor area shows in square feet from the third corner on, so the height is not needed for it. The height can also be taken early, by aiming straight up from the corner just marked. After that, add doors and windows. The app makes a floor plan, a 3D view that turns when dragged, floor area, perimeter, wall area and volume.
- **Scan a room.** In Room mode, **Scan the room automatically** finds the walls and ceiling while the user sweeps the phone round and walks a little. Lines, lengths, floor area and a small plan follow live. Green walls were seen, and amber ones are only guessed. A length is marked ? when its own wall or one beside it was guessed. These marks stay on the saved plan, the 3D view and what is shared. **Finish scan** turns the result into an ordinary room, which can be undone, given doors and windows, and saved. If no ceiling was found, the height is aimed at or typed.
- **Saved measurements.** The camera button asks for a description, which can be left empty. The start screen lists what was saved, with its picture, reading, date and time. Opening one shows it larger, to share, edit the description or delete. The figures stay as they were shown, in the unit used then. A changed description does not alter the copy in the gallery.
- Rooms are saved on the phone, with a name, a description, and the date and time. A plan can be shared as a PDF or a picture.
- **Calibrate.** In Length mode, measure something at least 2 ft long, tap **Calibrate** and type its real length. Every mode is then corrected by that one factor, which is kept until it is reset. A correction over 10% is refused, as it means a point landed in the wrong place. The start screen and saved pictures say when readings are corrected.
- **Save a picture.** The camera button at the top right, in every mode, saves the camera view with its lines and labels to the phone's gallery, in an album called Camera Measure. The buttons are left out. A strip below gives the mode, the figures, the date and the app version, plus the AR details if they are showing. On Android 9 and older it opens the share sheet instead, as the gallery would need an extra permission there.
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

The user runs this. Do the length test first, because every mode uses the same tracking. **Reset Calibrate before it**, so that the readings show the phone's own error.

1. **Lengths.** Measure about 12 in, 3 ft and 6 to 7 ft, three times each, placing both points again every time. Compare with a tape measure. Aim for within 1/2 in on the first two and within 1 in on the longest. These are targets, not proven results.
2. **Focus.** Something 4 to 12 in away stays sharp.
3. **Locked points.** A placed point is still in the right spot after walking away and back.
4. **Lost tracking.** Cover the camera for about 5 seconds. The reading goes away and taps do nothing. A shorter cover may not show it, as the phone can coast on its motion sensors.
5. **Height.** A real upright wall or door frame, standing on the floor, about as far back as it is tall. Aim the base at the floor, not at furniture.
6. **Object.** A box or cabinet with its width, height and depth taped.
7. **Room.** A simple four-sided room, marked by hand and then scanned. Tape two walls and the ceiling height.
8. **Depth.** From a wall to the front of something that stands out from it, such as a cabinet.
9. **Pit.** A bucket, box or trench at least 6 in deep.
10. **Corroded area.** One patch, with a bank card beside it, checked with a ruler.

Calibrate only after the length test, and only if all the lengths are off by about the same percentage.

Keep every reading rather than an average, because the pattern shows the cause:

| Pattern | Likely cause |
|---|---|
| All off by about the same percentage | The phone's sense of scale |
| All off by about the same amount | Points landing slightly off the aimed spot |
| Scattered both ways | Weak tracking or unsteady taps |

## Readings so far

All are from the user's screenshots. The ruler, lid and zip tie rows are from version 1.3 or earlier. The Height mode rows are from 1.5 or later, but the exact version is not known. None is known to have used calibration.

| What | App | Real size | What it shows |
|---|---|---|---|
| Ruler, lying on a laptop | 12.0 in | about 11.8 in between the markers | Good. Both points were on the ruler |
| Laptop lid, side to side | 23.6 in | about 16 in, estimated | Points probably landed on things behind the lid. 1.7 looks for the nearer surface at an edge |
| Room mode, aiming up a wall in 1.8 | 420.2 in | wall height, not measured | The app measured to the floor far behind the wall. Fixed in 1.9 |
| Wall by a door, Height mode in 1.9 or 1.10 | 390.9 in | about 60 to 70 in, estimated | AR had lost its sense of level by about 4 degrees. 1.11 refuses to measure like that |
| Built-in cabinet, side to side, Length mode in 1.9 or 1.10 | 73.1 in | 70 in, measured by the user | 3.1 in too much, one try. About 1.6 in of that is the points sitting past the cabinet's sides, which leaves about 2% |
| Zip tie head, a few inches away | 2.3 in | about 0.3 in, estimated | Too close. Refused since 1.6 |
| Ruler, two marks about 8 in from the phone | 9.4 in | about 0.9 in | Too close. 1.14 should refuse it, not confirmed on a phone |
| Eight small items on a desk, about 11 to 14 in away, Length mode in 1.11 | 1.0 to 3.6 in | read off a ruler in each picture | Six within about 0.2 in, two too big by 0.5 and 0.7 in. The same chip read 1.2, 2.3, 1.6 and 1.5 in. See R9 to R16 in `LOG.md` |
| 12-inch ruler, about 2 ft away, Length mode in 1.11, two tries | 11.5 and 11.2 in | 12 in between its end marks | Low by 0.5 and 0.8 in, and the points appear up to 0.75 in past the marks. AR probably judged them 10 to 15% too near, perhaps after too little movement |
| Laptop screen, Height mode, points on the bare screen | 10.9 in | about 8.6 in between the markers, from a ruler photo | About 2.3 in too much |
| Same screen, Height mode, points on sticky notes | 9.6 in | about 9.1 in between the markers, from a ruler photo | About 0.5 in too much. The lid's lean could account for that. The bare, glossy screen was probably the main cause of the larger error above |
| Wall beside a door, Height mode in 1.16 or later | 35.5 in | 77-5/8 in | Less than half. The base probably locked on something nearer than the floor. See F14 in `LOG.md` |
| Padded table, Length mode in 1.19 | 26.3 in | 28 in | 1.7 in too small, and the app warned that it might be wrong |

## Known limits

- Expect errors of about half an inch at best, so small items such as zip ties and screws cannot be measured. Hold the phone at least 12 in (30 cm) away. The app refuses anything closer than 25 cm (10 in).
- Dark, glossy or very plain things, such as a switched-off screen, may not be seen at all, or may be placed at the wrong distance. A sticky note or a piece of tape on the spot helps. The edge check cannot help there.
- Height mode is for upright things. On something that leans back, looking down at it makes the reading too big. Use Length there.
- Calibration uses one reading, and corrects the phone's sense of scale and nothing else. Half an inch of aim error on 2 ft puts every later reading off by 2%, so use something long. That can shift a little each time the app is opened, so check it against a tape now and then.
- On phones that do not report real focus distances, the lens check is rougher. It only catches a near focus with a far surface.
- Small holes, such as bolt holes, and shallow grooves cannot be measured. Pit mode ignores anything less than 3 cm (1.2 in) deep.
- AR's up can be off by up to 3 degrees before the app refuses. By calculation, with both spots aimed well, that is up to about 1 in on a 78 in wall from 10 ft back, 2 in from 5 ft, and 7 in on a 10 ft wall from 5 ft. So standing further back helps.
- Height mode needs the top to be straight above the base. If it is set back or leans, the reading is wrong.
- Object mode is for things with corners. A round object, such as a candle or pipe, has none. Use Height for its height, and Length across it.
- Object mode measures width at the bottom, so it reads low on an object that is wider at the top.
- Corroded area needs a flat surface and a photo from straight above. On a pipe, sizes round the curve read too small. The further the patch is from the card, and the bigger it is beside it, the less sure the size.
- A room scan only knows walls that meet at right angles, and takes walls less than 8 in (20 cm) apart as one. Slanted and curved walls need corners marked by hand. Plain, dark, glossy and glass walls may not be seen, and a tall wardrobe or cabinet looks like a wall. It reaches about 23 ft (7 m) from the phone. Phones without depth have only AR's flat surfaces to go on, so they will find less.
- Pit length and width are taken at the level of the first corner, so sloping ground throws them off.

## Ideas not decided

- A small-items mode for things under about 6 in. Corroded area in 1.22 already sizes a photo from a card, so it could be built on `FlatScale`. The user has not asked for it yet.

## Files

All are in `android/app/src/main/java/app/camerameasure/`.

| File | What it holds |
|---|---|
| `ArActivity.kt` | Permission, ARCore setup, mode switcher, moving labels, AR details, remembered unit |
| `ArRenderer.kt` | Camera image, frame loop, finding surfaces, lock pulse, tracking problems |
| `TapeActivity.kt`, `TapeRenderer.kt` | Length mode |
| `HeightActivity.kt`, `HeightRenderer.kt`, `HeightCapture.kt` | Height mode |
| `BoxActivity.kt`, `BoxRenderer.kt`, `BoxCapture.kt` | Object mode |
| `PitActivity.kt`, `PitRenderer.kt`, `Pit.kt` | Pit mode |
| `GaugeLog.kt`, `GaugeLogActivity.kt`, `InspectionActivity.kt`, `GaugePitActivity.kt`, `GaugeReport.kt` | The pit gauge log: figures, checks and storage, its three screens, and the PDF |
| `Corrosion.kt` | Sizing a flat photo from a card or ruler, finding patches by color, and measuring them. No Android code |
| `CorrosionActivity.kt`, `CorrosionView.kt` | The corroded area screen, its handles, outlines and finger corrections |
| `Photos.kt` | Turning a photo upright |
| `UnitBox.kt` | Typed lengths with a changeable unit |
| `DialView.kt` | The dial in Pit mode and in the pit gauge log |
| `DepthActivity.kt`, `DepthRenderer.kt`, `DepthCapture.kt` | Depth mode |
| `RoomActivity.kt`, `RoomRenderer.kt`, `Room.kt` | Room mode and the saved room format |
| `RoomScan.kt`, `ScanEye.kt` | Finding a room's walls and ceiling by itself, and what the phone sees for it |
| `BoxDrawing.kt` | The 3D drawing of an object |
| `MeasurementStore.kt`, `MeasurementActivity.kt`, `MeasurementReport.kt`, `Describe.kt` | Saved measurements, their descriptions and their PDF report |
| `RoomStore.kt` | Saved rooms, one JSON file each |
| `PlanActivity.kt`, `PlanDrawing.kt`, `PlanExport.kt`, `RoomView.kt` | Floor plan, 3D view, PDF and picture |
| `Calibration.kt` | The correction factor and its limits |
| `Snapshot.kt` | Making and saving the picture of a measurement |
| `DistanceCheck.kt` | Ignoring stretched flat surfaces, and checking a locked base |
| `TrustCheck.kt` | Refusing to measure when AR's position cannot be trusted |
| `AimAverage.kt` | Averaging the distance to a point, and keeping a finished length from changing |
| `CloseCheck.kt` | Refusing to measure from too close |
| `EdgeCheck.kt` | Choosing the object, not the background, at an edge |
| `Geometry.kt` | Points, lines of sight, projection, label placement |
| `LengthUnit.kt` | All number formatting |
| `Shapes.kt` | OpenGL drawing |
| `MainActivity.kt` | Start screen |

Layouts and text are in `android/app/src/main/res/`, and tests in `android/app/src/test/`.
