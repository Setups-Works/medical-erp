import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** E-invoice management (/gst/e-invoices, WHS-06 / GST-06) on the MSW mocks: the invoices that wait for an IRN, the state of the rest, and making the e-invoices. Fake data only. */
test.describe("e-invoices", () => {
  test("lists what waits, makes the ticked e-invoice and shows it as made", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/gst/e-invoices/");
    await expect(page.getByRole("heading", { level: 1, name: "E-invoices" })).toBeVisible();
    await expect(page.getByTestId("ei-config")).toContainText("E-invoicing is on");
    await expect(page.getByTestId("ei-list")).toContainText("INV/26-27/000001");
    await expect(page.getByTestId("ei-make")).toBeDisabled();
    await page.getByTestId("ei-pick").first().check();
    await page.getByTestId("ei-make").click();
    await expect(page.getByTestId("ei-outcome")).toContainText("1 made, 0 refused.");
    await page.getByRole("radio", { name: "Made" }).click();
    await expect(page.getByTestId("ei-list")).toContainText("INV/26-27/000001");
  });
});
