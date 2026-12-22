import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Rate-difference notes (/finance/notes, ACC-15) on the MSW mocks: raise a credit note against a sales invoice at its own GST rates, see the room left, and cancel it. Fake data only. */
test.describe("rate-difference notes", () => {
  test("raises a credit note, reads its GST and cancels it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/notes/");
    await expect(page.getByRole("heading", { level: 1, name: "Rate-difference notes" })).toBeVisible();
    await expect(page.getByText("No rate-difference note yet.")).toBeVisible();
    await page.getByTestId("note-new").click();
    await page.getByTestId("note-invoice-search").fill("asha");
    await page.getByTestId("note-invoice-pick").first().click();
    await expect(page.getByTestId("note-invoice-chosen")).toContainText("CGST + SGST");
    await page.getByTestId("note-save").click();
    await expect(page.getByRole("alert").first()).toBeVisible();
    await page.getByTestId("note-amount-5").fill("2000");
    await page.getByTestId("note-reason").fill("Rate revised after the order");
    await page.getByTestId("note-settle").click();
    await page.getByRole("option", { name: "Adjust against outstanding" }).click();
    await page.getByTestId("note-save").click();
    await expect(page.getByTestId("note-error").or(page.getByRole("alert").first())).toBeVisible();
    await page.getByTestId("note-amount-5").fill("200");
    await expect(page.getByTestId("note-preview")).toContainText("210.00");
    await page.getByTestId("note-save").click();
    await expect(page.getByTestId("note-list")).toContainText("RCN/26-27/00001");
    await page.getByTestId("note-list").getByText("RCN/26-27/00001").click();
    await expect(page.getByTestId("note-lines")).toContainText("5%");
    await expect(page.getByTestId("note-total")).toContainText("210.00");
    await page.getByTestId("note-cancel").click();
    await page.getByTestId("note-cancel-reason").fill("Raised on the wrong invoice");
    await page.getByTestId("note-cancel-save").click();
    await expect(page.getByTestId("note-sheet")).toContainText("Cancelled");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
