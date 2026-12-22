import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /sales/labels (INV-21) on the MSW mocks: pick a bill, the dose rule, print one label. Synthetic data only. */
const ID = "00000000-0000-4000-8000-000000010001";

test("prints a dosage label from a bill and asks for the dose first", async ({ page }) => {
  await signUpThroughForm(page);
  await page.evaluate(() => sessionStorage.setItem("meno.mock.salesinvoices", "many"));
  await page.goto(`/sales/labels/?id=${ID}`);
  await page.evaluate(() => {
    (window as unknown as { __prints: number }).__prints = 0;
    window.print = () => {
      (window as unknown as { __prints: number }).__prints += 1;
    };
  });
  await expect(page.getByRole("heading", { level: 1, name: "Dosage labels" })).toBeVisible();
  const line = page.getByTestId("label-line").first();
  await line.getByRole("checkbox").first().check();
  await line.getByLabel("Patient name").fill("Test Patient");
  await page.getByTestId("label-print").click();
  await expect(line).toContainText("Enter the dose, or mark it for external use.");
  await line.getByLabel("Dose").fill("1 tablet");
  await line.getByLabel("Frequency").fill("twice a day");
  await page.getByTestId("label-print").click();
  const sheet = page.getByTestId("label-sheet");
  await expect(sheet).toContainText("Test Patient");
  await expect(sheet).toContainText("Dose: 1 tablet, twice a day");
  await expect.poll(() => page.evaluate(() => (window as unknown as { __prints: number }).__prints)).toBe(1);

  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);

  await page.getByRole("button", { name: "Another bill" }).click();
  await expect(page.getByTestId("label-bills")).toBeVisible();
});
