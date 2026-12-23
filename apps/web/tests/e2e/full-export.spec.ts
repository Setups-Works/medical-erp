import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /admin/exports (PLT-17) on the MSW mocks. */
test("downloads all data as a ZIP", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/admin/exports/");
  const download = page.waitForEvent("download");
  await page.getByTestId("full-export").getByRole("button", { name: "Download ZIP" }).click();
  expect((await download).suggestedFilename()).toBe("meno-full-export.zip");
});
