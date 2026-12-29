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