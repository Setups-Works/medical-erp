import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * HSN summary (GST-02) on the MSW mocks: the owner sees this month's posted sales grouped by HSN, unit and rate with a
 * highlighted no-HSN row and totals, narrows by company and branch, sees the empty and error states, and the honest
 * "for review, not filed" copy. Someone without the permission is turned away. HSN codes, rates and amounts are
 * synthetic placeholders. Runs on the desktop and phone projects.
 */
test.describe("HSN summary", () => {
  test("owner sees the grouped rows, the missing-HSN row and the totals", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/gst/hsn-summary/");
    await expect(page.getByRole("heading", { name: "HSN summary" })).toBeVisible();

    const table = page.getByTestId("hsn-table");
    await expect(table).toContainText("1234");
    await expect(table).toContainText("2 medicines");
    await expect(table).toContainText("Sample Syrup");
    await expect(table).toContainText("STRIP");
    await expect(page.getByTestId("hsn-row")).toHaveCount(3);
    await expect(page.getByTestId("hsn-row-missing")).toContainText("No HSN");
    await expect(page.getByTestId("hsn-missing-callout")).toHaveText("2 lines have no HSN. Add it on the medicine.");
    await expect(page.getByRole("link", { name: "Open medicines" })).toHaveAttribute("href", /\/masters\/items\/$/);
    await expect(page.getByTestId("hsn-totals")).toContainText("1,876.50");
    await expect(page.getByTestId("report-figures")).toContainText("Invoices");
    await expect(page.getByTestId("hsn-notes")).toContainText("This summary is for review. Marunthagam prepares GST data; it does not file returns.");
    await expect(page.getByTestId("hsn-notes")).toContainText("Not included yet: credit notes and returns, purchases.");
  });

  test("owner narrows by company and branch", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/gst/hsn-summary/");
    await expect(page.getByTestId("hsn-table")).toBeVisible();

    await page.getByRole("combobox", { name: "Company" }).click();
    await page.getByRole("option", { name: "Demo Dispensary" }).click();
    await page.getByRole("combobox", { name: "Branch" }).click();
    await expect(page.getByRole("option", { name: "Dispensary counter" })).toBeVisible();
    await expect(page.getByRole("option", { name: "Head office" })).toBeHidden();
    await page.keyboard.press("Escape");
    await page.getByTestId("hsn-apply").click();
    await expect(page.getByText("No posted invoices in this period.")).toBeVisible();
  });

  test("shows the empty state, and an error with Try again", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.hsn", "empty"));
    await page.goto("/gst/hsn-summary/");
    await expect(page.getByText("No posted invoices in this period.")).toBeVisible();
    await expect(page.getByTestId("hsn-missing-callout")).toBeHidden();

    await page.evaluate(() => sessionStorage.setItem("meno.mock.hsn", "error"));
    await page.goto("/gst/hsn-summary/");
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible();
    await page.evaluate(() => sessionStorage.setItem("meno.mock.hsn", "clean"));
    await page.getByTestId("hsn-retry").click();
    await expect(page.getByTestId("hsn-table")).toBeVisible();
    await expect(page.getByTestId("hsn-row-missing")).toHaveCount(0);
  });

  test("the keyboard reaches Apply", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/gst/hsn-summary/");
    await expect(page.getByTestId("hsn-table")).toBeVisible();
    await page.getByTestId("hsn-apply").focus();
    await expect(page.getByTestId("hsn-apply")).toBeFocused();
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("hsn-table")).toBeVisible();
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
    await page.goto("/gst/hsn-summary/");
    await expect(page.getByText("You don’t have permission to see GST reports.")).toBeVisible();
  });
});
