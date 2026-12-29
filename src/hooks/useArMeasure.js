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
