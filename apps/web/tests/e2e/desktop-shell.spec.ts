import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** What the web app does differently inside the desktop app, with a stand-in for its bridge. The real window: `pnpm --filter desktop smoke`. */
test.describe("inside the desktop app", () => {
  test.beforeEach(async ({ page }) => {
    await page.addInitScript(() => {
      let web: string | null = null;
      const off = { drawer: { kind: "off" }, display: { kind: "off" } };
      (window as unknown as { meno: unknown }).meno = {
        app: {
          isDesktop: true,
          platform: "win32",
          addresses: () => ({ web, api: "https://api.example.test" }),
          setWebAddress: async (url: string) => {
            if (url && !url.startsWith("https://")) return null;
            web = url || null;
            return { web, api: "https://api.example.test" };
          },
        },
        hardware: { get: async () => off, set: async (c: unknown) => c, openDrawer: async () => ({ ok: true }), display: async () => ({ ok: true }), printLabels: async () => ({ ok: true }), labelLanguages: ["escpos", "tspl", "zpl"] },
      };
    });
  });

  test("the web address is set under Devices, and a wrong one is refused", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/onboarding/devices/");
    const box = page.getByTestId("web-address");
    await expect(box).toContainText("bills print without their QR");
    await page.getByTestId("web-address-input").fill("shop");
    await page.getByTestId("web-address-save").click();
    await expect(box).toContainText("Enter a full address");
    await page.getByTestId("web-address-input").fill("https://shop.example.test");
    await page.getByTestId("web-address-save").click();
    await expect(box).toContainText("Used in the QR on bills");
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  });

  test("a label printer's language and gap are chosen under Devices", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/onboarding/devices/");
    await page.getByTestId("label-kind").click();
    await page.getByRole("option", { name: "The network" }).click();
    await page.getByTestId("label-host").fill("192.168.1.60");
    await expect(page.getByTestId("label-gap")).toHaveCount(0);
    await page.getByTestId("label-language").click();
    await page.getByRole("option", { name: "TSPL (TSC and similar)" }).click();
    await page.getByTestId("label-gap").fill("40");
    await page.getByTestId("label-gap").blur();
    await expect(page.getByTestId("label-gap")).toHaveValue("2");
    await page.getByTestId("label-gap").fill("3");
    await page.getByTestId("hardware-save").click();
    await expect(page.getByText("Saved on this computer.")).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  });

  test("single sign-on starts from a pasted link, is remembered and can be changed", async ({ page }) => {
    await page.goto("/login/");
    await page.getByTestId("desktop-sso").click();
    await page.getByTestId("desktop-sso-link").fill("not a link");
    await page.getByTestId("desktop-sso-link").press("Enter");
    await expect(page.getByText("Paste the sign-in link your business owner gave you.")).toBeVisible();
    await page.getByTestId("desktop-sso-link").fill("https://shop.example.test/login/?sso=shop_1");
    await page.getByTestId("desktop-sso-link").press("Enter");
    await expect(page.getByTestId("sso-start")).toHaveAttribute("href", /\/api\/v1\/auth\/sso\/shop_1\/start$/);
    await page.goto("/login/");
    await expect(page.getByTestId("sso-start")).toBeVisible();
    await expect(page.getByTestId("desktop-sso")).toHaveText("Use another sign-in link");
  });
});
