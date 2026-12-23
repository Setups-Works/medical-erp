import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Dose reminders (/crm/reminders?type=dose; NTF-06) on the MSW mocks: the list, changing, stopping on the patient's word, and the sending switch. Fake data only. */
test.describe("dose reminders", () => {
  test.beforeEach(async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/crm/reminders/?type=dose");
    await expect(page.getByTestId("dose")).toBeVisible();
  });

  test("shows who is reminded, changes the times and stops on the patient's word", async ({ page }) => {
    await expect(page.getByTestId("dose-list")).toContainText("Meena");
    await page.getByTestId("dose-edit").first().click();
    await page.getByTestId("dose-times").fill("8am");
    await page.getByTestId("dose-save").click();
    await expect(page.getByTestId("dose-form")).toContainText("Give 1 to 6 times of day");
    await page.getByTestId("dose-times").fill("09:00, 21:00");
    await page.getByTestId("dose-save").click();
    await expect(page.getByTestId("dose-list")).toContainText("09:00, 21:00");
    await page.getByTestId("dose-withdraw").first().click();
    await page.getByRole("button", { name: "Stop and erase" }).click();
    await expect(page.getByTestId("dose-list")).toContainText("Consent withdrawn");
    await expect(page.getByTestId("dose-list")).not.toContainText("Metformin");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });

  test("a new reminder needs a customer, and sending needs a template", async ({ page }) => {
    await page.getByTestId("dose-new").click();
    await page.getByTestId("dose-save").click();
    await expect(page.getByTestId("dose-form")).toContainText("Choose one of your customers.");
    await expect(page.getByTestId("dose-form")).toContainText("Reminders need the patient's yes.");
    await page.getByRole("button", { name: "Cancel" }).click();
    await page.getByTestId("dose-enabled").check();
    await page.getByTestId("dose-settings-save").click();
    await expect(page.getByTestId("dose-settings")).toContainText("Name the approved template");
    await page.getByTestId("dose-template").fill("dose_time");
    await page.getByTestId("dose-settings-save").click();
    await expect(page.getByTestId("dose-settings")).not.toContainText("Name the approved template");
  });
});
