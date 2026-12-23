import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** WhatsApp usage (/admin/integrations/whatsapp/usage, NTF-08) on the MSW mocks: totals by category and branch, the cap, a template and its status, a rate. Fake data only. */
test.describe("whatsapp usage", () => {
  test("shows usage, sets the cap, adds a template and a rate", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/integrations/whatsapp/usage/");
    await expect(page.getByRole("heading", { level: 1, name: "WhatsApp usage" })).toBeVisible();
    await expect(page.getByTestId("wa-summary")).toContainText("Messages");
    await expect(page.getByTestId("wa-by-category")).toContainText("Marketing");
    await expect(page.getByTestId("wa-by-branch")).toContainText("No branch");
    await expect(page.getByTestId("wa-rates-missing")).toBeVisible();
    await page.getByTestId("wa-cap-messages").fill("10");
    await page.getByTestId("wa-cap-save").click();
    await expect(page.getByTestId("wa-cap")).toContainText("Within the cap.");

    await page.getByTestId("wa-tab-templates").click();
    await page.getByTestId("wa-template-new").click();
    await page.getByTestId("wa-template-save").click();
    await expect(page.getByTestId("wa-template-form")).toContainText("lower-case");
    await page.getByTestId("wa-template-name").fill("invoice_ready");
    await page.getByTestId("wa-template-save").click();
    await expect(page.getByTestId("wa-template-list")).toContainText("invoice_ready");

    await page.getByTestId("wa-tab-rates").click();
    await page.getByTestId("wa-rate-value").fill("0.1150");
    await page.getByTestId("wa-rate-save").click();
    await expect(page.getByTestId("wa-rate-table")).toContainText("0.1150");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
