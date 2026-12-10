import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Printer settings (/admin/printing, ADM-03) on the MSW mocks. Runs on the counter-pc and phone projects. Fake data only. */
test.describe("printer settings", () => {
  test("owner sees the bill settings, printer profiles, counters and test print", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/printing/");
    await expect(page.getByRole("heading", { level: 1, name: "Printer settings" })).toBeVisible();
    await expect(page.getByTestId("settings-group-PRINTING")).toBeVisible();
    await expect(page.getByTestId("printer-profiles")).toBeVisible();
    await expect(page.getByTestId("counters")).toBeVisible();
    await expect(page.getByTestId("print-test")).toBeVisible();
  });
});
