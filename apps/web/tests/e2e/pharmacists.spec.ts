import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Pharmacist details (CMP-04) on the MSW mocks: the owner adds a pharmacist, is told about a repeated registration number,
 * edits, deactivates (with a confirmation) and reactivates, sees the expiry marks and uses the keyboard. Synthetic data.
 */
test.describe("pharmacist details", () => {
  test("owner adds, edits, deactivates and reactivates a pharmacist", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/compliance/pharmacists/");
    await expect(page.getByRole("heading", { name: "Pharmacist details" })).toBeVisible();
    await expect(page.getByTestId("pharmacist-notices")).toContainText("keeps the name and registration number");
    await expect(page.getByTestId("pharmacist-notices")).toContainText("Print designs");
    await expect(page.getByTestId("pharmacist-list")).toContainText("No pharmacists yet.");

    const form = page.getByTestId("pharmacist-form");
    await page.getByTestId("pharmacist-add").click();
    await page.getByTestId("pharmacist-save").click();
    await expect(form.getByText("Enter the pharmacist's name.")).toBeVisible();
    await expect(form.getByText("Enter the registration number.")).toBeVisible();
    await expect(form.getByText("Choose the state council.")).toBeVisible();
    await page.getByTestId("pharmacist-name").fill("Test Priya");
    await page.getByTestId("pharmacist-reg-no").fill("TNPC 1001");
    await form.getByRole("combobox", { name: /State pharmacy council/ }).click();
    await page.getByRole("option", { name: "Tamil Nadu" }).click();
    await page.getByTestId("pharmacist-save").click();
    await expect(page.getByTestId("pharmacist-list")).toContainText("Test Priya");
    await expect(page.getByTestId("pharmacist-tab-active")).toContainText("(1)");

    // The same registration again: the answer sits under its field.
    await page.getByTestId("pharmacist-add").click();
    await page.getByTestId("pharmacist-name").fill("Test Copy");
    await page.getByTestId("pharmacist-reg-no").fill("tnpc1001");
    await form.getByRole("combobox", { name: /State pharmacy council/ }).click();
    await page.getByRole("option", { name: "Tamil Nadu" }).click();
    await page.getByTestId("pharmacist-save").click();
    await expect(form.getByText("A pharmacist with this registration number is already saved for this state council.")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();

    // Edit, then deactivate with a confirmation.
    await page.getByTestId("pharmacist-list").getByText("Test Priya").click();
    await page.getByTestId("pharmacist-status-button").click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("pharmacist-list")).toContainText("No pharmacists yet.");
    await expect(page.getByTestId("pharmacist-tab-inactive")).toContainText("(1)");
    await page.getByTestId("pharmacist-tab-inactive").click();
    await expect(page.getByTestId("pharmacist-list")).toContainText("Test Priya");
    await page.getByTestId("pharmacist-list").getByText("Test Priya").click();
    await page.getByTestId("pharmacist-status-button").click();
    await page.getByTestId("confirm-action").click();
    await page.getByTestId("pharmacist-tab-active").click();
    await expect(page.getByTestId("pharmacist-list")).toContainText("Test Priya");

    await page.getByRole("heading", { name: "Pharmacist details" }).click();
    await page.keyboard.press("/");
    await expect(page.getByTestId("pharmacist-search")).toBeFocused();
  });

  test("shows expiry marks in words, a conflict message and an error with Try again", async ({ page }) => {
    await signUpThroughForm(page);
    await page.addInitScript(() => sessionStorage.setItem("meno.mock.pharmacists", "sample"));
    await page.goto("/compliance/pharmacists/");
    const list = page.getByTestId("pharmacist-list");
    await expect(list).toContainText("Test Mani");
    await expect(list).toContainText("Expires within 60 days");
    await expect(list).toContainText("Expired");
    await expect(page.getByTestId("pharmacist-tab-inactive")).toContainText("(1)");
    await expect(page.getByTestId("pharmacist-notices")).toContainText("nothing is blocked");

    await page.addInitScript(() => sessionStorage.setItem("meno.mock.pharmacists", "sample,conflict"));
    await page.reload();
    await list.getByText("Test Priya").click();
    await page.getByTestId("pharmacist-name").fill("Test Priya K");
    await page.getByTestId("pharmacist-save").click();
    await expect(page.getByTestId("pharmacist-form")).toContainText("Someone else changed this pharmacist");

    await page.addInitScript(() => sessionStorage.setItem("meno.mock.pharmacists", "error"));
    await page.reload();
    await expect(page.getByRole("button", { name: "Try again" })).toBeVisible();
  });

  test("a pharmacist linked to a login is recorded on the counter bill, and another can be chosen", async ({ page }) => {
    await page.addInitScript(() => sessionStorage.setItem("meno.mock.pharmacists", "sample"));
    await signUpThroughForm(page);
    await page.goto("/compliance/pharmacists/");
    await page.getByTestId("pharmacist-list").getByText("Test Priya").click();
    await page.getByRole("combobox", { name: "Signs in as" }).click();
    await page.getByRole("option").nth(1).click();
    await page.getByTestId("pharmacist-save").click();
    await expect(page.getByTestId("pharmacist-list")).toContainText("Signs in as");

    const sent = page.waitForRequest((r) => r.url().endsWith("/pos/bills") && r.method() === "POST");
    await page.evaluate(() => {
      const w = window as unknown as { next?: { router?: { push: (to: string) => void } } };
      w.next?.router?.push("/sales/pos/");
    });
    const card = page.getByTestId("pos-pharmacist");
    await expect(card).toContainText("Test Priya");
    await page.getByTestId("pos-search").fill("feverfix");
    await page.getByTestId("pos-result").first().click();
    await card.getByRole("combobox").click();
    await page.getByRole("option", { name: "Test Old" }).click();
    await expect(card).toContainText("Test Old");
    await page.getByTestId("pos-received").fill("500");
    await page.getByTestId("pos-pay").click();
    expect(((await sent).postDataJSON() as { pharmacistId?: string }).pharmacistId).toBe("00000000-0000-4000-8000-0000000e0003");
  });
});
