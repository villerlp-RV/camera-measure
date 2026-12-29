import { useEffect } from "react";

// Registers the offline shell service worker in the published build only.
export default function PwaRegister() {
  useEffect(() => {
    if (!import.meta.env.PROD) return;
    if (typeof navigator === "undefined" || !("serviceWorker" in navigator)) return;
    const timer = window.setTimeout(() => {
      navigator.serviceWorker.register("/sw.js").catch(() => {});
    }, 1200);
    return () => window.clearTimeout(timer);
  }, []);

  return null;
}