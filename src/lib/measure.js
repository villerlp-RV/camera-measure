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