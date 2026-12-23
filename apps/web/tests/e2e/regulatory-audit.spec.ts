import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** CMP-11 /compliance/audit on the MSW mocks. */
test("shows activity and downloads the pack", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/compliance/audit/");
  await expect(page.getByRole("main")).toContainText("Changed a drug licence");
  const download = page.waitForEvent("download");
  await page.getByRole("button", { name: "Download inspection pack" }).click();
  expect((await download).suggestedFilename()).toContain("inspection-pack");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
