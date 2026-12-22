import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Stock destruction register (/compliance/destruction, CMP-14) on the MSW mocks: record a destruction against a write-off within its quantities, read it back, cancel it with a reason. Fake data only. */
test.describe("stock destruction register", () => {
  test("records a destruction, reads it and cancels it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/compliance/destruction/");
    await expect(page.getByRole("heading", { level: 1, name: "Stock destruction register" })).toBeVisible();
    await expect(page.getByTestId("destruction-list")).toContainText("No destruction recorded yet.");

    await page.getByTestId("destruction-new").click();
    await page.getByTestId("destruction-save").click();
    await expect(page.getByRole("alert").first()).toBeVisible();
    await page.getByTestId("destruction-adjustment").click();
    await page.getByRole("option", { name: /ADJ\/1/ }).click();
    await expect(page.getByTestId("destruction-batch")).toHaveCount(2);
    await page.getByTestId("destruction-qty").first().fill("3");
    await page.getByTestId("destruction-method").click();
    await page.getByRole("option", { name: "Incineration" }).click();
    await page.getByTestId("destruction-location").fill("Back yard incinerator");
    await page.getByTestId("destruction-witness-name").first().fill("A. Witness");
    await page.getByTestId("destruction-witness-name").nth(1).fill("B. Witness");
    await page.getByTestId("destruction-save").click();
    await expect(page.getByTestId("destruction-list")).toContainText("DST/26-27/000001");
    await expect(page.getByTestId("destruction-list")).toContainText("3.000");

    await page.getByTestId("destruction-list").getByText("DST/26-27/000001").click();
    await expect(page.getByTestId("destruction-lines")).toContainText("B1");
    await expect(page.getByTestId("destruction-witnesses")).toContainText("A. Witness");
    await page.getByTestId("destruction-cancel").click();
    await page.getByTestId("destruction-cancel-save").click();
    await expect(page.getByTestId("destruction-cancel-error")).toBeVisible();
    await page.getByTestId("destruction-cancel-reason").fill("Entered twice");
    await page.getByTestId("destruction-cancel-save").click();
    await expect(page.getByTestId("destruction-cancelled")).toContainText("Entered twice");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
