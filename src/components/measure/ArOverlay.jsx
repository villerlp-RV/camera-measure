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
