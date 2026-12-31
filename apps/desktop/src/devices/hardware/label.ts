/**
 * Labels on a thermal printer: the web app draws one label in the printer's own dots and this sends it as a picture, in
 * the language the printer speaks, so what prints is what the preview showed, whatever fonts the printer has.
 */

const GS = 0x1d;
const ESC = 0x1b;
/** 104 mm at 12 dots per mm: the widest common label head. */
const MAX_WIDTH = 1248;
const MAX_HEIGHT = 2400;
export const MAX_LABELS = 1000;
/** Rows per raster command: small printers have little memory for one image. */
const BAND = 128;

export type LabelJob = { width: number; height: number; bits: Buffer; count: number };

/** The page is not trusted: the size, the number of bytes and the count are checked before anything reaches the printer. */
export function parseLabelJob(raw: unknown): LabelJob | null {
  const j = raw && typeof raw === "object" ? (raw as Record<string, unknown>) : {};
  const within = (v: unknown, max: number): v is number => typeof v === "number" && Number.isInteger(v) && v >= 1 && v <= max;
  if (!within(j.width, MAX_WIDTH) || !within(j.height, MAX_HEIGHT) || !within(j.count, MAX_LABELS)) return null;
  if (!(j.bits instanceof Uint8Array) || j.bits.length !== Math.ceil(j.width / 8) * j.height) return null;
  return { width: j.width, height: j.height, bits: Buffer.from(j.bits), count: j.count };
}

export const LABEL_LANGUAGES = ["escpos", "tspl", "zpl"] as const;
export type LabelLanguage = (typeof LABEL_LANGUAGES)[number];
export type LabelPaper = { language: LabelLanguage; paper: "gap" | "roll"; cut: boolean; dotsPerMm: 8 | 12; gapMm: number };

/**
 * `gap`: die-cut labels, `GS FF` feeds to the start of the next one (the printer must be set to label paper).
 * `roll`: plain paper, a few lines are fed and, when asked, each label is cut.
 */
function escpos(job: LabelJob, { paper, cut }: LabelPaper): Buffer {
  const row = Math.ceil(job.width / 8);
  const one: Buffer[] = [];
  for (let y = 0; y < job.height; y += BAND) {
    const rows = Math.min(BAND, job.height - y);
    one.push(Buffer.from([GS, 0x76, 0x30, 0, row & 0xff, row >> 8, rows & 0xff, rows >> 8]), job.bits.subarray(y * row, (y + rows) * row));
  }
  if (paper === "gap") one.push(Buffer.from([GS, 0x0c]));
  // GS V 66 n: feed to the cutter, then a partial cut.
  else one.push(Buffer.from(cut ? [GS, 0x56, 66, 0] : [ESC, 0x64, 3]));
  const label = Buffer.concat(one);
  return Buffer.concat([Buffer.from([ESC, 0x40]), ...Array.from({ length: job.count }, () => label)]);
}

/**
 * TSPL (TSC and most low-cost label printers; "TSPL/TSPL2 Programming" 3.0). The label's size and gap are sent every time,
 * so the printer needs no setting up; it repeats the label itself. In a TSPL bitmap a 0 bit is the black dot.
 */
function tspl(job: LabelJob, { paper, cut, dotsPerMm, gapMm }: LabelPaper): Buffer {
  const mm = (dots: number) => (dots / dotsPerMm).toFixed(1);
  // The cutter setting outlives a power cut in the printer, so it is only touched for a roll.
  const head = [`SIZE ${mm(job.width)} mm,${mm(job.height)} mm`, paper === "gap" ? `GAP ${gapMm} mm,0 mm` : "GAP 0 mm,0 mm", ...(paper === "roll" ? [`SET CUTTER ${cut ? 1 : "OFF"}`] : []), "CLS", `BITMAP 0,0,${Math.ceil(job.width / 8)},${job.height},0,`];
  return Buffer.concat([Buffer.from(head.join("\r\n"), "latin1"), job.bits.map((b) => ~b & 0xff), Buffer.from(`\r\nPRINT 1,${job.count}\r\n`, "latin1")]);
}

/** Zebra's cap on the bytes of one graphic field. */
const ZPL_FIELD = 99_999;

/** ZPL II (Zebra and compatible). Hex text, so no byte can be taken for a command; a big label is several fields. */
function zpl(job: LabelJob, { paper, cut }: LabelPaper): Buffer {
  const row = Math.ceil(job.width / 8);
  const band = Math.floor(ZPL_FIELD / row);
  const out = ["^XA", paper === "gap" ? "^MNY" : `^MNN^MM${cut ? "C" : "T"}`, `^PW${job.width}^LL${job.height}^LH0,0`];
  for (let y = 0; y < job.height; y += band) {
    const rows = Math.min(band, job.height - y);
    out.push(`^FO0,${y}^GFA,${rows * row},${rows * row},${row},${Buffer.from(job.bits.subarray(y * row, (y + rows) * row)).toString("hex").toUpperCase()}^FS`);
  }
  out.push(`^PQ${job.count}^XZ`);
  return Buffer.from(`${out.join("\n")}\n`, "latin1");
}

const WRITERS: Record<LabelLanguage, (job: LabelJob, setup: LabelPaper) => Buffer> = { escpos, tspl, zpl };

export const labelBytes = (job: LabelJob, setup: LabelPaper): Buffer => WRITERS[setup.language](job, setup);
