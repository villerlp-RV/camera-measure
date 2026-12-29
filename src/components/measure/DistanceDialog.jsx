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
