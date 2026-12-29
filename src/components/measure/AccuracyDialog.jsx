import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";

const TIPS = [
  "Hold the object and your reference flat-on, roughly parallel to the camera.",
  "Keep the object at the same distance from the lens as the reference you calibrated with.",
  "Recalibrate whenever you change distance, angle or zoom.",
  "A credit card's long edge (85.6 mm) makes a precise, pocket-sized reference.",
];

export default function AccuracyDialog({ open, onOpenChange }) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-[360px] rounded-2xl border border-white/10 bg-[#15151f] p-5 text-white">
        <DialogHeader className="text-left">
          <DialogTitle className="text-[17px] font-semibold tracking-tight text-white">
            Getting an accurate measure
          </DialogTitle>
          <DialogDescription className="text-[12px] leading-relaxed text-white/45">
            Results are approximate — expect a few percent of error, and more at longer distances.
          </DialogDescription>
        </DialogHeader>

        <ul className="mt-1 space-y-2.5">
          {TIPS.map((tip) => (
            <li key={tip} className="flex gap-2.5 text-[12.5px] leading-relaxed text-white/65">
              <span className="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-[#4ade80]" />
              {tip}
            </li>
          ))}
        </ul>

        <button
          type="button"
          onClick={() => onOpenChange(false)}
          className="mt-1 h-11 w-full rounded-xl border border-white/10 bg-white/[0.06] text-[13px] font-semibold text-white/80 active:scale-[0.98]"
        >
          Got it
        </button>
      </DialogContent>
    </Dialog>
  );
}