import { useEffect, useRef, useState } from "react";
import { Camera } from "lucide-react";
import { getFrameLayout } from "@/lib/measure";
import { cn } from "@/lib/utils";

const ACCENTS = { calibrate: "#fbbf24", measure: "#4ade80" };
const DRAG_THRESHOLD_PX = 12;

function roundedRect(ctx, x, y, width, height, radius) {
  const r = Math.min(radius, width / 2, height / 2);
  ctx.beginPath();
  ctx.moveTo(x + r, y);
  ctx.lineTo(x + width - r, y);
  ctx.quadraticCurveTo(x + width, y, x + width, y + r);
  ctx.lineTo(x + width, y + height - r);
  ctx.quadraticCurveTo(x + width, y + height, x + width - r, y + height);
  ctx.lineTo(x + r, y + height);
  ctx.quadraticCurveTo(x, y + height, x, y + height - r);
  ctx.lineTo(x, y + r);
  ctx.quadraticCurveTo(x, y, x + r, y);
  ctx.closePath();
}

function drawPoint(ctx, x, y, { index, filled, color, locked, mode, stageWidth }) {
  ctx.save();

  if (locked && mode === "calibrate") {
    // Calibrating: a gold double ring and a badge show that point 1 is fixed.
    ctx.beginPath();
    ctx.arc(x, y, 28, 0, Math.PI * 2);
    ctx.strokeStyle = "rgba(251,191,36,0.45)";
    ctx.lineWidth = 2.5;
    ctx.setLineDash([5, 5]);
    ctx.stroke();
    ctx.setLineDash([]);

    ctx.beginPath();
    ctx.arc(x, y, 18, 0, Math.PI * 2);
    ctx.strokeStyle = color;
    ctx.lineWidth = 2;
    ctx.stroke();

    // Beside the index chip, on whichever side has room.
    const badgeX = x + 48 > stageWidth - 4 ? x - 48 : x + 12;
    roundedRect(ctx, badgeX, y - 32, 36, 16, 8);
    ctx.fillStyle = color;
    ctx.fill();
    ctx.fillStyle = "#0f0f1a";
    ctx.font = "700 9px ui-sans-serif, system-ui, sans-serif";
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.fillText("LOCK", badgeX + 18, y - 23.5);
  } else if (locked) {
    // Measuring: a quieter dashed halo.
    ctx.beginPath();
    ctx.arc(x, y, 21, 0, Math.PI * 2);
    ctx.strokeStyle = "rgba(255,255,255,0.32)";
    ctx.lineWidth = 1.5;
    ctx.setLineDash([4, 6]);
    ctx.stroke();
    ctx.setLineDash([]);
  }

  ctx.beginPath();
  ctx.arc(x, y, 10, 0, Math.PI * 2);
  ctx.fillStyle = filled ? color : "rgba(12,12,22,0.7)";
  ctx.fill();
  ctx.lineWidth = 2.5;
  ctx.strokeStyle = filled ? color : "#ffffff";
  ctx.stroke();

  // Index chip
  roundedRect(ctx, x - 8, y - 32, 16, 16, 8);
  ctx.fillStyle = index === 0 ? color : "rgba(255,255,255,0.18)";
  ctx.fill();
  ctx.fillStyle = index === 0 ? "#0f0f1a" : "#ffffff";
  ctx.font = "600 10px ui-sans-serif, system-ui, sans-serif";
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  ctx.fillText(String(index + 1), x, y - 23.5);

  ctx.restore();
}

