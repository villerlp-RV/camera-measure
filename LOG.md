# Camera Measure: running log

A record of features, failures and other findings for later review. `GROK.md` describes the app as it is now. This file keeps the history.

**How to keep it up to date**

- Add new entries at the bottom of a table. Give failures and tests the next number.
- Do not delete or reword an old entry when things change. Update its status instead.
- Write "Fixed, not confirmed" until the fix has been seen working on a phone. Passing tests are not enough.
- Leave out names, addresses and anything private that shows in a screenshot.

Last updated: January 2, 2027, version 1.24.

## Open now

| What | Needed to close it |
|---|---|
| Length accuracy is not proven | About 12 in, 3 ft and 6 to 7 ft, three times each, against a tape (T1) |
| Height mode reads high on a leaning laptop lid | A door or other upright thing, against a tape (T2) |
| Readings several times too big near one wall, F8 and F10 | The same wall on 1.11, with AR details showing (T3, T11) |
| Fixes F4, F5, F6, F8, F9, F10, F11, F12, F14 and F15 have not been seen working on a phone | Repeat each case on the current version |
| Corroded area has not been tried on real corrosion | Two or three patches, each checked with a ruler (T21) |
| Automatic room scanning has not been tried on a phone | One simple room, with two walls and the height checked by tape (T22) |
| Object, Pit and Depth have not been checked against a tape | One known size in each |
| Calibrate and the mode drop-down have not been confirmed on a phone | Try each one |

## Features

"Seen on a phone" means a screenshot showed it running. It does not mean that it is accurate.

| Version | Feature | Seen on a phone |
|---|---|---|
| 1.0 | Length mode, with point 1 locked, a line that follows the aim and the live distance above it | Yes |
| 1.0 | Room mode: corners, height, doors, windows, floor plan, 3D view, areas and volume | Marking corners only |
| 1.0 | Saved rooms, and sharing a plan as a PDF or picture | No |
| 1.0 | Continuous autofocus | Yes, sharp image |
| 1.0 | Units: cm, mm, m, in, ft | Inches |
| 1.1 | Object mode: width, depth, height and volume | Width and height steps, not finished |
| 1.2 | Pit mode: depth below ground | Opened, no depth reading yet |
| 1.3 | Pit length, width and volume, and Depth only | Length and width shown |
| 1.4 | Switching modes while measuring, undo, start over, a pulse when a point locks, AR details | Undo |
| 1.5 | Height mode | Yes |
| 1.6 | Depth mode: how far a spot is in or out from a flat surface | No |
| 1.6 | Refuses to measure when the phone is too close | No |
| 1.6 | Pit mode says when a spot is too shallow | No |
| 1.7 | Measures the object, not the background, at an edge | No |
| 1.7 | Version number on the start screen and in the AR details | Start screen |
| 1.8 | Camera button that saves a picture with the figures below it | Yes |
| 1.9 | Room height straight up from a corner | No |
| 1.9 | Room aim stops at a wall | No |
| 1.9 | Calibrate, from something of known length | Button only |
| 1.10 | Mode drop-down in place of six buttons | No |
| 1.11 | Refuses to measure when AR has lost its sense of level, when the phone has only been turned in place, or while the distance is jumping about | Runs, and still lets points be placed. Not yet seen refusing |
| 1.12 | Object mode refuses a second corner that is behind the first | No |
| 1.13 | Pit mode: a dial in the top right corner that follows the depth, and is kept in saved pictures | No |
| 1.14 | The too-close check also works on phones that do not report real focus distances, and the closest distance is raised from 20 to 38 cm | No |
| 1.15 | A finished length no longer changes, and says so if AR later moves its points | Yes, in 1.19 |
| 1.15 | The distance to each point is averaged over about half a second in Length, and for the first point in Height, Pit and Depth | No |
| 1.15 | Asks for about four times more movement before measuring, accepts a distance only when it varies by under 10%, and allows measuring from 25 cm (10 in) | No |
| 1.16 | A description can be typed for each saved picture, and is shown on it with the date and time | No |
| 1.16 | Saved measurements are listed on the start screen, and can be opened, shared, edited and deleted | No |
| 1.16 | Rooms can have a description too, and show the time as well as the date. Both are on the shared plan | No |
| 1.16 | New start screen: an icon for each mode, Length first and larger, the rest as tiles | No |
| 1.17 | Pit gauge log, for corrosion pits in metal: depths typed in from a gauge, with photo, position, note, wall left and a warning below the minimum wall | No |
| 1.17 | A PDF report of an inspection, on US Letter, with every pit and its photo | No |
| 1.17 | Every box for a typed length has a button to change its unit, which converts what was typed | No |
| 1.18 | Room mode shows the floor area live from the third corner on, before the height is set. Areas are always given in square feet, after square metres when the unit is metric | No |
| 1.19 | Height mode warns when its base locked too near, and points no longer land on flat surfaces that AR has stretched past their edge | No |
| 1.20 | When a finished length is in doubt, the warning and the saved picture say what AR makes it now | No |
| 1.21 | Object mode takes the depth only behind the front, never the space before it | No |
| 1.21 | Object mode gives the area of the top and the front in square feet | No |
| 1.21 | A one-page PDF report of any saved measurement, with its figures, description, time and picture | No |
| 1.21 | A 3D drawing of a measured object, with its sizes: in the report, and on the saved measurement, where dragging turns it | No |
| 1.22 | Corroded area: outlines corrosion in a photo by its color, and gives its length, width and area from a card, paper or ruler beside it. The outline can be corrected by finger | No |
| 1.23 | Scan the room automatically: sweep the phone round, and the app finds the walls, floor area and ceiling height. Walls not really seen show in amber. Doors and windows are still marked by hand | No |
| 1.24 | Walls that a scan only guessed stay marked: dashed on the plan and in 3D, with ? beside each length that depends on them, on screen and in what is shared | No |
| 1.24 | Calibrate refuses a reading that the app itself doubts | No |

