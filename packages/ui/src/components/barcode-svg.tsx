import * as React from "react";
import { barcodeSymbol } from "../barcode";

/** Quiet zone each side, in modules (EAN-13 asks for 11 on the left; 10 is the Code 128 minimum). */
const QUIET = 10;

type Props = Omit<React.SVGAttributes<SVGSVGElement>, "children"> & {
  /** The code to draw: EAN-13 when it is a valid 13-digit code, otherwise Code 128. */
  code: string;
  /** Accessible name; defaults to "Barcode <code>". */
  title?: string;
};

/**
 * A barcode as inline SVG, one rectangle per run of bars, scaling to the width its parent gives (bars use
 * currentColor). Draws nothing when the code can't be a barcode; callers check {@link barcodeSymbol} first when
 * they need to tell the person.
 */
export function BarcodeSvg({ code, title, ...rest }: Props) {
  const symbol = barcodeSymbol(code);
  if (!symbol) return null;
  const width = symbol.modules.length + QUIET * 2;
  const bars: React.ReactNode[] = [];
  const re = /1+/g;
  let m: RegExpExecArray | null;
  while ((m = re.exec(symbol.modules)) !== null) {
    bars.push(<rect key={m.index} x={QUIET + m.index} y={0} width={m[0].length} height={50} />);
  }
  return (
    <svg viewBox={`0 0 ${width} 50`} preserveAspectRatio="none" role="img" aria-label={title ?? `Barcode ${code}`} fill="currentColor" shapeRendering="crispEdges" data-symbol={symbol.kind} {...rest}>
      {bars}
    </svg>
  );
}
