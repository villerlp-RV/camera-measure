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