## Failures

| No. | Version | What happened | Cause | What was done | Status |
|---|---|---|---|---|---|
| F1 | Website | The picture was out of focus | The web page could not reliably control the camera's focus | Moved to a native Android app with autofocus on | Fixed, seen on a phone in 1.0 |
| F2 | Website | The distance was not shown live above the line | Not built that way | Label follows the line in the native app | Fixed, seen on a phone in 1.0 |
| F3 | 1.0 | A cooler in a truck bed could not be measured in Room mode | Room corners always land on the floor | Object mode added in 1.1 | Object mode not confirmed |
| F4 | 1.3 or earlier | A zip tie head read 2.3 in, and is about 0.3 in | Phone only a few inches away, so AR probably locked onto something behind it | 1.6 refuses to measure that close | Fixed, not confirmed. Zip ties are still too small to measure |
| F5 | 1.3 or earlier | Pit mode gave no depth on the zip tie, and did not say why | Pits under 1.2 in deep are ignored | 1.6 says the spot is too shallow | Fixed, not confirmed |
| F6 | 1.3 or earlier | A laptop lid read 23.6 in wide, and is about 16 in | Points probably landed on things behind the lid | 1.7 takes the nearer surface at an edge | Fixed, not confirmed |
| F7 | 1.5 or later | Height mode read 10.9 in for about 8.6 in on a laptop screen | Probably the dark, glossy screen, and partly the lean of the lid | No code change. Put tape or a sticky note on the spot. With notes the error fell to about 0.5 in | Known limit |
| F8 | 1.8 | Room mode showed 420.2 in and would not go up a wall | It measured through the wall to the floor far behind it | 1.9 stops at the wall | Fixed, not confirmed |
| F9 | 1.8 | The wall height could not be taken from a corner | Height was only offered after closing the room | 1.9 takes it straight up from the corner just marked | Fixed, not confirmed |
| F10 | 1.9 or 1.10 | Height mode read 390.9 in on a wall by a door, really about 5 to 6 ft | AR had lost its sense of level: its upright line leaned 4 degrees one way, while the wall trim, door and cabinet were within about 1 degree of upright. Distances cannot be trusted in that state. Why it was lost is not known. Plain walls and turning the phone in place can both do it | 1.11 compares AR's level with the phone's gravity sensor and refuses when they differ by over 3 degrees. It also asks for a step to the side, and waits for a steady distance | Fixed, not confirmed. F8 was at the same wall, so it may have had the same cause as well |
| F11 | 1.11 | Object mode on a candle showed a width of 13.2 in and a height line far above the candle | The second corner landed on the surface behind the candle, almost in line with the first, probably from aiming up it. The front was then edge on, so the height could not be read off it | 1.12 refuses that corner and says to aim to the side, or to use Height mode | Fixed, not confirmed. Object mode is for boxes, so round things still do not suit it |
| F12 | 1.9 or later | Length mode read 9.4 in between two points about 0.9 in apart on a ruler | The phone was probably about 8 in away, estimated from the picture. AR most likely took the points to be about ten times further off than they were. The too-close check let it through, probably because this phone does not report real focus distances, which that check relied on | 1.14 also refuses when the lens is focused near while AR sees something far off, using the lens's position alone. The user reported 39 cm as the closest, so the limit went up from 20 to 38 cm | Fixed, not confirmed. The cause is inferred, as the AR details were not showing. Pictures saved 8 minutes later came from 1.11, so this probably did too |
| F13 | 1.11 | The reading in Length mode changed as the phone was pulled back | The length was worked out again on every frame, from two points that AR moves as its map improves. A big change means that AR had not judged the distance well when the points were locked. R17 and R18 fit that | 1.15 keeps the reading from the moment of the lock, warns when AR has moved the points by over 3%, and asks for more movement first | Fixed, seen on a phone in 1.19: the reading stayed the same in two pictures from different places, with the warning showing (R20) |
| F14 | 1.16 or later | Height mode read 35.5 in beside a door, really 77-5/8 in | Everything measured from a base shrinks by the same share when the base locks too near. The numbers fit a base locked on a surface about 25 in above the floor, such as a bed or couch that AR had stretched past its edge, seen from about 46 in up. AR misjudging the whole room would look the same. The AR details were not showing, so this is inferred | 1.19 compares flat surfaces with the phone's own depth, ignores a stretched one, and waits when they disagree. It keeps checking a locked base and warns if it is too near. It also asks for more movement when anything further off is in line | Fixed, not confirmed |
| F15 | 1.20 or earlier | Object mode drew the box of a built-in cabinet out into the room, with a depth of 33.6 in of empty floor | The depth was taken on either side of the front. Aiming just below the top front edge gave the space in front | 1.21 takes the depth only on the far side of the front from the phone, and says to aim over the front edge | Fixed, not confirmed |
| F16 | 1.23 | After a scan, walls that were only guessed looked the same as the rest in the saved room and on the shared plan. While scanning, lengths of walls beside a guessed one showed as sure | Found by review, not on a phone. Only the live view kept track of which walls were seen | 1.24 keeps it in the saved room | Fixed, not confirmed |
| F17 | 1.9 to 1.23 | Calibrate took a reading that the app had just warned about, and changed every mode by it | Found by review. Only the 2 ft and 10% limits were checked. R20 would have passed both | 1.24 refuses it while the warning shows | Fixed, not confirmed |

