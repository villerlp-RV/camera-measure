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