import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Distributor pricing (/wholesale/pricing, PRC-02 / PRC-03 / PRC-11) on the MSW mocks: margin rules, company discounts and the rate check. Fake data only. */
test.describe("distributor pricing", () => {
  test("opens with the three sections and refuses a bad percent before sending", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/pricing/");
    await expect(page.getByRole("heading", { level: 1, name: "Distributor pricing" })).toBeVisible();
    await expect(page.getByTestId("dp-lists-link")).toBeVisible();
    await expect(page.getByText("No margin rules yet.")).toBeVisible();
    await page.getByTestId("rule-new").click();
    await page.getByTestId("rule-save").click();
    await expect(page.getByTestId("rule-form")).toContainText("Choose the price list.");
    await expect(page.getByTestId("rule-form")).toContainText("Enter a percent with up to 4 decimals.");
    await page.keyboard.press("Escape");
    await page.getByTestId("dp-tab-discounts").click();
    await expect(page.getByText("No company discounts yet.")).toBeVisible();
    await page.getByTestId("disc-new").click();
    await page.getByTestId("disc-save").click();
    await expect(page.getByTestId("disc-form")).toContainText("Choose the manufacturer.");
    await page.keyboard.press("Escape");
    await page.getByTestId("dp-tab-check").click();
    await expect(page.getByTestId("check-tab")).toBeVisible();
  });
});