## Readings

R1 to R5 were taken before calibration existed. For R6 it is not known, but nothing suggests it was used. "Estimated" means that nobody measured the real size.

| No. | Version | What | App | Real size | Error |
|---|---|---|---|---|---|
| R1 | 1.3 or earlier | 12-inch ruler, Length | 12.0 in | about 11.8 in between the markers | about +0.2 in |
| R2 | 1.3 or earlier | Laptop lid width, Length | 23.6 in | about 16 in, estimated | about +7.6 in, see F6 |
| R3 | 1.3 or earlier | Zip tie head, Pit | 2.3 in | about 0.3 in, estimated | about +2 in, see F4 |
| R4 | 1.5 or later | Laptop screen, Height, bare screen | 10.9 in | about 8.6 in, from a ruler photo | about +2.3 in, see F7 |
| R5 | 1.5 or later | Laptop screen, Height, sticky notes | 9.6 in | about 9.1 in, from a ruler photo | about +0.5 in, see F7 |
| R6 | 1.9 or 1.10 | Built-in cabinet, side to side, Length, first try | 73.1 in | 70 in, measured by the user | +3.1 in (4.4%). In the screenshot the points sit about 1.6 in past the cabinet's sides in total. That leaves about 1.5 in (2%) |
| R7 | 1.9 or 1.10 | Wall by a door, Height | 390.9 in | about 60 to 70 in, estimated | about 6 times too big, see F10 |
| R8 | 1.9 or later | Ruler, 1.9 to 4.1 cm marks, Length | 9.4 in | about 0.9 in, read off the ruler | about +8.5 in, over 10 times too big, see F12 |
| R9 | 1.11 | Poker chip, first try, Length | 1.2 in | 1.26 in between the points | -0.1 in. The right point sits about 0.3 in inside the chip's edge |
| R10 | 1.11 | Same chip, second try, Length | 2.3 in | 1.57 in between the points | +0.7 in. Points on the chip's edges |
| R11 | 1.11 | Same chip, third try, Length | 1.6 in | 1.42 in between the points | +0.2 in. Points slightly inside the edges |
| R12 | 1.11 | Business card, long side, 3.5 in, Length | 3.6 in | 3.13 in between the points | +0.5 in. Points inside the edges, which hides most of the error |
| R13 | 1.11 | Business card, short side, 2 in, Length | 1.9 in | 1.96 in between the points | -0.1 in |
| R14 | 1.11 | Same chip, fourth try, Length | 1.5 in | 1.50 in between the points | 0.0 in |
| R15 | 1.11 | Ruler, about 0 to 1 in, Length | 1.0 in | 0.91 in between the points | +0.1 in |
| R16 | 1.11 | Ruler, about 0 to 3 cm, Length | 1.3 in | 1.35 in between the points | 0.0 in |
| R17 | 1.11 | 12-inch ruler, first try, Length | 11.5 in | 12.75 in between the points as they appear | -1.3 in (10%). The points sit about 0.45 in and 0.3 in past the 0 and 12 in marks. Against 12 in it is -0.5 in |
| R18 | 1.11 | 12-inch ruler, second try, Length | 11.2 in | 13.2 in between the points as they appear | -2.0 in (15%). The points sit about 0.75 in and 0.5 in past the marks. Against 12 in it is -0.8 in |
| R19 | 1.16 or later | Wall beside a door, floor to a spot above the door frame, Height | 35.5 in | 77-5/8 in | -42.1 in (54%), see F14 |
| R20 | 1.19 | Padded table, side to side, Length | 26.3 in | 28 in | -1.7 in (6%). The app warned that AR had moved the points. Taken sitting down in a dim room. The right point is about at the 28 in mark. The left point is out of view in both pictures |
| R21 | 1.20 or earlier | Built-in cabinet, Object | 67.9 in wide, 32.8 in high, 33.6 in deep | Not given yet | The front lines up with the cabinet in the picture. The depth is wrong, see F15 |
| R22 | 1.22 | Two orange paper notes beside a ruler, in a photo the user sent, run through the corroded area code on a computer | 3.00 and 3.04 in | about 3.0 in, read off the ruler | Within 0.1 in. The scale was worked out by hand from the ruler. It left the yellow ruler out, but also took in skin at the top of the photo |

