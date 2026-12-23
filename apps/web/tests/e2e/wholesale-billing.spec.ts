import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Bulk billing (/wholesale/billing, WHS-03): the sales invoice form opened as a wholesale invoice. Fake data only. */
test.describe("bulk billing", () => {
  test("opens as a wholesale invoice form and rejects an incomplete submit", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/billing/");
    await expect(page.getByRole("heading", { level: 1, name: "Bulk billing" })).toBeVisible();
    await expect(page.getByText("Pharmacist on duty")).toBeVisible();
    await page.getByRole("button", { name: "Create and post" }).click();
    await expect(page.getByText("Choose a branch.")).toBeVisible();
  });
});
