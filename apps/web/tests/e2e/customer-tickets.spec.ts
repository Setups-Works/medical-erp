import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Support tickets (/crm/tickets; CRM-07) on the MSW mocks: open one, note it, resolve it. Fake data only. */
test.describe("support tickets", () => {
  test("opens a ticket, adds a note and resolves it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/crm/tickets/");
    await expect(page.getByRole("heading", { level: 1, name: "Support tickets" })).toBeVisible();
    await expect(page.getByTestId("ticket-list")).toContainText("No tickets here.");
    await page.getByTestId("ticket-new").click();
    await page.getByTestId("ticket-save").click();
    await expect(page.getByTestId("ticket-form")).toContainText("Say who has the issue");
    await expect(page.getByTestId("ticket-form")).toContainText("Choose a category.");
    await page.getByTestId("ticket-contact").fill("Ravi");
    await page.getByTestId("ticket-subject").fill("Damaged strips");
    await page.getByTestId("ticket-description").fill("Two strips arrived crushed");
    await page.getByRole("combobox", { name: "Category" }).click();
    await page.getByRole("option", { name: "Order or delivery" }).click();
    await page.getByRole("combobox", { name: "Priority" }).click();
    await page.getByRole("option", { name: /Normal/ }).click();
    await page.getByTestId("ticket-save").click();
    await expect(page.getByTestId("ticket-detail")).toContainText("#1");
    await page.getByTestId("ticket-note").fill("Called the courier");
    await page.getByTestId("ticket-note-add").click();
    await expect(page.getByTestId("ticket-history")).toContainText("Called the courier");
    await page.getByRole("combobox", { name: "Status" }).click();
    await page.getByRole("option", { name: "Resolved" }).click();
    await page.getByTestId("ticket-update").click();
    await expect(page.getByTestId("ticket-detail")).toContainText("Write how it was resolved.");
    await page.getByTestId("ticket-resolution").fill("Replaced the strips");
    await page.getByTestId("ticket-update").click();
    await expect(page.getByTestId("ticket-history")).toContainText("RESOLVED");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