Up to R8, every error was on the high side. R1, and R6 after allowing for its points, are both about 2% high, which could be the phone's scale. Two readings do not prove it. More tries with the points right on the ends (T1) will show it.

R9 to R16 are small items on a desk, taken within four minutes. The real sizes were read off the ruler in each picture, good to about 0.05 in, and none was calibrated. What they show:

- Six of the eight are within about 0.2 in. R10 and R12 are 0.7 and 0.5 in too big.
- The errors are not one percentage, so calibration would not fix them.
- The same chip, about 1.55 in across, read 1.2, 2.3, 1.6 and 1.5 in. One reading of something small cannot be trusted.
- R10 and R12 both fit one point being placed about 1.7 in nearer or farther from the phone than the other, about 15% of the distance. Each point uses one frame, and 1.11 accepts a distance that jumps by up to 25%, so this would get through. It is not proven.
- The phone was about 11 to 14 in away, estimated from the pictures. R8 was at about 8 to 9 in. So the 38 cm (15 in) limit in 1.14 would refuse all eight, though most were good. These suggest a limit of about 10 in.

R17 and R18 were taken from roughly 2 ft away, and are the first readings that are clearly low. Where the points were aimed is not known, but the readings are low whether compared with the 12 in marks or with where the points appear. Points that appear spread past the ruler while the reading is low fit AR judging them to be 10 to 15% nearer than the ruler. Both points were off the same way, so averaging frames may not fix this. Too little movement before the first point is a likely cause: at 2 ft, 1.11 is satisfied with about 1.2 in of movement. It is not proven, as the AR details were not showing.

