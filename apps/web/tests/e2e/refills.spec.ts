import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** PTY-09 /crm/reminders?type=refill on the MSW mocks. */
test("lists refills due and cannot send without a connection", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/crm/reminders/?type=refill");
  const main = page.getByRole("main");
  await expect(main).toContainText("Lakshmi");
  await expect(main).toContainText("WhatsApp is not connected");
  await expect(main.getByRole("button", { name: "Send reminders now" })).toBeDisabled();
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
