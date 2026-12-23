import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /reports/{gst,cash-flow,commissions,retention} on the MSW mocks. */
for (const kind of ["gst", "cash-flow", "commissions", "retention"]) {
  test(`${kind} shows its table and downloads CSV`, async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(`/reports/${kind}/`);
    await expect(page.getByTestId("report-totals")).toContainText("100.00");
    await expect(page.getByText(`${kind} row`).first()).toBeVisible();
    const download = page.waitForEvent("download");
    await page.getByRole("button", { name: "Download CSV" }).click();
    expect((await download).suggestedFilename()).toBe(`${kind}.csv`);
    await page.setViewportSize({ width: 375, height: 812 });
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
}
