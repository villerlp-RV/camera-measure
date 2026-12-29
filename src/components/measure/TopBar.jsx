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