/** @jsxImportSource react */
// Printed papers stay in English (PLT-18, ADR-0025).
import type { CSSProperties } from "react";
import { qrModules } from "../labelRaster";

/** Empty modules around the code, as the QR standard asks. */
const QUIET = 4;

/** A QR of the code itself as inline SVG, so it prints sharp from a bare document. */
export function QrSvg({ code, style }: { code: string; style?: CSSProperties }) {
  const modules = qrModules(code);
  const size = modules.length + 2 * QUIET;
  const path = modules.flatMap((row, y) => row.flatMap((dark, x) => (dark ? [`M${x + QUIET} ${y + QUIET}h1v1h-1z`] : []))).join("");
  return (
    <svg role="img" aria-label={`QR code ${code}`} viewBox={`0 0 ${size} ${size}`} shapeRendering="crispEdges" style={style} data-symbol="QR">
      <path d={path} fill="currentColor" />
    </svg>
  );
}
