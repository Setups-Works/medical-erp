import { mkdirSync, mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { describe, expect, it } from "vitest";
import { contentType, resolveStaticFile } from "../src/main/staticPath";

const root = mkdtempSync(join(tmpdir(), "meno-web-"));
mkdirSync(join(root, "masters", "salts"), { recursive: true });
writeFileSync(join(root, "index.html"), "root");
writeFileSync(join(root, "404.html"), "nf");
writeFileSync(join(root, "masters", "salts", "index.html"), "salts");
writeFileSync(join(root, "login.html"), "login");

describe("resolveStaticFile", () => {
  it("serves / and trailing-slash routes", () => {
    expect(resolveStaticFile(root, "/")?.file).toBe(join(root, "index.html"));
    expect(resolveStaticFile(root, "/masters/salts/")?.file).toBe(join(root, "masters", "salts", "index.html"));
    expect(resolveStaticFile(root, "/masters/salts")?.status).toBe(200);
  });
  it("falls back to <route>.html, then 404.html", () => {
    expect(resolveStaticFile(root, "/login")?.file).toBe(join(root, "login.html"));
    expect(resolveStaticFile(root, "/nope/")).toMatchObject({ status: 404 });
  });
  it("refuses path traversal", () => {
    expect(resolveStaticFile(root, "/../etc/passwd")).toBeNull();
    expect(resolveStaticFile(root, "/%2e%2e/%2e%2e/etc/passwd")).toBeNull();
  });
});

describe("contentType", () => {
  it("names what the web build holds, and leaves the rest to be downloaded", () => {
    expect(contentType("/a/index.html")).toBe("text/html; charset=utf-8");
    expect(contentType("/a/pdf.worker.mjs")).toBe("text/javascript; charset=utf-8");
    expect(contentType("/a/x.WOFF2")).toBe("font/woff2");
    expect(contentType("/a/eng.traineddata.gz")).toBe("application/octet-stream");
  });
});
