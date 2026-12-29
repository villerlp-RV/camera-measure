# Camera Measure: project brief for Grok

You are helping with an existing, working web app. Read this whole file before suggesting changes. It replaces any earlier brief: the code below matches this commit of the repository. The repository is private, so the main source files are included at the end.

## What it does

A phone web app, aimed at Android, that measures real lengths with the rear camera. There are two separate ways to measure.

**AR (Android Chrome with ARCore, no calibration):** the user aims the centre ring at one end and taps. Point 1 locks to that spot in the room. A line runs from it to the centre of the view with a live distance, until a second tap sets point 2.

**Picture-based (any phone):**

1. **Calibrate**, in one of two ways:
   - **Known object (more accurate):** the user marks both ends of an object of known length (default: a credit card's long edge, 85.6 mm) and enters that length.
   - **By distance (an estimate):** the user enters how far the camera is from the object, from 50 to 2000 mm (default 300).
2. **Measure:** the user marks both ends of another object at the same distance, and the app shows its length in mm, cm or inches.

- Live app: https://abiding-snap-scale-pro.base44.app (public, no login)
- Repository: `villerlp-RV/camera-measure`, branch `main` (private)
- Hosting: Base44

## Stack

- TanStack Start with React 19, server-rendered, running on Cloudflare `workerd`
- Plain JavaScript and JSX only. No TypeScript files.
- Tailwind CSS 3, shadcn/ui, lucide-react, sonner toasts
- Vite 8, ESLint 9
- No database or login is used by the measuring feature. Video stays on the device.

## Where things are

| File | Purpose |
| --- | --- |
| `src/routes/index.jsx` | The `/` page; renders `MeasureApp` |
| `src/components/measure/MeasureApp.jsx` | State and logic: mode, unit, points, preview point, calibration |
| `src/components/measure/CameraStage.jsx` | Video, canvas drawing, touch and mouse input |
| `src/hooks/useArMeasure.js` | WebXR AR session, hit testing, locked points |
| `src/lib/ar.js` | AR distance, projection and WebGL drawing |
| `src/components/measure/ArOverlay.jsx` | Controls shown during AR |
| `src/components/measure/MeasurementReadout.jsx` | The large number under the camera |
| `src/components/measure/ControlBar.jsx` | Mode, camera, units, clear, AR and calibrate-by-distance buttons |
| `src/components/measure/CalibrateDialog.jsx` | Real-length entry and Redo points |
| `src/components/measure/DistanceDialog.jsx` | Distance entry for calibrating by distance |
| `src/components/measure/AccuracyDialog.jsx` | Accuracy tips |
| `src/components/measure/TopBar.jsx` | Title and calibration status |
| `src/hooks/useCamera.js` | Camera stream and frame size |
| `src/lib/measure.js` | Units, geometry, distance scale, calibration storage |
| `public/sw.js`, `public/manifest.webmanifest` | Installable app and offline shell |

## AR behaviour to preserve

- AR positions are in metres in the room. They never use the picture-based calibration or 0 to 1 frame points. Keep the two systems separate.
- Point 1 must stay locked to the real location, including when it is off screen. Locking it to a screen position does not work: the view centre is also fixed on screen, so the length would never change.
- WebXR objects are only valid during their frame. `createAnchor()` and `getPose()` must run inside the session's frame callback, so taps set a flag that the next frame handles.
- During AR the browser shows only the overlay element, so all controls and messages must be inside `ArOverlay`.
- Stop the normal camera before starting AR. `requestSession` must follow directly from a tap.
- When tracking is lost or no surface is found, show no live length and do not allow a point to be placed.
- AR readings are rounded to 1 mm, 0.1 cm or 0.1 in.
- AR drawing uses plain WebGL. `three` is not needed.
- No figure-8 calibration step: ARCore only needs the phone moved slowly from side to side at the start.

## Picture-based behaviour to preserve

- **Points are stored relative to the camera frame (0 to 1), never the screen.** Lengths are a fraction of the frame's longer side. An earlier version used screen positions, and readings went wrong whenever the layout changed or the phone rotated. Do not go back to that.
- `getFrameLayout()` must match the video's `object-fit: cover`. If one changes, change both.
- Formula: `unitsPerMm = referenceDistance / referenceMm`, then `measuredMm = distance / unitsPerMm`.
- Calibration is saved in `localStorage` under `camera-measure:calibration:v2`. If the meaning of the saved scale changes, use a new version key.
- Saved calibrations have a `type`:
  - `"reference"`: `unitsPerMm`, `referenceMm`, `referenceUnit`, `savedAt`
  - `"distance"`: `unitsPerMm`, `distanceMm`, `savedAt`, with no `referenceMm`
- `loadCalibration()` validates each type and returns only known fields. Any new field or type must be added there too, or it is lost on reload. Saves without a `type` are treated as `"reference"`.
- Use `describeCalibration()` to show a calibration. Do not format `referenceMm` directly, because distance calibrations do not have one.
- Distance scale: `longerSideMm = 2 * distanceMm * tan(FOV / 2)`, then `unitsPerMm = 1 / longerSideMm`. `TYPICAL_FOV_DEG` is 70, measured along the frame's longer side. Do not raise it to 78: typical 24-26 mm main cameras see about 67-72 degrees that way, so 78 reads roughly 12-22% too long.
- Distance calibrations are labelled "Estimated" in the title bar. Known-object ones say "Calibrated".
- The "Calibrate by distance" button shows only in Calibrate mode.
- Rotating the phone clears the points but keeps the calibration.
- **Drag:** press to place point 1 and slide. The line and reading follow the finger, and releasing places point 2.
- **Tap:** tapping each end also works. A press counts as a drag only after 12 px of movement.
- **Mouse:** after point 1 is placed, the line follows the cursor.
- With two points placed, another drag or tap moves point 2. Point 1 stays fixed.
- `handlePlacePoint` already guarantees that point 1 stays fixed. It needs no extra guard.
- While calibrating with both points placed, point 1 has a gold double ring and a LOCK badge. The badge moves to the left of the point near the right screen edge.
- The calibration dialog opens only on release, never during a drag. **Redo points** clears both points. Closing with the X keeps them, so point 2 can be moved and **Set length** reopens the dialog.
- On phones in landscape, the controls sit beside the camera.
- `useCamera.js` asks for continuous autofocus after the video starts, when the phone offers it. Set only focus there: changing the picture size or zoom would affect the scale.

## Known limits

- AR needs Chrome on an ARCore-supported Android phone. It is approximate, so for small objects the credit card method is likely better. Plain, shiny or dark surfaces are hard to detect.
- AR has only been tested against a simulated WebXR device, **not real ARCore**.
- Picture-based measuring uses one flat scale: the object must be at the same distance and angle as the calibration object. It has no depth sensing or perspective correction.
- Calibrating by distance depends on the phone's real camera angle and on the distance entered. A 10% error in distance gives a 10% error in length. The 70 degree value has not been checked against a real phone, and it assumes 1x zoom.
- The line is straight. It does not trace curves.
- There is no automatic edge detection or object recognition.
- Tested in Chromium with a simulated camera at 390x844 and 320x568, plus landscape. **Not yet confirmed on a real phone.**
- The repository has no automated test suite.

## Project rules

- Do not edit `src/server.js`, `src/lib/error-capture.js`, `src/lib/error-capture.server.js` or the generated `src/routeTree.gen.ts`.
- Do not remove or reorder the plugins in `vite.config.js`.
- Read `window`, `document` and browser storage only in effects and event handlers, because pages are server-rendered.
- Keep `<Base44Scripts />` just before `<Scripts />` in `src/routes/__root.jsx`.
- The full rules are in `AGENTS.md` in the repository.

## Running and publishing

```bash
npm ci
npm run dev
npm run lint
npm run build
```

The camera needs HTTPS or `localhost`.

GitHub and Base44 are **not** synced. Pushing to GitHub does not update the live app; the change must also be saved and published in Base44. Do not use `base44 eject` just to download the code: it creates a second app in the account.

## How to answer

- Name the file for every change, and give complete replacement files or exact edits.
- Work from the code in this file, and check that every function, prop and field you use exists in it.
- When you change what is saved, check that it survives a page reload.
- Make button labels say what the button does.
- Keep changes focused on what was asked.
- Say what you could not test, and do not claim real-phone results.
- If you need a file that is not included here, ask for it.

## Source code

### `src/lib/measure.js`

```js
// Measurement maths and calibration storage for Camera Measure.
// Points are stored normalised (0..1) against the camera frame, not the screen,
// and lengths are a fraction of the frame's longer side. The preview crops and
// rescales the frame to fill the stage, so anything relative to the stage would
// change whenever the layout resizes or the device rotates.

export const UNITS = {
  mm: { id: "mm", label: "mm", name: "millimetres", perMm: 1, decimals: 1 },
  cm: { id: "cm", label: "cm", name: "centimetres", perMm: 0.1, decimals: 2 },
  in: { id: "in", label: "in", name: "inches", perMm: 1 / 25.4, decimals: 2 },
};

export const UNIT_ORDER = ["mm", "cm", "in"];

export const CREDIT_CARD_MM = 85.6;

// Calibrating by distance assumes how wide the camera sees along the frame's
// longer side. Main phone cameras (24-26 mm equivalent) are roughly 67-72
// degrees, so this is an estimate that varies by phone.
export const TYPICAL_FOV_DEG = 70;
export const DEFAULT_DISTANCE_MM = 300;
export const MIN_DISTANCE_MM = 50;
export const MAX_DISTANCE_MM = 2000;

export function unitsPerMmFromDistance(distanceMm, fovDeg = TYPICAL_FOV_DEG) {
  if (!(distanceMm > 0)) return null;
  const longerSideMm = 2 * distanceMm * Math.tan((fovDeg * Math.PI) / 360);
  return 1 / longerSideMm;
}

export function mmToUnit(mm, unit) {
  return mm * (UNITS[unit]?.perMm ?? 1);
}

export function unitToMm(value, unit) {
  return value / (UNITS[unit]?.perMm ?? 1);
}

export function formatValue(mm, unit) {
  const decimals = UNITS[unit]?.decimals ?? 1;
  const raw = mmToUnit(mm, unit).toFixed(decimals);
  const [whole, fraction] = raw.split(".");
  const grouped = Number(whole).toLocaleString("en-US");
  return fraction ? `${grouped}.${fraction}` : grouped;
}

// AR readings are good to about a centimetre, so show fewer decimals.
export function formatLength(mm, unit) {
  return mmToUnit(mm, unit).toLocaleString("en-US", {
    minimumFractionDigits: unit === "mm" ? 0 : 1,
    maximumFractionDigits: unit === "mm" ? 0 : 1,
  });
}

export function formatReference(mm, unit) {
  return `${formatValue(mm, unit)} ${UNITS[unit]?.label ?? unit}`;
}

// How a camera frame is laid out by `object-fit: cover` inside the stage.
// Returns null until both sizes are known.
export function getFrameLayout(stage, frame) {
  if (!stage?.width || !stage?.height || !frame?.width || !frame?.height) return null;
  const scale = Math.max(stage.width / frame.width, stage.height / frame.height);
  const width = frame.width * scale;
  const height = frame.height * scale;
  return { width, height, left: (stage.width - width) / 2, top: (stage.height - height) / 2 };
}

export function describeCalibration(calibration) {
  if (!calibration) return null;
  return calibration.type === "distance"
    ? `~${calibration.distanceMm} mm away`
    : formatReference(calibration.referenceMm, calibration.referenceUnit);
}

// Distance between two frame points as a fraction of the frame's longer side.
export function frameDistance(a, b, frame) {
  if (!a || !b || !frame?.width || !frame?.height) return 0;
  const dx = (b.x - a.x) * frame.width;
  const dy = (b.y - a.y) * frame.height;
  return Math.hypot(dx, dy) / Math.max(frame.width, frame.height);
}

// v2: v1 scales were relative to the screen, so they can't be reused.
const STORAGE_KEY = "camera-measure:calibration:v2";

export function loadCalibration() {
  if (typeof window === "undefined") return null;
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== "object") return null;
    if (!Number.isFinite(parsed.unitsPerMm) || parsed.unitsPerMm <= 0) return null;
    if (parsed.type === "distance") {
      if (!Number.isFinite(parsed.distanceMm) || parsed.distanceMm <= 0) return null;
      return {
        type: "distance",
        unitsPerMm: parsed.unitsPerMm,
        distanceMm: parsed.distanceMm,
        savedAt: parsed.savedAt ?? null,
      };
    }
    if (!Number.isFinite(parsed.referenceMm) || parsed.referenceMm <= 0) return null;
    return {
      type: "reference",
      unitsPerMm: parsed.unitsPerMm,
      referenceMm: parsed.referenceMm,
      referenceUnit: UNIT_ORDER.includes(parsed.referenceUnit) ? parsed.referenceUnit : "mm",
      savedAt: parsed.savedAt ?? null,
    };
  } catch {
    return null;
  }
}

export function saveCalibration(calibration) {
  if (typeof window === "undefined") return;
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(calibration));
  } catch {
    /* storage can be unavailable in private mode — measuring still works */
  }
}

export function clearCalibration() {
  if (typeof window === "undefined") return;
  try {
    window.localStorage.removeItem(STORAGE_KEY);
  } catch {
    /* ignore */
  }
}
```

### `src/lib/ar.js`

```js
// Geometry and drawing for AR measuring. Positions are { x, y, z } in metres in
// the AR session's own space, so distances are real and need no calibration.

export function distanceMm(a, b) {
  return Math.hypot(b.x - a.x, b.y - a.y, b.z - a.z) * 1000;
}

// Column-major 4x4 multiply, as WebXR and WebGL use.
export function multiply(a, b) {
  const out = new Float32Array(16);
  for (let col = 0; col < 4; col += 1) {
    for (let row = 0; row < 4; row += 1) {
      let sum = 0;
      for (let k = 0; k < 4; k += 1) sum += a[k * 4 + row] * b[col * 4 + k];
      out[col * 4 + row] = sum;
    }
  }
  return out;
}

export function toClip(m, p) {
  return {
    x: m[0] * p.x + m[4] * p.y + m[8] * p.z + m[12],
    y: m[1] * p.x + m[5] * p.y + m[9] * p.z + m[13],
    w: m[3] * p.x + m[7] * p.y + m[11] * p.z + m[15],
  };
}

const NEAR_W = 0.01;

// Projects a line, cutting off any part behind the camera. Null if all of it is.
export function projectLine(m, a, b) {
  let from = toClip(m, a);
  let to = toClip(m, b);
  if (from.w < NEAR_W && to.w < NEAR_W) return null;
  const cut = (inside, outside) => {
    const t = (inside.w - NEAR_W) / (inside.w - outside.w);
    return {
      x: inside.x + (outside.x - inside.x) * t,
      y: inside.y + (outside.y - inside.y) * t,
      w: NEAR_W,
    };
  };
  if (from.w < NEAR_W) from = cut(to, from);
  if (to.w < NEAR_W) to = cut(from, to);
  return [
    { x: from.x / from.w, y: from.y / from.w },
    { x: to.x / to.w, y: to.y / to.w },
  ];
}

export function projectPoint(m, p) {
  const clip = toClip(m, p);
  return clip.w < NEAR_W ? null : { x: clip.x / clip.w, y: clip.y / clip.w };
}

const VERTEX = "attribute vec2 p; void main() { gl_Position = vec4(p, 0.0, 1.0); }";
const FRAGMENT = "precision mediump float; uniform vec4 c; void main() { gl_FragColor = c; }";

// Flat shapes in screen space, drawn in the same frame as the camera image so
// they do not lag behind it.
export function createRenderer(gl) {
  const program = gl.createProgram();
  for (const [type, source] of [
    [gl.VERTEX_SHADER, VERTEX],
    [gl.FRAGMENT_SHADER, FRAGMENT],
  ]) {
    const shader = gl.createShader(type);
    gl.shaderSource(shader, source);
    gl.compileShader(shader);
    gl.attachShader(program, shader);
  }
  gl.linkProgram(program);
  const position = gl.getAttribLocation(program, "p");
  const color = gl.getUniformLocation(program, "c");
  const buffer = gl.createBuffer();
  let width = 1;
  let height = 1;

  const fill = (vertices, rgba) => {
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(vertices), gl.DYNAMIC_DRAW);
    gl.uniform4fv(color, rgba);
    gl.drawArrays(gl.TRIANGLE_STRIP, 0, vertices.length / 2);
  };

  return {
    begin(viewport) {
      width = viewport.width;
      height = viewport.height;
      gl.viewport(viewport.x, viewport.y, width, height);
      gl.useProgram(program);
      gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
      gl.enableVertexAttribArray(position);
      gl.vertexAttribPointer(position, 2, gl.FLOAT, false, 0, 0);
    },
    line(a, b, thickness, rgba) {
      const dx = (b.x - a.x) * width;
      const dy = (b.y - a.y) * height;
      const length = Math.hypot(dx, dy);
      if (length < 1e-3) return;
      const nx = ((-dy / length) * thickness) / width;
      const ny = ((dx / length) * thickness) / height;
      fill([a.x + nx, a.y + ny, a.x - nx, a.y - ny, b.x + nx, b.y + ny, b.x - nx, b.y - ny], rgba);
    },
    // A disc when inner is 0. Radii are in pixels.
    ring(center, inner, outer, rgba) {
      const vertices = [];
      for (let i = 0; i <= 32; i += 1) {
        const angle = (i / 32) * Math.PI * 2;
        for (const radius of [outer, inner]) {
          vertices.push(
            center.x + (Math.cos(angle) * radius * 2) / width,
            center.y + (Math.sin(angle) * radius * 2) / height
          );
        }
      }
      fill(vertices, rgba);
    },
  };
}
```

### `src/hooks/useCamera.js`

```js
import { useCallback, useEffect, useRef, useState } from "react";

function describeError(error) {
  const name = error?.name;
  if (name === "NotAllowedError" || name === "SecurityError") {
    return "Camera access was blocked. Allow the camera for this site (or open the app in its own tab) and try again.";
  }
  if (name === "NotFoundError" || name === "DevicesNotFoundError") {
    return "No camera was found on this device.";
  }
  if (name === "NotReadableError" || name === "TrackStartError") {
    return "The camera is being used by another app. Close it and try again.";
  }
  if (name === "OverconstrainedError") {
    return "This device has no suitable rear camera.";
  }
  return "The camera could not start. Check browser permissions and try again.";
}

// Asks the camera to keep refocusing. Only focus is set, so the picture size, and
// with it the measuring scale, stays the same.
async function enableContinuousFocus(track) {
  try {
    if (!track?.getCapabilities?.().focusMode?.includes("continuous")) return;
    await track.applyConstraints({ advanced: [{ focusMode: "continuous" }] });
  } catch {
    /* focus control is optional */
  }
}

/**
 * Owns the rear-camera MediaStream lifecycle and keeps it attached to a
 * <video> element rendered by the caller.
 */
export function useCamera() {
  const videoRef = useRef(null);
  const streamRef = useRef(null);
  const [status, setStatus] = useState("idle"); // idle | starting | live | error
  const [error, setError] = useState(null);
  const [frameSize, setFrameSize] = useState({ width: 0, height: 0 });

  const stop = useCallback(() => {
    const stream = streamRef.current;
    if (stream) {
      stream.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
    }
    if (videoRef.current) {
      videoRef.current.srcObject = null;
    }
    setStatus("idle");
  }, []);

  const start = useCallback(async () => {
    if (streamRef.current) return;
    if (typeof navigator === "undefined" || !navigator.mediaDevices?.getUserMedia) {
      setError("This browser cannot open the camera. Use a recent browser over HTTPS.");
      setStatus("error");
      return;
    }

    setStatus("starting");
    setError(null);

    try {
      let stream;
      try {
        stream = await navigator.mediaDevices.getUserMedia({
          audio: false,
          video: {
            facingMode: { ideal: "environment" },
            width: { ideal: 1920 },
            height: { ideal: 1080 },
          },
        });
      } catch (innerError) {
        if (innerError?.name === "OverconstrainedError" || innerError?.name === "NotFoundError") {
          stream = await navigator.mediaDevices.getUserMedia({ audio: false, video: true });
        } else {
          throw innerError;
        }
      }

      streamRef.current = stream;
      const video = videoRef.current;
      if (video) {
        video.srcObject = stream;
        video.muted = true;
        video.setAttribute("playsinline", "true");
        await video.play().catch(() => {});
      }
      enableContinuousFocus(stream.getVideoTracks()[0]);
      setStatus("live");
    } catch (startError) {
      const stream = streamRef.current;
      if (stream) {
        stream.getTracks().forEach((track) => track.stop());
        streamRef.current = null;
      }
      setError(describeError(startError));
      setStatus("error");
    }
  }, []);

  // The frame swaps width and height when the device rotates.
  useEffect(() => {
    const video = videoRef.current;
    if (!video) return;
    const update = () => {
      if (video.videoWidth && video.videoHeight) {
        setFrameSize({ width: video.videoWidth, height: video.videoHeight });
      }
    };
    video.addEventListener("loadedmetadata", update);
    video.addEventListener("resize", update);
    return () => {
      video.removeEventListener("loadedmetadata", update);
      video.removeEventListener("resize", update);
    };
  }, []);

  useEffect(
    () => () => {
      const stream = streamRef.current;
      if (stream) stream.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
    },
    []
  );

  return {
    videoRef,
    frameSize,
    status,
    error,
    start,
    stop,
    isLive: status === "live",
    isStarting: status === "starting",
  };
}
```

### `src/hooks/useArMeasure.js`

```js
import { useCallback, useEffect, useRef, useState } from "react";
import { createRenderer, distanceMm, multiply, projectLine, projectPoint } from "@/lib/ar";

const GREEN = [0.29, 0.87, 0.5, 1];
const WHITE = [1, 1, 1, 1];
const DARK = [0.05, 0.05, 0.09, 1];

const IDLE = { active: false, tracking: false, aiming: false, placed: 0, mm: null };

function describeError(error) {
  if (error?.name === "NotAllowedError" || error?.name === "SecurityError") {
    return "AR was blocked. Allow camera and AR access for this site, then try again.";
  }
  if (error?.name === "NotSupportedError") {
    return "This phone or browser can't run AR here. Use Chrome on an Android phone with Google Play Services for AR.";
  }
  return "AR could not start. Update Chrome and Google Play Services for AR, then try again.";
}

const copyPosition = ({ x, y, z }) => ({ x, y, z });

/**
 * Runs a WebXR AR session (ARCore on Android). A ray from the centre of the
 * screen finds the real surface being aimed at. Points are locked to the room,
 * so they stay put when the phone moves, even out of view.
 */
export function useArMeasure() {
  const overlayRef = useRef(null);
  const sessionRef = useRef(null);
  const busyRef = useRef(false);
  const pointsRef = useRef([]);
  const placeRequestedRef = useRef(false);
  const [supported, setSupported] = useState(null); // null while checking
  const [state, setState] = useState(IDLE);

  useEffect(() => {
    let current = true;
    const check = navigator.xr?.isSessionSupported?.("immersive-ar") ?? Promise.resolve(false);
    check.then(
      (value) => current && setSupported(Boolean(value)),
      () => current && setSupported(false)
    );
    return () => {
      current = false;
      sessionRef.current?.end().catch(() => {});
    };
  }, []);

  const releasePoints = () => {
    placeRequestedRef.current = false;
    pointsRef.current.forEach((point) => {
      point.removed = true;
      point.anchor?.delete();
    });
    pointsRef.current = [];
  };

  const addPoint = (position, hitResult) => {
    const point = { position, anchor: null, removed: false };
    pointsRef.current = [...pointsRef.current, point];
    // Anchors are optional: without one the point keeps its position in the room.
    hitResult.createAnchor?.().then(
      (anchor) => {
        if (point.removed) anchor.delete();
        else point.anchor = anchor;
      },
      () => {}
    );
  };

  // Resolves to null on success, or a message to show.
  const start = useCallback(async () => {
    if (sessionRef.current || busyRef.current) return null;
    if (!navigator.xr) return describeError({ name: "NotSupportedError" });
    busyRef.current = true;
    let session;
    try {
      session = await navigator.xr.requestSession("immersive-ar", {
        requiredFeatures: ["hit-test", "dom-overlay"],
        optionalFeatures: ["anchors"],
        domOverlay: { root: overlayRef.current },
      });
      sessionRef.current = session;
      session.addEventListener("end", () => {
        releasePoints();
        placeRequestedRef.current = false;
        sessionRef.current = null;
        setState(IDLE);
      });

      const canvas = document.createElement("canvas");
      const gl = canvas.getContext("webgl", { xrCompatible: true, alpha: true });
      if (!gl) throw new Error("WebGL is unavailable");
      const layer = new window.XRWebGLLayer(session, gl);
      session.updateRenderState({ baseLayer: layer });
      const renderer = createRenderer(gl);
      const space = await session.requestReferenceSpace("local");
      const viewerSpace = await session.requestReferenceSpace("viewer");
      const hitSource = await session.requestHitTestSource({ space: viewerSpace });

      const onFrame = (_time, frame) => {
        session.requestAnimationFrame(onFrame);
        const pose = frame.getViewerPose(space);
        const tracking = Boolean(pose) && !pose.emulatedPosition;

        const result = tracking ? frame.getHitTestResults(hitSource)[0] : null;
        const hitPose = result?.getPose(space);
        const aim = hitPose ? copyPosition(hitPose.transform.position) : null;

        // Taps are handled here because WebXR only allows anchors to be created
        // while the frame that found the surface is active.
        if (placeRequestedRef.current) {
          placeRequestedRef.current = false;
          if (aim && pointsRef.current.length < 2) addPoint(aim, result);
        }

        // ARCore refines its map as it goes; anchored points follow it.
        const points = pointsRef.current;
        points.forEach((point) => {
          const anchorPose = point.anchor && frame.getPose(point.anchor.anchorSpace, space);
          if (anchorPose) point.position = copyPosition(anchorPose.transform.position);
        });

        const end = points[1]?.position ?? (points.length === 1 ? aim : null);

        gl.bindFramebuffer(gl.FRAMEBUFFER, layer.framebuffer);
        gl.clearColor(0, 0, 0, 0);
        gl.clear(gl.COLOR_BUFFER_BIT);
        if (tracking) {
          for (const view of pose.views) {
            const viewport = layer.getViewport(view);
            const matrix = multiply(view.projectionMatrix, view.transform.inverse.matrix);
            const unit = Math.min(viewport.width, viewport.height) / 360;
            renderer.begin(viewport);
            if (end) {
              const line = projectLine(matrix, points[0].position, end);
              if (line) renderer.line(line[0], line[1], 3 * unit, GREEN);
            }
            points.forEach((point) => {
              const at = projectPoint(matrix, point.position);
              if (!at) return;
              renderer.ring(at, 0, 8 * unit, DARK);
              renderer.ring(at, 0, 6 * unit, GREEN);
            });
            if (aim && points.length < 2) {
              const at = projectPoint(matrix, aim);
              if (at) {
                renderer.ring(at, 15 * unit, 18 * unit, WHITE);
                renderer.ring(at, 0, 2.5 * unit, WHITE);
              }
            }
          }
        }

        const next = {
          active: true,
          tracking,
          aiming: Boolean(aim),
          placed: points.length,
          mm: end ? Math.round(distanceMm(points[0].position, end)) : null,
        };
        setState((prev) => (Object.keys(next).every((key) => prev[key] === next[key]) ? prev : next));
      };
      session.requestAnimationFrame(onFrame);
      setState({ ...IDLE, active: true });
      return null;
    } catch (error) {
      await session?.end().catch(() => {});
      return describeError(error);
    } finally {
      busyRef.current = false;
    }
  }, []);

  const placePoint = useCallback(() => {
    placeRequestedRef.current = true;
  }, []);

  const clear = useCallback(releasePoints, []);
  const stop = useCallback(() => sessionRef.current?.end().catch(() => {}), []);

  return { overlayRef, supported, ...state, start, stop, placePoint, clear };
}
```

### `src/components/measure/MeasureApp.jsx`

```jsx
import { useEffect, useState } from "react";
import { toast } from "sonner";
import { useCamera } from "@/hooks/useCamera";
import {
  CREDIT_CARD_MM,
  UNITS,
  UNIT_ORDER,
  describeCalibration,
  formatReference,
  formatValue,
  frameDistance,
  getFrameLayout,
  loadCalibration,
  mmToUnit,
  saveCalibration,
  unitToMm,
  unitsPerMmFromDistance,
} from "@/lib/measure";
import { useArMeasure } from "@/hooks/useArMeasure";
import ArOverlay from "@/components/measure/ArOverlay";
import CameraStage from "@/components/measure/CameraStage";
import TopBar from "@/components/measure/TopBar";
import MeasurementReadout from "@/components/measure/MeasurementReadout";
import ControlBar from "@/components/measure/ControlBar";
import CalibrateDialog from "@/components/measure/CalibrateDialog";
import DistanceDialog from "@/components/measure/DistanceDialog";
import AccuracyDialog from "@/components/measure/AccuracyDialog";
import PwaRegister from "@/components/measure/PwaRegister";

function getStatus({ cameraStatus, cameraError, mode, points, calibration }) {
  if (cameraStatus === "error") return cameraError || "The camera could not start.";
  if (cameraStatus === "starting") return "Starting the rear camera…";
  if (cameraStatus !== "live") return "Tap Start camera to open your rear camera.";

  if (mode === "calibrate") {
    if (points.length === 0) return "Press one edge of a known object, like a credit card, and drag to the other edge. No object? Calibrate by distance.";
    if (points.length === 1) return "Point 1 is locked. Drag or tap to place point 2 on the other edge.";
    return "Drag or tap to move point 2 — point 1 stays fixed.";
  }

  if (!calibration) return "No scale saved yet. Switch to Calibrate to set one.";
  if (points.length === 0) return "Press one end of the object and drag to the other. You can also tap each end.";
  if (points.length === 1) return "Now drag or tap to the second end.";
  return "Drag or tap to move point 2. Both points stay until you clear them.";
}

export default function MeasureApp() {
  const camera = useCamera();
  const { frameSize } = camera;
  const ar = useArMeasure();
  const [mode, setMode] = useState("calibrate");
  const [unit, setUnit] = useState("mm");
  const [points, setPoints] = useState([]);
  const [previewPoint, setPreviewPoint] = useState(null);
  const [stageSize, setStageSize] = useState({ width: 0, height: 0 });
  const [calibration, setCalibration] = useState(null);
  const [calibrateOpen, setCalibrateOpen] = useState(false);
  const [distanceOpen, setDistanceOpen] = useState(false);
  const [accuracyOpen, setAccuracyOpen] = useState(false);

  useEffect(() => {
    const saved = loadCalibration();
    if (saved) {
      setCalibration(saved);
      if (UNIT_ORDER.includes(saved.referenceUnit)) setUnit(saved.referenceUnit);
    }
  }, []);

  const clearPoints = () => {
    setPoints([]);
    setPreviewPoint(null);
  };

  // Rotating swaps the frame's sides, so points placed on the old frame no longer line up.
  useEffect(() => {
    clearPoints();
    setCalibrateOpen(false);
  }, [frameSize.width, frameSize.height]);

  // While point 2 is being aimed, the line and the reading follow the pointer.
  const linePoints = previewPoint && points.length > 0 ? [points[0], previewPoint] : points;
  const distanceUnits =
    linePoints.length === 2 ? frameDistance(linePoints[0], linePoints[1], frameSize) : 0;
  const layout = getFrameLayout(stageSize, frameSize);
  const pixelLength = layout ? Math.round(distanceUnits * Math.max(layout.width, layout.height)) : 0;
  const measuredMm =
    calibration && distanceUnits > 0 ? distanceUnits / calibration.unitsPerMm : null;

  const status = getStatus({
    cameraStatus: camera.status,
    cameraError: camera.error,
    mode,
    points,
    calibration,
  });

  let lineLabel = null;
  if (linePoints.length === 2) {
    if (mode === "calibrate") {
      lineLabel = pixelLength > 0 ? `${pixelLength} px` : null;
    } else if (measuredMm != null) {
      lineLabel = `${formatValue(measuredMm, unit)} ${UNITS[unit].label}`;
    }
  }

  const handlePlacePoint = (point) => {
    setPreviewPoint(null);
    if (points.length === 0) {
      setPoints([point]);
      return;
    }
    const hadTwoPoints = points.length === 2;
    setPoints([points[0], point]);
    if (mode === "calibrate" && !hadTwoPoints) setCalibrateOpen(true);
  };

  const handleModeChange = (nextMode) => {
    setMode(nextMode);
    clearPoints();
    setCalibrateOpen(false);
  };

  const handleToggleCamera = () => {
    if (camera.isLive) {
      camera.stop();
      clearPoints();
    } else {
      camera.start();
    }
  };

  const handleCalibrateSubmit = ({ value, unit: referenceUnit }) => {
    if (!(distanceUnits > 0)) return;
    const referenceMm = unitToMm(value, referenceUnit);
    if (!(referenceMm > 0)) return;

    const next = {
      type: "reference",
      unitsPerMm: distanceUnits / referenceMm,
      referenceMm,
      referenceUnit,
      savedAt: Date.now(),
    };

    setCalibration(next);
    saveCalibration(next);
    setUnit(referenceUnit);
    setCalibrateOpen(false);
    clearPoints();
    setMode("measure");
    toast.success(`Calibrated with a ${formatReference(referenceMm, referenceUnit)} reference`);
  };

  const handleDistanceSubmit = (distanceMm) => {
    const unitsPerMm = unitsPerMmFromDistance(distanceMm);
    if (!unitsPerMm) return;

    const next = { type: "distance", unitsPerMm, distanceMm, savedAt: Date.now() };
    setCalibration(next);
    saveCalibration(next);
    setDistanceOpen(false);
    clearPoints();
    setMode("measure");
    toast.success(`Estimated scale set for ${distanceMm} mm away`);
  };

  const handleStartAr = async () => {
    // AR needs the camera to itself.
    if (camera.isLive) {
      camera.stop();
      clearPoints();
    }
    const problem = await ar.start();
    if (problem) toast.error(problem);
  };

  const handleCycleUnit = () => {
    setUnit((current) => UNIT_ORDER[(UNIT_ORDER.indexOf(current) + 1) % UNIT_ORDER.length]);
  };

  const hasReference = calibration?.type === "reference";
  const defaultUnit = hasReference ? calibration.referenceUnit : "mm";
  const defaultLength = hasReference
    ? Number(mmToUnit(calibration.referenceMm, calibration.referenceUnit).toFixed(2))
    : CREDIT_CARD_MM;

  return (
    <div className="flex min-h-[100dvh] justify-center bg-[#0f0f1a] font-body text-white">
      <div className="relative flex h-[100dvh] w-full max-w-[560px] flex-col overflow-hidden [@media(orientation:landscape)_and_(max-height:500px)]:max-w-none [@media(orientation:landscape)_and_(max-height:500px)]:flex-row border-white/5 sm:border-x">
        <div className="relative flex-1 overflow-hidden">
          <CameraStage
            videoRef={camera.videoRef}
            frameSize={frameSize}
            isLive={camera.isLive}
            isStarting={camera.isStarting}
            points={linePoints}
            placedCount={points.length}
            mode={mode}
            lineLabel={lineLabel}
            onPlacePoint={handlePlacePoint}
            onPreviewChange={setPreviewPoint}
            onSizeChange={setStageSize}
          />
          <TopBar
            calibrated={Boolean(calibration)}
            scaleLabel={
              calibration
                ? `${hasReference ? "Calibrated" : "Estimated"} · ${describeCalibration(calibration)}`
                : "Not calibrated yet"
            }
            onAccuracy={() => setAccuracyOpen(true)}
          />
        </div>

        <div className="relative z-10 shrink-0 border-t border-white/5 bg-[#0f0f1a] [@media(orientation:landscape)_and_(max-height:500px)]:flex [@media(orientation:landscape)_and_(max-height:500px)]:w-[300px] [@media(orientation:landscape)_and_(max-height:500px)]:flex-col [@media(orientation:landscape)_and_(max-height:500px)]:justify-center [@media(orientation:landscape)_and_(max-height:500px)]:border-l [@media(orientation:landscape)_and_(max-height:500px)]:border-t-0">
          <MeasurementReadout
            mode={mode}
            points={points}
            calibration={calibration}
            unit={unit}
            measuredMm={measuredMm}
            referenceLabel={describeCalibration(calibration) ?? "Not set yet"}
            onSetLength={() => setCalibrateOpen(true)}
          />

          <p className="mx-5 mb-3 mt-1 min-h-[40px] text-[12px] leading-relaxed text-white/45">{status}</p>

          <ControlBar
            mode={mode}
            onModeChange={handleModeChange}
            onStartAr={handleStartAr}
            arSupported={ar.supported}
            onOpenDistance={() => setDistanceOpen(true)}
            isLive={camera.isLive}
            isStarting={camera.isStarting}
            onToggleCamera={handleToggleCamera}
            unit={unit}
            onCycleUnit={handleCycleUnit}
            onClear={clearPoints}
            canClear={points.length > 0}
          />
        </div>

        <CalibrateDialog
          open={calibrateOpen}
          onOpenChange={setCalibrateOpen}
          defaultLength={defaultLength}
          defaultUnit={defaultUnit}
          pixelLength={pixelLength}
          onSubmit={handleCalibrateSubmit}
          onRedoPoints={clearPoints}
        />
        <DistanceDialog
          open={distanceOpen}
          onOpenChange={setDistanceOpen}
          defaultDistance={calibration?.distanceMm}
          onSubmit={handleDistanceSubmit}
        />
        <AccuracyDialog open={accuracyOpen} onOpenChange={setAccuracyOpen} />
        <ArOverlay ar={ar} unit={unit} onCycleUnit={handleCycleUnit} />
        <PwaRegister />
      </div>
    </div>
  );
}
```

### `src/components/measure/ArOverlay.jsx`

```jsx
import { ArrowLeftRight, Plus, RotateCcw, X } from "lucide-react";
import { formatLength, UNITS } from "@/lib/measure";

function getHint({ tracking, aiming, placed }) {
  if (placed === 2) return "Both points are locked. Walk around to check them.";
  if (!tracking) return "Finding your position. Move the phone slowly from side to side.";
  if (!aiming) {
    return placed === 1
      ? "Point 1 is locked. Aim at a surface to continue the line."
      : "Aim at a surface and move the phone slowly from side to side until a ring appears.";
  }
  return placed === 1
    ? "Point 1 is locked. Aim the ring at the other end, then tap."
    : "Aim the ring at the first end, then tap.";
}

// The controls shown over the camera during AR. The browser displays only this
// element while AR runs, so it must hold everything the user needs.
export default function ArOverlay({ ar, unit, onCycleUnit }) {
  const { active, aiming, placed, mm } = ar;
  const done = placed === 2;
  const canPlace = aiming && !done;

  return (
    <div
      ref={ar.overlayRef}
      onClick={canPlace ? ar.placePoint : undefined}
      className={active ? "fixed inset-0 z-50 select-none font-body text-white" : "hidden"}
    >
      {active && (
        <>
          <div className="absolute inset-x-0 top-0 flex items-start justify-between gap-3 px-4 pt-[calc(env(safe-area-inset-top,0px)+14px)]">
            <p
              role="status"
              className="rounded-2xl bg-[#0f0f1a]/85 px-4 py-2.5 text-[13px] leading-snug text-white/90"
            >
              {getHint(ar)}
            </p>
            <button
              type="button"
              aria-label="Exit AR"
              onClick={(event) => {
                event.stopPropagation();
                ar.stop();
              }}
              className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-[#0f0f1a]/85 active:scale-[0.96]"
            >
              <X className="h-5 w-5" strokeWidth={2.2} />
            </button>
          </div>

          <div
            onClick={(event) => event.stopPropagation()}
            className="absolute inset-x-0 bottom-0 px-4 pb-[calc(env(safe-area-inset-bottom,0px)+18px)]"
          >
            <div className="mx-auto max-w-[420px] rounded-2xl bg-[#0f0f1a]/90 p-4">
              <div className="flex items-end justify-between gap-3">
                <p data-testid="ar-reading" className="flex items-end gap-2 text-[#4ade80]">
                  <span className="font-mono text-[44px] font-bold leading-none tracking-tight tabular-nums">
                    {mm == null ? "--" : formatLength(mm, unit)}
                  </span>
                  <span className="text-lg font-semibold">{UNITS[unit].label}</span>
                </p>
                <button
                  type="button"
                  onClick={onCycleUnit}
                  aria-label="Change units"
                  className="flex h-11 items-center gap-1.5 rounded-xl border border-white/15 px-3 text-[12px] font-semibold text-white/85 active:scale-[0.98]"
                >
                  <ArrowLeftRight className="h-4 w-4" strokeWidth={2.1} />
                  Units
                </button>
              </div>

              <div className="mt-3 flex gap-2">
                {placed === 1 && (
                  <button
                    type="button"
                    onClick={ar.clear}
                    className="flex h-12 flex-1 items-center justify-center gap-2 rounded-xl border border-white/15 text-[13px] font-semibold text-white/85 active:scale-[0.98]"
                  >
                    <RotateCcw className="h-4 w-4" strokeWidth={2.1} />
                    Redo
                  </button>
                )}
                <button
                  type="button"
                  onClick={done ? ar.clear : ar.placePoint}
                  disabled={!done && !aiming}
                  className="flex h-12 flex-[1.8] items-center justify-center gap-2 rounded-xl bg-[#4ade80] text-[14px] font-bold text-[#06210f] active:scale-[0.98] disabled:opacity-40"
                >
                  {done ? (
                    "New measurement"
                  ) : (
                    <>
                      <Plus className="h-4 w-4" strokeWidth={2.6} />
                      {`Set point ${placed + 1}`}
                    </>
                  )}
                </button>
              </div>
            </div>
          </div>
        </>
      )}
    </div>
  );
}
```

### `src/components/measure/CameraStage.jsx`

```jsx
import { useEffect, useRef, useState } from "react";
import { Camera } from "lucide-react";
import { getFrameLayout } from "@/lib/measure";
import { cn } from "@/lib/utils";

const ACCENTS = { calibrate: "#fbbf24", measure: "#4ade80" };
const DRAG_THRESHOLD_PX = 12;

function roundedRect(ctx, x, y, width, height, radius) {
  const r = Math.min(radius, width / 2, height / 2);
  ctx.beginPath();
  ctx.moveTo(x + r, y);
  ctx.lineTo(x + width - r, y);
  ctx.quadraticCurveTo(x + width, y, x + width, y + r);
  ctx.lineTo(x + width, y + height - r);
  ctx.quadraticCurveTo(x + width, y + height, x + width - r, y + height);
  ctx.lineTo(x + r, y + height);
  ctx.quadraticCurveTo(x, y + height, x, y + height - r);
  ctx.lineTo(x, y + r);
  ctx.quadraticCurveTo(x, y, x + r, y);
  ctx.closePath();
}

function drawPoint(ctx, x, y, { index, filled, color, locked, mode, stageWidth }) {
  ctx.save();

  if (locked && mode === "calibrate") {
    // Calibrating: a gold double ring and a badge show that point 1 is fixed.
    ctx.beginPath();
    ctx.arc(x, y, 28, 0, Math.PI * 2);
    ctx.strokeStyle = "rgba(251,191,36,0.45)";
    ctx.lineWidth = 2.5;
    ctx.setLineDash([5, 5]);
    ctx.stroke();
    ctx.setLineDash([]);

    ctx.beginPath();
    ctx.arc(x, y, 18, 0, Math.PI * 2);
    ctx.strokeStyle = color;
    ctx.lineWidth = 2;
    ctx.stroke();

    // Beside the index chip, on whichever side has room.
    const badgeX = x + 48 > stageWidth - 4 ? x - 48 : x + 12;
    roundedRect(ctx, badgeX, y - 32, 36, 16, 8);
    ctx.fillStyle = color;
    ctx.fill();
    ctx.fillStyle = "#0f0f1a";
    ctx.font = "700 9px ui-sans-serif, system-ui, sans-serif";
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.fillText("LOCK", badgeX + 18, y - 23.5);
  } else if (locked) {
    // Measuring: a quieter dashed halo.
    ctx.beginPath();
    ctx.arc(x, y, 21, 0, Math.PI * 2);
    ctx.strokeStyle = "rgba(255,255,255,0.32)";
    ctx.lineWidth = 1.5;
    ctx.setLineDash([4, 6]);
    ctx.stroke();
    ctx.setLineDash([]);
  }

  ctx.beginPath();
  ctx.arc(x, y, 10, 0, Math.PI * 2);
  ctx.fillStyle = filled ? color : "rgba(12,12,22,0.7)";
  ctx.fill();
  ctx.lineWidth = 2.5;
  ctx.strokeStyle = filled ? color : "#ffffff";
  ctx.stroke();

  // Index chip
  roundedRect(ctx, x - 8, y - 32, 16, 16, 8);
  ctx.fillStyle = index === 0 ? color : "rgba(255,255,255,0.18)";
  ctx.fill();
  ctx.fillStyle = index === 0 ? "#0f0f1a" : "#ffffff";
  ctx.font = "600 10px ui-sans-serif, system-ui, sans-serif";
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  ctx.fillText(String(index + 1), x, y - 23.5);

  ctx.restore();
}

export default function CameraStage({
  videoRef,
  frameSize,
  isLive,
  isStarting,
  points,
  placedCount,
  mode,
  lineLabel,
  onPlacePoint,
  onPreviewChange,
  onSizeChange,
}) {
  const hostRef = useRef(null);
  const canvasRef = useRef(null);
  const dragRef = useRef(null);
  const [size, setSize] = useState({ width: 0, height: 0 });

  useEffect(() => {
    const host = hostRef.current;
    if (!host) return;
    const update = () => {
      const rect = host.getBoundingClientRect();
      setSize((prev) =>
        Math.abs(prev.width - rect.width) < 0.5 && Math.abs(prev.height - rect.height) < 0.5
          ? prev
          : { width: rect.width, height: rect.height }
      );
    };
    update();
    const observer = new ResizeObserver(update);
    observer.observe(host);
    return () => observer.disconnect();
  }, []);

  useEffect(() => {
    onSizeChange?.(size);
  }, [size, onSizeChange]);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas || !size.width || !size.height) return;
    const ctx = canvas.getContext("2d");
    if (!ctx) return;

    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    canvas.width = Math.round(size.width * dpr);
    canvas.height = Math.round(size.height * dpr);
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, size.width, size.height);

    const w = size.width;
    const h = size.height;
    const accent = ACCENTS[mode] || ACCENTS.measure;

    // Faint thirds grid for aiming
    ctx.save();
    ctx.strokeStyle = "rgba(255,255,255,0.05)";
    ctx.lineWidth = 1;
    for (let i = 1; i <= 2; i += 1) {
      ctx.beginPath();
      ctx.moveTo((w * i) / 3, 0);
      ctx.lineTo((w * i) / 3, h);
      ctx.stroke();
      ctx.beginPath();
      ctx.moveTo(0, (h * i) / 3);
      ctx.lineTo(w, (h * i) / 3);
      ctx.stroke();
    }
    ctx.restore();

    const layout = getFrameLayout(size, frameSize);
    const px = layout
      ? points.map((p) => ({
          x: layout.left + p.x * layout.width,
          y: layout.top + p.y * layout.height,
        }))
      : [];

    if (px.length === 2) {
      ctx.save();
      ctx.strokeStyle = accent;
      ctx.lineWidth = 2.5;
      ctx.lineCap = "round";
      ctx.shadowColor = accent;
      ctx.shadowBlur = 14;
      if (mode === "calibrate") ctx.setLineDash([12, 8]);
      ctx.beginPath();
      ctx.moveTo(px[0].x, px[0].y);
      ctx.lineTo(px[1].x, px[1].y);
      ctx.stroke();
      ctx.restore();
    }

    px.forEach((p, index) => {
      drawPoint(ctx, p.x, p.y, {
        index,
        filled: index === 0,
        color: accent,
        locked: index === 0 && px.length === 2,
        mode,
        stageWidth: w,
      });
    });

    if (px.length === 2 && lineLabel) {
      const midX = (px[0].x + px[1].x) / 2;
      const midY = (px[0].y + px[1].y) / 2;
      ctx.save();
      ctx.font = "600 14px ui-sans-serif, system-ui, sans-serif";
      const pillW = ctx.measureText(lineLabel).width + 24;
      const pillH = 28;
      const pillX = Math.min(Math.max(midX - pillW / 2, 6), Math.max(w - pillW - 6, 6));
      const pillY = Math.min(Math.max(midY - pillH - 22, 6), Math.max(h - pillH - 6, 6));
      roundedRect(ctx, pillX, pillY, pillW, pillH, 14);
      ctx.fillStyle = "rgba(12,12,22,0.85)";
      ctx.fill();
      ctx.strokeStyle = "rgba(255,255,255,0.14)";
      ctx.lineWidth = 1;
      ctx.stroke();
      ctx.fillStyle = accent;
      ctx.textAlign = "center";
      ctx.textBaseline = "middle";
      ctx.fillText(lineLabel, pillX + pillW / 2, pillY + pillH / 2 + 0.5);
      ctx.restore();
    }
  }, [points, mode, lineLabel, size, frameSize]);

  // Pointer position as a camera-frame point, kept inside the visible stage.
  const toFramePoint = (event) => {
    const rect = hostRef.current?.getBoundingClientRect();
    const layout = rect && getFrameLayout(rect, frameSize);
    if (!layout) return null;
    const x = Math.min(Math.max(event.clientX - rect.left, 0), rect.width);
    const y = Math.min(Math.max(event.clientY - rect.top, 0), rect.height);
    return { x: (x - layout.left) / layout.width, y: (y - layout.top) / layout.height };
  };

  const handlePointerDown = (event) => {
    if (!isLive || dragRef.current || event.button !== 0) return;
    const point = toFramePoint(event);
    if (!point) return;
    event.currentTarget.setPointerCapture(event.pointerId);
    const startsLine = placedCount === 0;
    dragRef.current = {
      pointerId: event.pointerId,
      startX: event.clientX,
      startY: event.clientY,
      // The press that places point 1 only becomes a line once the finger moves.
      drawing: !startsLine,
    };
    if (startsLine) onPlacePoint?.(point);
    else onPreviewChange?.(point);
  };

  const handlePointerMove = (event) => {
    if (!isLive) return;
    const drag = dragRef.current;
    if (drag) {
      if (drag.pointerId !== event.pointerId) return;
      if (!drag.drawing) {
        const moved = Math.hypot(event.clientX - drag.startX, event.clientY - drag.startY);
        if (moved < DRAG_THRESHOLD_PX) return;
        drag.drawing = true;
      }
    } else if (event.pointerType !== "mouse" || placedCount !== 1) {
      return; // Only a mouse can hover, and only while point 2 is still to be placed.
    }
    onPreviewChange?.(toFramePoint(event));
  };

  const handlePointerUp = (event) => {
    const drag = dragRef.current;
    if (drag?.pointerId !== event.pointerId) return;
    dragRef.current = null;
    const point = isLive && drag.drawing ? toFramePoint(event) : null;
    if (point) onPlacePoint?.(point);
    else onPreviewChange?.(null);
  };

  const handlePointerCancel = (event) => {
    if (dragRef.current?.pointerId !== event.pointerId) return;
    dragRef.current = null;
    onPreviewChange?.(null);
  };

  const handlePointerLeave = () => {
    if (!dragRef.current) onPreviewChange?.(null);
  };

  return (
    <div
      ref={hostRef}
      onPointerDown={handlePointerDown}
      onPointerMove={handlePointerMove}
      onPointerUp={handlePointerUp}
      onPointerCancel={handlePointerCancel}
      onPointerLeave={handlePointerLeave}
      style={{ touchAction: "none" }}
      className={cn(
        "absolute inset-0 select-none overflow-hidden bg-[#0b0b14]",
        isLive ? "cursor-crosshair" : "cursor-default"
      )}
    >
      <video
        ref={videoRef}
        autoPlay
        playsInline
        muted
        className={cn(
          "absolute inset-0 h-full w-full object-cover transition-opacity duration-500",
          isLive ? "opacity-100" : "opacity-0"
        )}
      />

      <div className="pointer-events-none absolute inset-0 bg-[radial-gradient(circle_at_50%_45%,transparent_35%,rgba(6,6,12,0.55)_100%)]" />

      <canvas ref={canvasRef} className="pointer-events-none absolute inset-0 h-full w-full" />

      {!isLive && (
        <div className="absolute inset-0 flex flex-col items-center justify-center gap-3 px-10 text-center">
          <div className="flex h-16 w-16 items-center justify-center rounded-2xl border border-white/10 bg-white/[0.04]">
            <Camera className="h-7 w-7 text-[#4ade80]" strokeWidth={1.6} />
          </div>
          <p className="text-[15px] font-semibold text-white/75">
            {isStarting ? "Starting camera…" : "Camera is off"}
          </p>
          <p className="max-w-[260px] text-[12px] leading-relaxed text-white/40">
            {isStarting
              ? "Allow camera access when your browser asks."
              : "Tap Start camera below and allow access. Your video never leaves this device."}
          </p>
        </div>
      )}

      {isLive && points.length === 0 && (
        <div className="pointer-events-none absolute inset-0 flex items-center justify-center">
          <div className="flex h-24 w-24 items-center justify-center rounded-full border border-dashed border-white/25">
            <div className="h-2 w-2 rounded-full bg-[#4ade80]" />
          </div>
        </div>
      )}
    </div>
  );
}
```

### `src/components/measure/MeasurementReadout.jsx`

```jsx
import { formatValue } from "@/lib/measure";

export default function MeasurementReadout({
  mode,
  points,
  calibration,
  unit,
  measuredMm,
  referenceLabel,
  onSetLength,
}) {
  return (
    <div className="px-5 pt-3">
      {mode === "measure" ? (
        measuredMm != null ? (
          <div className="flex h-[58px] items-end gap-2">
            <span className="font-mono text-[54px] font-bold leading-[0.95] tracking-tight text-[#4ade80] tabular-nums">
              {formatValue(measuredMm, unit)}
            </span>
            <span className="pb-1.5 text-xl font-semibold text-[#4ade80]/60">{unit}</span>
          </div>
        ) : (
          <div className="flex h-[58px] items-center">
            <p className="text-[13px] leading-snug text-white/40">
              {calibration
                ? "Tap two points on the object to measure it."
                : "Calibrate first to set your scale."}
            </p>
          </div>
        )
      ) : points.length === 2 ? (
        <div className="flex h-[58px] items-center justify-between gap-3">
          <div className="min-w-0">
            <p className="text-[10px] font-medium uppercase tracking-[0.16em] text-white/35">
              Reference length
            </p>
            <p className="truncate text-[15px] font-medium text-white">{referenceLabel}</p>
          </div>
          <button
            type="button"
            onClick={onSetLength}
            className="shrink-0 rounded-xl bg-[#4ade80] px-4 py-2.5 text-[13px] font-bold text-[#06210f] transition-transform active:scale-[0.97]"
          >
            Set length
          </button>
        </div>
      ) : (
        <div className="flex h-[58px] items-center">
          <p className="text-[13px] leading-snug text-white/40">
            Calibrate with a known object to set your scale.
          </p>
        </div>
      )}
    </div>
  );
}
```

### `src/components/measure/ControlBar.jsx`

```jsx
import { ArrowLeftRight, Box, Camera, CameraOff, Eraser, MoveVertical, Ruler, Target } from "lucide-react";
import { cn } from "@/lib/utils";

const MODES = [
  { id: "calibrate", label: "Calibrate", Icon: Target },
  { id: "measure", label: "Measure", Icon: Ruler },
];

export default function ControlBar({
  mode,
  onModeChange,
  onStartAr,
  arSupported,
  onOpenDistance,
  isLive,
  isStarting,
  onToggleCamera,
  unit,
  onCycleUnit,
  onClear,
  canClear,
}) {
  const CameraIcon = isLive ? CameraOff : Camera;

  return (
    <div className="px-4 pb-[calc(env(safe-area-inset-bottom,0px)+14px)]">
      <div className="flex gap-1 rounded-2xl border border-white/10 bg-white/[0.04] p-1">
        {MODES.map(({ id, label, Icon }) => {
          const active = mode === id;
          return (
            <button
              key={id}
              type="button"
              onClick={() => onModeChange(id)}
              aria-pressed={active}
              className={cn(
                "flex h-11 flex-1 items-center justify-center gap-2 rounded-xl text-[13px] font-semibold transition-colors",
                active
                  ? "bg-[#4ade80]/15 text-[#4ade80] shadow-[inset_0_0_0_1px_rgba(74,222,128,0.35)]"
                  : "text-white/45 active:bg-white/5"
              )}
            >
              <Icon className="h-4 w-4" strokeWidth={2.2} />
              {label}
            </button>
          );
        })}
      </div>

      <div className="mt-2 flex gap-2">
        <button
          type="button"
          onClick={onStartAr}
          className={cn(
            "flex h-11 flex-1 items-center justify-center gap-1.5 whitespace-nowrap rounded-xl text-[12px] font-bold transition-colors active:scale-[0.98]",
            arSupported
              ? "bg-[#4ade80] text-[#06210f]"
              : "border border-white/10 bg-white/[0.06] text-white/45"
          )}
        >
          <Box className="h-4 w-4 shrink-0" strokeWidth={2.2} />
          Measure in AR
        </button>
        {mode === "calibrate" && (
          <button
            type="button"
            onClick={onOpenDistance}
            className="flex h-11 flex-[1.25] items-center justify-center gap-1.5 whitespace-nowrap rounded-xl border border-amber-400/30 bg-amber-400/10 text-[12px] font-semibold text-amber-300 transition-colors active:scale-[0.98]"
          >
            <MoveVertical className="h-4 w-4 shrink-0" strokeWidth={2.1} />
            Calibrate by distance
          </button>
        )}
      </div>

      <div className="mt-2 flex gap-2">
        <button
          type="button"
          onClick={onToggleCamera}
          disabled={isStarting}
          className={cn(
            "flex h-12 flex-[1.35] items-center justify-center gap-2 rounded-xl border text-[12px] font-semibold transition-colors active:scale-[0.98] disabled:opacity-60",
            isLive
              ? "border-white/10 bg-white/[0.06] text-white/75"
              : "border-[#4ade80]/30 bg-[#4ade80]/12 text-[#4ade80]"
          )}
        >
          <CameraIcon className="h-4 w-4" strokeWidth={2.1} />
          {isLive ? "Stop camera" : isStarting ? "Starting…" : "Start camera"}
        </button>

        <button
          type="button"
          onClick={onCycleUnit}
          aria-label="Change units"
          className="flex h-12 flex-1 items-center justify-center gap-1.5 rounded-xl border border-white/10 bg-white/[0.06] text-[12px] font-semibold text-white/75 transition-colors active:scale-[0.98] active:bg-white/10"
        >
          <ArrowLeftRight className="h-4 w-4" strokeWidth={2.1} />
          <span className="text-white/40">Units</span>
          <span className="font-mono text-[#4ade80]">{unit}</span>
        </button>

        <button
          type="button"
          onClick={onClear}
          disabled={!canClear}
          className="flex h-12 flex-1 items-center justify-center gap-1.5 rounded-xl border border-white/10 bg-white/[0.06] text-[12px] font-semibold text-white/75 transition-colors active:scale-[0.98] active:bg-white/10 disabled:text-white/25"
        >
          <Eraser className="h-4 w-4" strokeWidth={2.1} />
          Clear
        </button>
      </div>
    </div>
  );
}
```

### `src/components/measure/CalibrateDialog.jsx`

```jsx
import { useEffect, useState } from "react";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { UNIT_ORDER, UNITS } from "@/lib/measure";
import { cn } from "@/lib/utils";

export default function CalibrateDialog({
  open,
  onOpenChange,
  defaultLength,
  defaultUnit,
  pixelLength,
  onSubmit,
  onRedoPoints,
}) {
  const [value, setValue] = useState("85.6");
  const [unit, setUnit] = useState("mm");
  const [error, setError] = useState("");

  useEffect(() => {
    if (!open) return;
    setValue(String(defaultLength ?? 85.6));
    setUnit(defaultUnit ?? "mm");
    setError("");
  }, [open, defaultLength, defaultUnit]);

  const handleSubmit = (event) => {
    event.preventDefault();
    const parsed = Number(String(value).replace(",", "."));
    if (!Number.isFinite(parsed) || parsed <= 0) {
      setError("Enter a length greater than zero.");
      return;
    }
    onSubmit?.({ value: parsed, unit });
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-[360px] rounded-2xl border border-white/10 bg-[#15151f] p-5 text-white">
        <DialogHeader className="text-left">
          <DialogTitle className="text-[17px] font-semibold tracking-tight text-white">
            Set the real length
          </DialogTitle>
          <DialogDescription className="text-[12px] leading-relaxed text-white/45">
            Your two points are set. Enter the true length between them. A credit card's long edge is
            85.6 mm.
          </DialogDescription>
        </DialogHeader>

        <form onSubmit={handleSubmit} className="mt-1 space-y-3">
          <input
            value={value}
            onChange={(event) => {
              setValue(event.target.value);
              setError("");
            }}
            inputMode="decimal"
            autoComplete="off"
            aria-label="Real length of the reference object"
            className="h-14 w-full rounded-xl border border-white/10 bg-white/[0.04] px-4 font-mono text-2xl font-semibold text-white outline-none focus:border-[#4ade80]/60"
          />

          <div className="grid grid-cols-3 gap-1 rounded-xl border border-white/10 bg-white/[0.03] p-1">
            {UNIT_ORDER.map((id) => (
              <button
                key={id}
                type="button"
                onClick={() => setUnit(id)}
                aria-pressed={unit === id}
                className={cn(
                  "h-10 rounded-lg text-[13px] font-semibold transition-colors",
                  unit === id ? "bg-[#4ade80]/15 text-[#4ade80]" : "text-white/45"
                )}
              >
                {UNITS[id].label}
              </button>
            ))}
          </div>

          {pixelLength > 0 && (
            <p className="text-[11px] text-white/35">
              Your two points are {pixelLength} px apart on screen.
            </p>
          )}
          {error && <p className="text-[12px] text-red-400">{error}</p>}

          <div className="flex gap-2 pt-1">
            <button
              type="button"
              onClick={() => {
                onRedoPoints?.();
                onOpenChange(false);
              }}
              className="h-12 flex-1 rounded-xl border border-white/15 bg-white/[0.04] text-[13px] font-semibold text-white/70 transition-transform active:scale-[0.98]"
            >
              Redo points
            </button>
            <button
              type="submit"
              className="h-12 flex-[1.6] rounded-xl bg-[#4ade80] text-[14px] font-bold text-[#06210f] transition-transform active:scale-[0.98]"
            >
              Save scale
            </button>
          </div>
        </form>
      </DialogContent>
    </Dialog>
  );
}
```

### `src/components/measure/DistanceDialog.jsx`

```jsx
import { useEffect, useState } from "react";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { DEFAULT_DISTANCE_MM, MAX_DISTANCE_MM, MIN_DISTANCE_MM } from "@/lib/measure";

export default function DistanceDialog({ open, onOpenChange, defaultDistance, onSubmit }) {
  const [value, setValue] = useState(String(DEFAULT_DISTANCE_MM));
  const [error, setError] = useState("");

  useEffect(() => {
    if (!open) return;
    setValue(String(defaultDistance ?? DEFAULT_DISTANCE_MM));
    setError("");
  }, [open, defaultDistance]);

  const handleSubmit = (event) => {
    event.preventDefault();
    const parsed = Number(String(value).replace(",", "."));
    if (!Number.isFinite(parsed) || parsed < MIN_DISTANCE_MM || parsed > MAX_DISTANCE_MM) {
      setError(`Enter a distance between ${MIN_DISTANCE_MM} and ${MAX_DISTANCE_MM} mm.`);
      return;
    }
    onSubmit?.(parsed);
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-[360px] rounded-2xl border border-white/10 bg-[#15151f] p-5 text-white">
        <DialogHeader className="text-left">
          <DialogTitle className="text-[17px] font-semibold tracking-tight text-white">
            Calibrate by distance
          </DialogTitle>
          <DialogDescription className="text-[12px] leading-relaxed text-white/45">
            How far is the camera from the object? Hold the phone parallel to it, at 1x zoom. This is an
            estimate based on a typical phone camera. A known object is more accurate.
          </DialogDescription>
        </DialogHeader>

        <form onSubmit={handleSubmit} className="mt-1 space-y-3">
          <div className="relative">
            <input
              value={value}
              onChange={(event) => {
                setValue(event.target.value);
                setError("");
              }}
              inputMode="decimal"
              autoComplete="off"
              aria-label="Distance from the camera to the object in millimetres"
              className="h-14 w-full rounded-xl border border-white/10 bg-white/[0.04] pl-4 pr-14 font-mono text-2xl font-semibold text-white outline-none focus:border-[#4ade80]/60"
            />
            <span className="pointer-events-none absolute inset-y-0 right-4 flex items-center text-[13px] font-semibold text-white/45">
              mm
            </span>
          </div>

          {error && <p className="text-[12px] text-red-400">{error}</p>}

          <button
            type="submit"
            className="h-12 w-full rounded-xl bg-[#4ade80] text-[14px] font-bold text-[#06210f] transition-transform active:scale-[0.98]"
          >
            Save distance scale
          </button>
        </form>
      </DialogContent>
    </Dialog>
  );
}
```

### `src/components/measure/TopBar.jsx`

```jsx
import { Info } from "lucide-react";
import { cn } from "@/lib/utils";

export default function TopBar({ scaleLabel, calibrated, onAccuracy }) {
  return (
    <div className="pointer-events-none absolute inset-x-0 top-0 z-10 bg-gradient-to-b from-[#0f0f1a]/90 via-[#0f0f1a]/40 to-transparent px-4 pb-10 pt-[calc(env(safe-area-inset-top,0px)+14px)]">
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <h1 className="text-[15px] font-semibold tracking-tight text-white">Camera Measure</h1>
          <p className="mt-1 flex items-center gap-1.5 text-[11px] text-white/45">
            <span
              className={cn(
                "h-1.5 w-1.5 shrink-0 rounded-full",
                calibrated ? "bg-[#4ade80]" : "bg-amber-400"
              )}
            />
            <span className="truncate">{scaleLabel}</span>
          </p>
        </div>
        <button
          type="button"
          onClick={onAccuracy}
          className="pointer-events-auto flex h-9 shrink-0 items-center gap-1.5 rounded-full border border-white/10 bg-white/[0.06] px-3 text-[11px] font-medium text-white/70 backdrop-blur-sm transition-colors active:bg-white/10"
        >
          <Info className="h-3.5 w-3.5" strokeWidth={2} />
          Accuracy
        </button>
      </div>
    </div>
  );
}
```

