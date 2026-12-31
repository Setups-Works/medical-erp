import { existsSync, statSync } from "node:fs";
import { extname, join, normalize, sep } from "node:path";

/**
 * Maps a request path of the static export (`output: "export"`, `trailingSlash: true`) to a file under `root`.
 * Deep links and refresh work because every route is its own `<route>/index.html`; unknown routes get Next's
 * `404.html` (which the SPA router can still take over). Returns null when the path escapes `root`.
 */
export function resolveStaticFile(root: string, urlPath: string): { file: string; status: number } | null {
  let decoded: string;
  try {
    decoded = decodeURIComponent(urlPath);
  } catch {
    return null;
  }
  if (decoded.includes("\0")) return null;
  const rootN = normalize(root);
  const target = normalize(join(rootN, decoded));
  if (target !== rootN && !target.startsWith(rootN + sep)) return null;
  const isFile = (p: string) => existsSync(p) && statSync(p).isFile();
  for (const candidate of [target, join(target, "index.html"), `${target}.html`]) {
    if (isFile(candidate)) return { file: candidate, status: 200 };
  }
  const notFound = join(rootN, "404.html");
  return isFile(notFound) ? { file: notFound, status: 404 } : null;
}

const TYPES: Record<string, string> = {
  ".html": "text/html; charset=utf-8",
  ".js": "text/javascript; charset=utf-8",
  ".mjs": "text/javascript; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".json": "application/json",
  ".webmanifest": "application/manifest+json",
  ".txt": "text/plain; charset=utf-8",
  ".xml": "application/xml",
  ".svg": "image/svg+xml",
  ".png": "image/png",
  ".jpg": "image/jpeg",
  ".webp": "image/webp",
  ".ico": "image/x-icon",
  ".woff2": "font/woff2",
  ".woff": "font/woff",
  ".wasm": "application/wasm",
  ".pdf": "application/pdf",
};

/** `nosniff` is on, so the type must be right; anything unknown is only ever downloaded. */
export const contentType = (file: string): string => TYPES[extname(file).toLowerCase()] ?? "application/octet-stream";
