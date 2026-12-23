import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Patient history (/compliance/patients/detail?id=, CMP-08) on the MSW mocks: nothing until a purpose is chosen, minimum data once it is, closed without consent. Fake data only. */
test.describe("patient history", () => {
  test("needs a purpose, shows minimum data, and stays closed without consent", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/compliance/patients/detail/?id=00000000-0000-4000-8000-0000000000f1");
    await expect(page.getByRole("heading", { level: 1, name: /Patient history/ })).toBeVisible();
    await expect(page.getByTestId("patient-choose")).toBeVisible();
    await page.getByTestId("patient-purpose").click();
    await page.getByRole("option", { name: "Dispensing" }).click();
    await expect(page.getByTestId("patient-list")).toContainText("RX-1001");
    await expect(page.getByTestId("patient-medicines")).toContainText("Sample tablet");
    await expect(page.getByTestId("patient-list")).not.toContainText("Address");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);

    await page.goto("/compliance/patients/detail/?id=00000000-0000-4000-8000-0000000000f9");
    await page.getByTestId("patient-purpose").click();
    await page.getByRole("option", { name: "Dispensing" }).click();
    await expect(page.getByTestId("patient-no-consent")).toBeVisible();
  });
});
