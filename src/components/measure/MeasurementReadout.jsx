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