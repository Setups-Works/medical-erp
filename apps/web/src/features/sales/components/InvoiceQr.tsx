"use client";

import { useMemo } from "react";
import qrcode from "qrcode-generator";

/**
 * The invoice's verification QR as an SVG (POS-25), drawn on this device so it also prints offline. Black on white on
 * purpose, whatever the theme: a scanner needs the contrast, and the sheet is paper.
 */
export function InvoiceQr({ value, size = 96, label }: { value: string; size?: number; label: string }) {
  const svg = useMemo(() => {
    const qr = qrcode(0, "M");
    qr.addData(value);
    qr.make();
    return qr.createSvgTag({ cellSize: 4, margin: 2, scalable: true });
  }, [value]);
  return <span role="img" aria-label={label} className="inline-block" style={{ width: size, height: size, backgroundColor: "white" }} dangerouslySetInnerHTML={{ __html: svg }} data-testid="invoice-qr" />;
}
