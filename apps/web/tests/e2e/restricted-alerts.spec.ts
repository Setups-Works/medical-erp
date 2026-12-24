import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Restricted medicine alerts (CMP-09) on the MSW mocks: the page says billing is not built and that nothing is
 * confirmed until the pharmacy records it, lists the restricted sample medicines with "Not confirmed yet", filters them,
 * shows a recorded rule as steps, and handles empty, many and failing lists. Runs on the counter PC and the phone project
 * (no sideways scrolling). The values typed are test data, not rules.
 */
test.describe("restricted medicine alerts", () => {
  test("shows what the counter will show, and nothing is confirmed by default", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/compliance/alerts/");
    await expect(page.getByRole("heading", { name: "Restricted medicine alerts" })).toBeVisible();

    const notices = page.getByTestId("alert-notices");
    await expect(notices).toContainText("Counter billing stops a sale without a prescription only for schedules where your pharmacy recorded that one is needed.");
    await expect(notices.getByTestId("alert-classification-link")).toHaveAttribute("href", "/masters/schedules/");

    const list = page.getByTestId("alert-list");
    await expect(list).toContainText("Paracetamol 650 Tablet");
    await expect(list).toContainText("Amoxycillin 500 Capsule");
    await expect(list).toContainText("Metformin 500 Tablet");
    // Unrestricted and inactive medicines are not listed.
    await expect(list).not.toContainText("Cetirizine 10 Tablet");
    await expect(list).not.toContainText("Cough Syrup DX");
    // Words, not colour: nothing is recorded, so each row says so.
    await expect(list.getByText("Not confirmed yet: prescription, register, record keeping")).toHaveCount(0);
    await expect(list.getByText(/Not confirmed yet/).first()).toBeVisible();
    await expect(page.getByTestId("report-figures")).toContainText("3");

    // Filters: schedule, search, only banned.
    await page.getByTestId("alert-schedule").getByRole("combobox").click();
    await page.getByRole("option", { name: /Schedule H1/ }).click();
    await expect(list).toContainText("No restricted medicines match.");
    await page.getByTestId("alert-schedule").getByRole("combobox").click();
    await page.getByRole("option", { name: "All schedules" }).click();
    await page.getByTestId("alert-search").fill("a");
    await expect(page.getByText("Type at least 2 characters to search.")).toBeVisible();
    await page.getByTestId("alert-search").fill("amox");
    await expect(list).toContainText("Amoxycillin 500 Capsule");
    await expect(list).not.toContainText("Metformin 500 Tablet");
    await page.getByTestId("alert-search").fill("");
    await page.getByTestId("alert-only-banned").check();
    await expect(list).toContainText("No restricted medicines match.");
    await page.getByTestId("alert-only-banned").uncheck();
    await expect(list).toContainText("Metformin 500 Tablet");

    // No sideways scrolling at the page level on any screen size.
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(overflow).toBeLessThanOrEqual(0);

    await page.getByRole("heading", { name: "Restricted medicine alerts" }).click();
    await page.keyboard.press("/");
    await expect(page.getByTestId("alert-search")).toBeFocused();
  });

  test("a rule recorded in Drug classification becomes the steps shown", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/compliance/alerts/");
    await expect(page.getByTestId("alert-list")).toContainText("Paracetamol 650 Tablet");
    await page.getByTestId("alert-classification-link").click();
    await expect(page.getByRole("heading", { name: "Drug classification" })).toBeVisible();

    await page.getByTestId("schedule-list").getByRole("button", { name: "Edit Schedule H", exact: true }).click();
    const form = page.getByTestId("schedule-form");
    await form.getByRole("combobox", { name: "Prescription required" }).click();
    await page.getByRole("option", { name: "Yes", exact: true }).click();
    await form.getByRole("combobox", { name: "Register required" }).click();
    await page.getByRole("option", { name: "No", exact: true }).click();
    await form.getByLabel("Keep records (years)").fill("3");
    await form.getByLabel("Where the rule comes from").fill("Test entry by the pharmacist");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(page.getByTestId("schedule-list")).toContainText("Keep records 3 years");

    await page.goBack();
    const list = page.getByTestId("alert-list");
    await expect(list).toContainText("Paracetamol 650 Tablet");
    await expect(list.getByText("Prescription required").first()).toBeVisible();
    await expect(list.getByText("No register entry needed").first()).toBeVisible();
    await expect(list.getByText("Keep records 3 years").first()).toBeVisible();
    await expect(list.getByText(/Not confirmed yet/)).toHaveCount(0);
  });

  test("shows the NPPA ceiling price the pharmacy recorded, and none when nobody did", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/compliance/alerts/");
    const list = page.getByTestId("alert-list");
    await expect(list).toContainText("Paracetamol 650 Tablet");
    await expect(list.getByTestId("alert-ceiling")).toHaveCount(0);
    // The counter table says "None recorded"; the phone card leaves the ceiling line out when there is none.
    if (test.info().project.name === "phone") await expect(list.getByText("NPPA ceiling price")).toHaveCount(0);
    else await expect(list.getByText("None recorded").first()).toBeVisible();
    await page.evaluate(() => sessionStorage.setItem("meno.mock.ceiling", "sample"));
    await page.reload();
    await expect(list.getByTestId("alert-ceiling").first()).toContainText("100.00");
    await expect(list.getByTestId("alert-ceiling").first()).toContainText("S.O. 1234(E) SAMPLE");
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(overflow).toBeLessThanOrEqual(0);
  });

  test("an empty pharmacy, a long list and a failed list", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/compliance/alerts/");
    await page.evaluate(() => sessionStorage.setItem("meno.mock.alerts", "empty"));
    await page.reload();
    await expect(page.getByTestId("alert-list")).toContainText("No restricted medicines yet.");

    await page.evaluate(() => sessionStorage.setItem("meno.mock.alerts", "many"));
    await page.reload();
    await expect(page.getByText("Showing 1–25 of 63")).toBeVisible();
    await page.getByRole("button", { name: "Next", exact: true }).click();
    await expect(page.getByText("Showing 26–50 of 63")).toBeVisible();

    await page.evaluate(() => sessionStorage.setItem("meno.mock.alerts", "error"));
    await page.reload();
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible();
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.alerts"));
    await page.getByTestId("alert-retry").click();
    await expect(page.getByTestId("alert-list")).toContainText("Paracetamol 650 Tablet");
  });
});
