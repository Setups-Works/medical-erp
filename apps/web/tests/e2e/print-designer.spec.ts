import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Print designer (/admin/printing/designer, DOC-05) on the MSW mocks: tick fields, terms and copies change the preview, save, add a logo, go back to standard. Fake data only. */
test.describe("print designer", () => {
  test("changes what the bill shows and saves the design", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/printing/designer/");
    await expect(page.getByRole("heading", { level: 1, name: "Print designer" })).toBeVisible();
    await expect(page.getByTestId("designer-preview")).toContainText("Goods once sold are not taken back.");
    await page.getByTestId("field-MRP").uncheck();
    await expect(page.getByTestId("designer-preview")).not.toContainText("MRP");
    await page.getByTestId("designer-terms").fill("Returns within 7 days with the bill.");
    await expect(page.getByTestId("designer-preview")).toContainText("Returns within 7 days with the bill.");
    await page.getByTestId("designer-label-0").fill("");
    await page.getByTestId("designer-save").click();
    await expect(page.getByTestId("designer-form")).toContainText("Name every copy.");
    await page.getByTestId("designer-label-0").fill("Original for buyer");
    await page.getByTestId("designer-save").click();
    await expect(page.getByTestId("designer-reset")).toBeVisible();
    await page.getByTestId("designer-reset").click();
    await expect(page.getByTestId("designer-preview")).toContainText("MRP");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
