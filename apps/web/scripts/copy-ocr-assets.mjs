/**
 * Puts the OCR engine's files where the browser can fetch them from our own server (PUR-16): the worker, the WASM core
 * and the English model. Nothing is fetched from a CDN at run time, so reading a bill never leaves the computer and
 * works offline. The files are copied from node_modules into public/ocr (git-ignored, about 25 MB) before dev and build.
 */
import { copyFileSync, existsSync, mkdirSync, readdirSync, realpathSync } from "node:fs";
import { createRequire } from "node:module";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const out = join(here, "..", "public", "ocr");
const require = createRequire(join(here, "..", "package.json"));
mkdirSync(out, { recursive: true });

const tesseractDir = dirname(require.resolve("tesseract.js/package.json"));
copyFileSync(join(tesseractDir, "dist", "worker.min.js"), join(out, "worker.min.js"));

// tesseract.js-core is a dependency of tesseract.js, so it sits beside it in the pnpm store.
const coreDir = dirname(require.resolve("tesseract.js-core/package.json", { paths: [realpathSync(tesseractDir)] }));
for (const f of readdirSync(coreDir)) {
  if (/-lstm\.wasm\.js$/.test(f)) copyFileSync(join(coreDir, f), join(out, f));
}

const dataDir = dirname(require.resolve("@tesseract.js-data/eng/package.json"));
const model = join(dataDir, "4.0.0_best_int", "eng.traineddata.gz");
if (!existsSync(model)) throw new Error("The English OCR model is missing from @tesseract.js-data/eng");
copyFileSync(model, join(out, "eng.traineddata.gz"));
console.log("OCR files copied to public/ocr");
