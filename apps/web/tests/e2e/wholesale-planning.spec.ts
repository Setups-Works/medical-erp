import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** WHS-11, WHS-12, WHS-14 pages under /wholesale on the MSW mocks. */
test("routes, delivery planning and scheme claims", async ({ page }) => {
  await signUpThroughForm(page);
  const main = page.getByRole("main");
  for (const [path, text, button, error] of [
    ["/wholesale/routes/", "North beat", "Add route", "Enter the route name."],
    ["/wholesale/delivery-planning/", "City Medicals", "Plan trip", "Enter the vehicle number."],
    ["/wholesale/scheme-claims/", "Acme Labs", "Record claim", "The amount must be above zero."],
  ] as const) {
    await page.goto(path);
    await expect(main).toContainText(text);
    await page.getByRole("button", { name: button }).click();
    await expect(main).toContainText(error);
    await page.setViewportSize({ width: 375, height: 812 });
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
    await page.setViewportSize({ width: 1280, height: 800 });
  }
});
