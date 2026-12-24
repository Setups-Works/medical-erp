import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Drug classification happy path (CAT-03) on the MSW mocks: the owner sees every schedule as "not confirmed yet", records
 * what a pharmacist confirmed for one of them (with its source), meets the 0–100 years check, and sees the medicine
 * counts. The values typed here are test data, not rules.
 */
test.describe("drug classification", () => {
  test("owner records the rules of a schedule", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/schedules/");
    await expect(page.getByRole("heading", { name: "Drug classification" })).toBeVisible();
    await expect(page.getByText("Marunthagam doesn’t come with the legal rules")).toBeVisible();

    const list = page.getByTestId("schedule-list");
    await expect(list.getByRole("listitem")).toHaveCount(6);
    await expect(list.getByText("Not confirmed yet")).toHaveCount(6);
    await expect(page.getByTestId("unclassified")).toContainText("no schedule yet");

    await list.getByRole("button", { name: "Edit Schedule H", exact: true }).click();
    const form = page.getByTestId("schedule-form");
    await form.getByRole("combobox", { name: "Prescription required" }).click();
    await page.getByRole("option", { name: "Yes", exact: true }).click();
    await form.getByRole("combobox", { name: "Register required" }).click();
    await page.getByRole("option", { name: "No", exact: true }).click();
    await form.getByLabel("Keep records (years)").fill("101");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(page.getByText("Use 0 to 100 years.")).toBeVisible();
    await form.getByLabel("Keep records (years)").fill("3");
    await form.getByLabel("Where the rule comes from").fill("Test entry by the pharmacist");
    await form.getByRole("button", { name: "Save" }).click();

    const row = list.getByRole("listitem").filter({ hasText: "Schedule H" }).first();
    await expect(row).toContainText("Prescription required · Register not required · Keep records 3 years");
    await expect(row).toContainText("Source: Test entry by the pharmacist");
    await expect(list.getByText("Not confirmed yet")).toHaveCount(5);

    // Esc closes an open form without saving.
    await list.getByRole("button", { name: "Edit Schedule H", exact: true }).click();
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();
  });
});