## Tests to do

| No. | Test | Result |
|---|---|---|
| T1 | Length: about 12 in, 3 ft and 6 to 7 ft, three times each, with a tape | Started. Ruler: 11.5 and 11.2 in for 12 in, two tries of three, see R17 and R18. Outside the 1/2 in goal at least once. Longest: 73.1 in for 70 in, one try of three, see R6. Outside the 1 in goal. Also 26.3 in for 28 in in 1.19, with a warning, see R20 |
| T2 | Height: a door frame or wall, three times from about 5 ft back and three from about 10 ft, with a tape. Show AR its floor at the wall first. If the two distances differ, AR's level or floor is off | |
| T3 | Room: the corner from F8, straight up the wall, with a tape | |
| T4 | Length: the laptop lid from F6, along the gray frame | |
| T5 | Depth: a recess a few inches deep, with a tape | |
| T6 | Object: a box or cooler, with a tape | |
| T7 | Pit: a hole more than 1.2 in deep, with a tape | |
| T8 | Hold the phone about 4 in from something. It should say it is too close | |
| T9 | Save a picture. It should reach the gallery and show the camera view | Passed on 1.11, eight pictures |
| T10 | Open the mode drop-down and switch modes | |
| T11 | Height: the wall from F10, after stepping side to side, with a tape. Show the AR details and note the tilt | |
| T12 | Pit: the dial while aiming at the bottom. The hand should follow the depth and match the figure below | |
| T13 | Length: the ruler from F12 at the same distance, with AR details showing. It should refuse. Then 12 in on the same ruler from about 18 in away | |
| T14 | Length: lock both ends of the ruler, then pull the phone back. The reading should stay the same. Note if the warning shows | |
| T15 | Save a picture with a description. It should show on the picture in the gallery and in the list on the start screen | |
| T16 | In the pit gauge log, add two pits with photos, then share the PDF report. Photos should be upright and the depths the same as typed | |
| T17 | Measure a room of known size in Room mode. Compare the square feet shown after the last corner with length times width from a tape | |
| T18 | Repeat R19 on 1.19, standing on the floor, with AR details showing (hold a finger on the hint at the top). Send the picture with "hit" and the distance showing while aiming at the base | |
| T19 | Repeat R20 on 1.24, three times, with Calibrate reset. If the warning shows, wait a few seconds and save a picture, as it gives AR's later figure. Is AR's later figure nearer to the tape than the first reading? If it is each time, the app could wait for it to settle | |
| T20 | Repeat R21 on 1.21 and tape the width, height and depth. The box should cover the cabinet, not the floor | |
| T21 | Corroded area on real rust, with a bank card beside it, then with a ruler. Compare the length and width with the ruler. Does the outline follow the edge before any correction? Also try gray or black corrosion, which needs a tap | |
| T22 | Scan a simple four-sided room on 1.23. Tape two walls and the ceiling height. Which walls stayed amber, and how long did it take? Then try a room with furniture, and one with an open door | |

