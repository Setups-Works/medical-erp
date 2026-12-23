import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** The cash drawer and pole display (POS-13) with a stand-in for the desktop app's bridge; a browser alone can't reach them. */
test.describe("counter hardware", () => {
  test("saves where the drawer is and opens it", async ({ page }) => {
    await page.addInitScript(() => {
      const w = window as unknown as { meno: unknown; sent: string[] };
      w.sent = [];
      let kept: unknown = { drawer: { kind: "off" }, display: { kind: "off" } };
      w.meno = {
        hardware: {
          get: async () => kept,
          set: async (c: unknown) => (kept = c),
          openDrawer: async () => (w.sent.push("open"), { ok: true }),
          display: async () => ({ ok: true }),
        },
      };
    });
    await signUpThroughForm(page);
    await page.goto("/onboarding/devices/");
    await expect(page.getByTestId("counter-hardware")).toBeVisible();
    await page.getByTestId("hardware-save").click();
    await page.getByTestId("drawer-open").click();
    await expect.poll(() => page.evaluate(() => (window as unknown as { sent: string[] }).sent)).toEqual(["open"]);
  });

  test("a browser says the drawer needs the desktop app", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/onboarding/devices/");
    await expect(page.getByText("Needs the desktop app.")).toBeVisible();
  });
});
