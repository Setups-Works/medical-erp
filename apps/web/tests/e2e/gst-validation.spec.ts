import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Invoice validation (GST-11) on the MSW mocks: the owner sees this month's purchase invoices checked, problems first,
 * filters by result, opens one invoice's lines, checks the masters, and uses the keyboard. Someone without the
 * permission is turned away. Every GSTIN, HSN and rate is a synthetic placeholder.
 */
test.describe("Invoice validation", () => {
  test("owner checks invoices, filters and opens one", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/gst/validation/");
    await expect(page.getByRole("heading", { name: "Invoice validation" })).toBeVisible();
    const list = page.getByTestId("validation-invoices");
    await expect(list).toContainText("PI/26-27/000003");
    await expect(list).toContainText("2 errors");
    await expect(list).toContainText("charged 2.25% but HSN 1234 is 6.75%");
    await expect(list).toContainText("1 warning");
    await expect(list).toContainText("OK");

    await page.getByRole("combobox", { name: "Result" }).click();
    await page.getByRole("option", { name: "With errors" }).click();
    await expect(list).toContainText("PI/26-27/000002");
    await expect(list.getByText("PI/26-27/000001")).toBeHidden();
    await page.getByRole("combobox", { name: "Status" }).click();
    await page.getByRole("option", { name: "Reversed" }).click();
    await expect(list).toContainText("No invoices match.");
    await page.getByRole("combobox", { name: "Status" }).click();
    await page.getByRole("option", { name: "Draft + posted" }).click();
    await page.getByRole("combobox", { name: "Result" }).click();
    await page.getByRole("option", { name: "All results" }).click();

    await list.getByText("PI/26-27/000003").click();
    const sheet = page.getByTestId("invoice-check");
    await expect(sheet).toContainText("Round-off 0.74 is more than 0.50.");
    await expect(page.getByTestId("invoice-check-lines")).toContainText("HSN 1234: 6.75");
    await page.keyboard.press("Escape");
    await expect(sheet).toBeHidden();
  });

  test("owner checks the masters", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/gst/validation/");
    await page.getByRole("radio", { name: "Masters" }).click();
    await expect(page.getByTestId("masters-no-hsn")).toContainText("Sample Lotion");
    await expect(page.getByTestId("masters-unrated")).toContainText("3401");
    await expect(page.getByTestId("masters-parties")).toContainText("The GSTIN starts with 29 but the state is 33.");
  });

  test("a person without the permission is turned away", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/gst/validation/");
    await expect(page.getByText("You don’t have permission to check invoices for GST.")).toBeVisible();
  });
});
