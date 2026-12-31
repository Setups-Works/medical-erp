import { afterEach, describe, expect, it, vi } from "vitest";
import { publicApiOrigin, publicWebOrigin } from "@/lib/publicAddress";
import { ssoKeyFrom } from "@/features/auth/utils";

const page = (meno?: unknown) => vi.stubGlobal("window", { location: { origin: meno ? "meno://app" : "https://shop.example.test" }, meno });
afterEach(() => vi.unstubAllGlobals());

describe("addresses that leave this computer", () => {
  it("is the page's own address in a browser", () => {
    page();
    expect(publicWebOrigin()).toBe("https://shop.example.test");
    expect(publicApiOrigin()).toBe("https://shop.example.test");
  });
  it("is what the desktop app was told, never meno://app", () => {
    page({ app: { isDesktop: true, addresses: () => ({ web: "https://shop.example.test", api: "https://api.example.test" }) } });
    expect(publicWebOrigin()).toBe("https://shop.example.test");
    expect(publicApiOrigin()).toBe("https://api.example.test");
  });
  it("is nothing when the desktop app is older or hasn't been told", () => {
    page({ app: { isDesktop: true } });
    expect(publicWebOrigin()).toBeNull();
    expect(publicApiOrigin()).toBe("");
    page({ app: { isDesktop: true, addresses: () => ({ web: null, api: "https://api.example.test" }) } });
    expect(publicWebOrigin()).toBeNull();
  });
});

describe("the business's sign-on link", () => {
  it("takes the key or the whole link", () => {
    expect(ssoKeyFrom(" shop_1 ")).toBe("shop_1");
    expect(ssoKeyFrom("https://shop.example.test/login/?sso=shop_1&x=2")).toBe("shop_1");
  });
  it("refuses anything else", () => {
    for (const t of ["", "https://shop.example.test/login/", "a b", "https://x.test/?sso=%22%3E", "x".repeat(33)]) expect(ssoKeyFrom(t)).toBeUndefined();
  });
});
