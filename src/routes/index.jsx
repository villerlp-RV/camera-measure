import { createFileRoute } from "@tanstack/react-router";
import MeasureApp from "@/components/measure/MeasureApp";

export const Route = createFileRoute("/")({
  head: () => ({
    meta: [
      { title: "Camera Measure — measure real lengths with your camera" },
      {
        name: "description",
        content:
          "Turn your phone's rear camera into a ruler. Calibrate once with a known object like a credit card, then measure real-world distances on screen.",
      },
    ],
  }),
  component: MeasureApp,
});