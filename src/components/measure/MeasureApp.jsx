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