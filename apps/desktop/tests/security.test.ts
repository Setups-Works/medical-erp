import { describe, expect, it, vi } from "vitest";

vi.mock("electron", () => ({ BrowserWindow: class {}, session: {} }));
const { allowsPermission, CSP, openingOf } = await import("../src/main/security");
const { signInKey, signInResult } = await import("../src/main/signIn");

describe("what the app's window may do", () => {
  it("allows the clipboard, notices and the camera for the app's own pages only", () => {
    expect(allowsPermission("clipboard-sanitized-write", true)).toBe(true);
    expect(allowsPermission("notifications", true)).toBe(true);
    expect(allowsPermission("media", true, ["video"])).toBe(true);
    expect(allowsPermission("media", false, ["video"])).toBe(false);
    expect(allowsPermission("notifications", false)).toBe(false);
  });
  it("refuses the microphone, the position and everything else", () => {
    expect(allowsPermission("media", true, ["audio"])).toBe(false);
    expect(allowsPermission("media", true, ["video", "audio"])).toBe(false);
    expect(allowsPermission("media", true, [])).toBe(false);
    expect(allowsPermission("media", true)).toBe(false);
    for (const p of ["geolocation", "clipboard-read", "serial", "usb", "midi", "openExternal", "fullscreen"]) expect(allowsPermission(p, true)).toBe(false);
  });
  it("runs text recognition without allowing eval", () => {
    expect(CSP).toContain("'wasm-unsafe-eval'");
    expect(CSP).not.toContain("'unsafe-eval'");
    expect(CSP).toContain("connect-src 'self'");
  });
  it("opens its own pages in a window, web links in the browser and nothing else", () => {
    const own = (u: string) => u.startsWith("meno://app/");
    expect(openingOf("meno://app/masters/items/new/", own)).toEqual({ kind: "window", url: "meno://app/masters/items/new/" });
    expect(openingOf("https://wa.me/?text=x", own)).toEqual({ kind: "browser", url: "https://wa.me/?text=x" });
    for (const u of ["file:///etc/passwd", "javascript:alert(1)", "meno://other/", "blob:meno://app/1"]) expect(openingOf(u, own)).toEqual({ kind: "none" });
  });
});

describe("single sign-on window (PLT-33)", () => {
  const api = "https://api.example.test";
  it("knows the start address and its key", () => {
    expect(signInKey("meno://app/api/v1/auth/sso/shop_1/start")).toBe("shop_1");
    expect(signInKey("meno://app/login/?sso=shop_1")).toBeNull();
    expect(signInKey("meno://app/api/v1/auth/sso/a%2Fb/start")).toBeNull();
    expect(signInKey("not an address")).toBeNull();
  });
  it("goes on only when the API itself has answered", () => {
    expect(signInResult(`${api}/api/v1/auth/sso/oidc/callback?code=x`, "https://web.example.test/dashboard/", api)).toBe("/dashboard/");
    expect(signInResult(`${api}/api/v1/auth/sso/saml/shop_1/acs`, "https://web.example.test/dashboard/", api)).toBe("/dashboard/");
    expect(signInResult(`${api}/api/v1/auth/sso/shop_1/start`, "https://login.example.test/authorize", api)).toBeNull();
    expect(signInResult("https://evil.example.test/api/v1/auth/sso/oidc/callback", "https://web.example.test/dashboard/", api)).toBeNull();
  });
  it("carries a refusal to the login page, and never an address from the answer", () => {
    expect(signInResult(`${api}/api/v1/auth/sso/oidc/callback`, "https://web.example.test/login/?sso=shop_1&ssoError=SSO_DOMAIN", api)).toBe("/login/?sso=shop_1&ssoError=SSO_DOMAIN");
    expect(signInResult(`${api}/api/v1/auth/sso/oidc/callback`, "https://web.example.test/login/?sso=%22%3E&ssoError=", api)).toBe("/login/?ssoError=UNKNOWN");
  });
});