export default function CameraStage({
  videoRef,
  frameSize,
  isLive,
  isStarting,
  points,
  placedCount,
  mode,
  lineLabel,
  onPlacePoint,
  onPreviewChange,
  onSizeChange,
}) {
  const hostRef = useRef(null);
  const canvasRef = useRef(null);
  const dragRef = useRef(null);
  const [size, setSize] = useState({ width: 0, height: 0 });

  useEffect(() => {
    const host = hostRef.current;
    if (!host) return;
    const update = () => {
      const rect = host.getBoundingClientRect();
      setSize((prev) =>
        Math.abs(prev.width - rect.width) < 0.5 && Math.abs(prev.height - rect.height) < 0.5
          ? prev
          : { width: rect.width, height: rect.height }
      );
    };
    update();
    const observer = new ResizeObserver(update);
    observer.observe(host);
    return () => observer.disconnect();
  }, []);

  useEffect(() => {
    onSizeChange?.(size);
  }, [size, onSizeChange]);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas || !size.width || !size.height) return;
    const ctx = canvas.getContext("2d");
    if (!ctx) return;

    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    canvas.width = Math.round(size.width * dpr);
    canvas.height = Math.round(size.height * dpr);
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, size.width, size.height);

    const w = size.width;
    const h = size.height;
    const accent = ACCENTS[mode] || ACCENTS.measure;

    // Faint thirds grid for aiming
    ctx.save();
    ctx.strokeStyle = "rgba(255,255,255,0.05)";
    ctx.lineWidth = 1;
    for (let i = 1; i <= 2; i += 1) {
      ctx.beginPath();
      ctx.moveTo((w * i) / 3, 0);
      ctx.lineTo((w * i) / 3, h);
      ctx.stroke();
      ctx.beginPath();
      ctx.moveTo(0, (h * i) / 3);
      ctx.lineTo(w, (h * i) / 3);
      ctx.stroke();
    }
    ctx.restore();

    const layout = getFrameLayout(size, frameSize);
    const px = layout
      ? points.map((p) => ({
          x: layout.left + p.x * layout.width,
          y: layout.top + p.y * layout.height,
        }))
      : [];

    if (px.length === 2) {
      ctx.save();
      ctx.strokeStyle = accent;
      ctx.lineWidth = 2.5;
      ctx.lineCap = "round";
      ctx.shadowColor = accent;
      ctx.shadowBlur = 14;
      if (mode === "calibrate") ctx.setLineDash([12, 8]);
      ctx.beginPath();
      ctx.moveTo(px[0].x, px[0].y);
      ctx.lineTo(px[1].x, px[1].y);
      ctx.stroke();
      ctx.restore();
    }

    px.forEach((p, index) => {
      drawPoint(ctx, p.x, p.y, {
        index,
        filled: index === 0,
        color: accent,
        locked: index === 0 && px.length === 2,
        mode,
        stageWidth: w,
      });
    });

    if (px.length === 2 && lineLabel) {
      const midX = (px[0].x + px[1].x) / 2;
      const midY = (px[0].y + px[1].y) / 2;
      ctx.save();
      ctx.font = "600 14px ui-sans-serif, system-ui, sans-serif";
      const pillW = ctx.measureText(lineLabel).width + 24;
      const pillH = 28;
      const pillX = Math.min(Math.max(midX - pillW / 2, 6), Math.max(w - pillW - 6, 6));
      const pillY = Math.min(Math.max(midY - pillH - 22, 6), Math.max(h - pillH - 6, 6));
      roundedRect(ctx, pillX, pillY, pillW, pillH, 14);
      ctx.fillStyle = "rgba(12,12,22,0.85)";
      ctx.fill();
      ctx.strokeStyle = "rgba(255,255,255,0.14)";
      ctx.lineWidth = 1;
      ctx.stroke();
      ctx.fillStyle = accent;
      ctx.textAlign = "center";
      ctx.textBaseline = "middle";
      ctx.fillText(lineLabel, pillX + pillW / 2, pillY + pillH / 2 + 0.5);
      ctx.restore();
    }
  }, [points, mode, lineLabel, size, frameSize]);

  // Pointer position as a camera-frame point, kept inside the visible stage.
  const toFramePoint = (event) => {
    const rect = hostRef.current?.getBoundingClientRect();
    const layout = rect && getFrameLayout(rect, frameSize);
    if (!layout) return null;
    const x = Math.min(Math.max(event.clientX - rect.left, 0), rect.width);
    const y = Math.min(Math.max(event.clientY - rect.top, 0), rect.height);
    return { x: (x - layout.left) / layout.width, y: (y - layout.top) / layout.height };
  };

  const handlePointerDown = (event) => {
    if (!isLive || dragRef.current || event.button !== 0) return;
    const point = toFramePoint(event);
    if (!point) return;
    event.currentTarget.setPointerCapture(event.pointerId);
    const startsLine = placedCount === 0;
    dragRef.current = {
      pointerId: event.pointerId,
      startX: event.clientX,
      startY: event.clientY,
      // The press that places point 1 only becomes a line once the finger moves.
      drawing: !startsLine,
    };
    if (startsLine) onPlacePoint?.(point);
    else onPreviewChange?.(point);
  };

  const handlePointerMove = (event) => {
    if (!isLive) return;
    const drag = dragRef.current;
    if (drag) {
      if (drag.pointerId !== event.pointerId) return;
      if (!drag.drawing) {
        const moved = Math.hypot(event.clientX - drag.startX, event.clientY - drag.startY);
        if (moved < DRAG_THRESHOLD_PX) return;
        drag.drawing = true;
      }
    } else if (event.pointerType !== "mouse" || placedCount !== 1) {
      return; // Only a mouse can hover, and only while point 2 is still to be placed.
    }
    onPreviewChange?.(toFramePoint(event));
  };

  const handlePointerUp = (event) => {
    const drag = dragRef.current;
    if (drag?.pointerId !== event.pointerId) return;
    dragRef.current = null;
    const point = isLive && drag.drawing ? toFramePoint(event) : null;
    if (point) onPlacePoint?.(point);
    else onPreviewChange?.(null);
  };

  const handlePointerCancel = (event) => {
    if (dragRef.current?.pointerId !== event.pointerId) return;
    dragRef.current = null;
    onPreviewChange?.(null);
  };

  const handlePointerLeave = () => {
    if (!dragRef.current) onPreviewChange?.(null);
  };

  return (
    <div
      ref={hostRef}
      onPointerDown={handlePointerDown}
      onPointerMove={handlePointerMove}
      onPointerUp={handlePointerUp}
      onPointerCancel={handlePointerCancel}
      onPointerLeave={handlePointerLeave}
      style={{ touchAction: "none" }}
      className={cn(
        "absolute inset-0 select-none overflow-hidden bg-[#0b0b14]",
        isLive ? "cursor-crosshair" : "cursor-default"
      )}
    >
      <video
        ref={videoRef}
        autoPlay
        playsInline
        muted
        className={cn(
          "absolute inset-0 h-full w-full object-cover transition-opacity duration-500",
          isLive ? "opacity-100" : "opacity-0"
        )}
      />

      <div className="pointer-events-none absolute inset-0 bg-[radial-gradient(circle_at_50%_45%,transparent_35%,rgba(6,6,12,0.55)_100%)]" />

      <canvas ref={canvasRef} className="pointer-events-none absolute inset-0 h-full w-full" />

      {!isLive && (
        <div className="absolute inset-0 flex flex-col items-center justify-center gap-3 px-10 text-center">
          <div className="flex h-16 w-16 items-center justify-center rounded-2xl border border-white/10 bg-white/[0.04]">
            <Camera className="h-7 w-7 text-[#4ade80]" strokeWidth={1.6} />
          </div>
          <p className="text-[15px] font-semibold text-white/75">
            {isStarting ? "Starting camera…" : "Camera is off"}
          </p>
          <p className="max-w-[260px] text-[12px] leading-relaxed text-white/40">
            {isStarting
              ? "Allow camera access when your browser asks."
              : "Tap Start camera below and allow access. Your video never leaves this device."}
          </p>
        </div>
      )}

      {isLive && points.length === 0 && (
        <div className="pointer-events-none absolute inset-0 flex items-center justify-center">
          <div className="flex h-24 w-24 items-center justify-center rounded-full border border-dashed border-white/25">
            <div className="h-2 w-2 rounded-full bg-[#4ade80]" />
          </div>
        </div>
      )}
    </div>
  );
}