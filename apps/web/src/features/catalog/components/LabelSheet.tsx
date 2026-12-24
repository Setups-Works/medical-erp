/** @jsxImportSource react */
// Printed papers stay in English (PLT-18, ADR-0025).
import type { CSSProperties } from "react";
import { BarcodeSvg, barcodeSymbol } from "@marunthagam/ui";
import type { LabelData } from "../labelUtils";

type Props = {
  label: LabelData;
  /** Field codes from the label options (NAME, PACK, BATCH, EXPIRY, MRP, BARCODE_TEXT). */
  fields: ReadonlySet<string>;
  widthMm: number;
  heightMm: number;
  count: number;
  /** 1 is the real size (printing); the preview draws it bigger. */
  scale?: number;
  /** "print": one label per page. "preview": side by side with a hairline around each. */
  layout: "print" | "preview";
};

/**
 * The labels, drawn with inline styles only so the same markup prints from a bare document (no app CSS, no Dark mode):
 * black on white, sized in millimetres. Used for the on-screen preview and for the print frame.
 */
export function LabelSheet({ label, fields, widthMm, heightMm, count, scale = 1, layout }: Props) {
  const pt = (n: number) => `${Math.round(n * scale * 100) / 100}pt`;
  const mm = (n: number) => `${Math.round(n * scale * 100) / 100}mm`;
  const showRow1 = (fields.has("PACK") && label.pack) || (fields.has("MRP") && label.mrp);
  const showRow2 = (fields.has("BATCH") && label.batchNo) || (fields.has("EXPIRY") && label.expiry);
  const drawable = barcodeSymbol(label.code) !== null;

  const frame: CSSProperties = {
    boxSizing: "border-box",
    width: mm(widthMm),
    height: mm(heightMm),
    padding: mm(0.8),
    display: "flex",
    flexDirection: "column",
    gap: mm(0.3),
    overflow: "hidden",
    background: "white",
    color: "black",
    lineHeight: 1.15,
    fontSize: pt(5.5),
    breakAfter: layout === "print" ? "page" : undefined,
    pageBreakAfter: layout === "print" ? "always" : undefined,
    flexShrink: 0,
    boxShadow: layout === "preview" ? "0 0 0 1px var(--line)" : undefined,
  };
  const row: CSSProperties = { display: "flex", justifyContent: "space-between", gap: mm(1), whiteSpace: "nowrap", overflow: "hidden" };

  return (
    <div style={layout === "preview" ? { display: "flex", flexWrap: "wrap", gap: "12px" } : undefined}>
      {Array.from({ length: count }, (_, i) => (
        <div key={i} style={frame} data-testid={layout === "preview" ? "label-preview-item" : undefined}>
          {fields.has("NAME") && label.name && (
            <div style={{ fontWeight: 700, fontSize: pt(6.5), display: "-webkit-box", WebkitLineClamp: 2, WebkitBoxOrient: "vertical", overflow: "hidden" }}>{label.name}</div>
          )}
          {showRow1 && (
            <div style={row}>
              <span style={{ overflow: "hidden", textOverflow: "ellipsis" }}>{fields.has("PACK") ? label.pack : ""}</span>
              <span style={{ fontWeight: 700 }}>{fields.has("MRP") && label.mrp ? `MRP ${label.mrp}` : ""}</span>
            </div>
          )}
          {showRow2 && (
            <div style={row}>
              <span style={{ overflow: "hidden", textOverflow: "ellipsis" }}>{fields.has("BATCH") && label.batchNo ? `Batch ${label.batchNo}` : ""}</span>
              <span>{fields.has("EXPIRY") && label.expiry ? `Exp ${label.expiry}` : ""}</span>
            </div>
          )}
          {drawable && (
            <div style={{ flex: "1 1 0", minHeight: mm(5), display: "flex" }}>
              <BarcodeSvg code={label.code} style={{ display: "block", width: "100%", height: "100%", color: "black" }} />
            </div>
          )}
          {fields.has("BARCODE_TEXT") && <div style={{ textAlign: "center", fontSize: pt(5.5), letterSpacing: "0.08em" }}>{label.code}</div>}
        </div>
      ))}
    </div>
  );
}