## Decisions

| Decision | Why |
|---|---|
| Native Android only. The website is no longer developed | The user's choice. It also gives control of focus and access to ARCore |
| Similar features to room-measuring apps such as AR Plan 3D, but original code, wording, layout and artwork | The user wants to come close without copying |
| No fixed correction factor in the app. The user sets their own with Calibrate | Too few readings, and AR's scale can shift each time the app is opened |
| Calibrate needs at least 2 ft, and refuses corrections over 10% | A small aiming error on something short would spoil every reading, and a large correction means a misplaced point |
| Modes can be changed only before a point is placed | A stray tap could lose a measurement |
| The depth dial shows the same reading as the figures | It is easier to follow at a glance, but it is no more accurate than the camera. It cannot stand in for a machinist's dial indicator |
| Refuse anything closer than 38 cm, and tell people 16 in (40 cm) | The user reported that 39 cm is the closest |
| Refuse anything closer than 25 cm, and tell people 12 in (30 cm). This replaces the 38 cm limit | R9 to R16, from about 11 to 14 in away, were mostly good |
| Changes go on `claude/android-app`, and reach `main` only when the user approves | Keeps `main` to approved versions |
| Corrosion pits are read with a real pit gauge and typed in, not measured by the camera | They are a small fraction of an inch deep, and the camera is only good to about half an inch. The user confirmed the pits are corrosion in metal |
| Keep refusing when AR's up is off by over 3 degrees, until there are real height readings | Set between the 4 degrees in F10 and about 1 degree of normal error, both from one picture, so it is a judgment and not a tested limit. What 3 degrees does to a 78 in wall, by calculation: about 1 to 2 in if AR has the floor right at the wall, but about 6 in from 5 ft back and 9 to 11 in from 10 ft back if it has the floor right only near the phone. An earlier version of this row gave only the first case |
| No app changes until the length and height tests are done on 1.24 | So that all the readings come from one version |
| A room scan looks only for walls that meet at right angles | Most rooms are square, and it keeps rough depth and furniture from bending the walls. Other shapes are marked by hand |

## Tips that work

- Before the first point, step from side to side. Turning the phone on the spot does not let it judge distance.
- Put tape or a sticky note on dark, shiny or plain things and aim at that.
- Stay at least 12 in away and move the phone slowly.
- Use Length, not Height, on something that leans.
- Use a ruler or caliper for anything under a few inches.

## Compared with similar apps

Looked up on January 1, 2027, from store pages, reviews and one study. No other app was tried beside this one. The Google Play pages could not be read.

| App | What it does that this one does not | What this one does that it was not seen to do |
|---|---|---|
| AR Plan 3D | A finished, published app for room plans | Pit gauge log, warnings about doubtful readings |
| ImageMeter | Sizes marked on photos, and Bluetooth laser meters | Live AR measuring |
| magicplan | Estimates and reports for contractors, and Bluetooth laser meters. A review says it took AR scanning off Android in late 2024 | AR measuring on Android |

- A 2022 ITU conference paper tested five Samsung phones with AR against a tape. For 100 cm, the phones' averages ran from 3.8 cm too small to 14.4 cm too big. At 10 cm, accuracy was 59.5% from 1 m away and 71.8% from 2 m.
- So small things are beyond phone AR, and the apps that professionals use take the figure from a laser.

## Ideas, not started

- Next build: mark the floor area, perimeter, wall area and volume of a room with ? when a wall was guessed. Now only the lengths have it, and a line above the plan says that the figures are guesses too.
- Reading a Bluetooth laser meter into a saved measurement, the gauge log or a room plan.
- Round objects, such as candles, pipes and buckets: across and height.
- A small-items mode: lay the item beside a coin or bank card and scale from a photo.
- Pits with sloped sides or odd shapes.
- Several rooms in one plan, and moving a corner after saving.
- Side views of walls, material costs and DWG export.
- Finding doors and windows by itself in a room scan, and walls that are not square to each other.
- A signing key of its own, which the Play Store needs. The current one is for testing only.
