import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Discontinued items (CAT-28, /masters/items/discontinued) on the MSW mocks: empty state, marking a medicine from the keyboard
 * with a replacement, field errors, editing, the badge and notice elsewhere, putting it back in use, and a version conflict.
 * Medicines are the synthetic mock ones. The mock keeps its data in memory, so navigation inside the app is by clicking.
 */
const setConflict = (page: Page, on: boolean) =>
  page.evaluate((v) => (v ? sessionStorage.setItem("meno.mock.discontinued", "conflict") : sessionStorage.removeItem("meno.mock.discontinued")), on);

test.describe("discontinued items", () => {
  test("owner marks, edits and resumes a medicine from the keyboard", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/discontinued/");
    await expect(page.getByRole("heading", { name: "Discontinued items" })).toBeVisible();
    await expect(page.getByText("No discontinued medicines.")).toBeVisible();
    await expect(page.getByTestId("discontinued-not-built")).toContainText("Blocking sales at the counter");
    await expect(page.getByTestId("discontinued-rules")).toContainText("stays in use and in search");

    // Validation under the fields; Esc closes and focus returns to the button.
    const dialog = page.getByTestId("discontinue-dialog");
    await page.getByTestId("mark-discontinued").click();
    await expect(dialog).toBeVisible();
    await expect(dialog.getByText("0/200")).toBeVisible();
    await dialog.getByTestId("discontinue-save").click();
    await expect(dialog.getByText("Choose the medicine.")).toBeVisible();
    await expect(dialog.getByText("Give a reason of 3 to 200 characters.")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(dialog).toBeHidden();
    await expect(page.getByTestId("mark-discontinued")).toBeFocused();

    // Mark one with the keyboard only: search, Enter picks, Tab to date and reason, replacement from the list, Ctrl+Enter saves.
    await page.getByTestId("mark-discontinued").press("Enter");
    await expect(dialog.getByTestId("discontinue-medicine")).toBeFocused();
    await page.keyboard.type("a");
    await expect(dialog.getByText("Type at least 2 letters to search.")).toBeVisible();
    await page.keyboard.type("moxy");
    await expect(dialog.getByTestId("discontinue-medicine-results")).toContainText("Amoxycillin 500 Capsule");
    await page.keyboard.press("Enter");
    await expect(dialog.getByTestId("discontinue-medicine-chosen")).toContainText("Amoxycillin 500 Capsule");
    await page.keyboard.press("Tab"); // date
    await page.keyboard.press("Tab"); // reason
    await page.keyboard.type("Maker stopped supplying");
    await expect(dialog.getByText("23/200")).toBeVisible();
    await page.keyboard.press("Tab"); // replacement search
    await page.keyboard.type("cetiri");
    await expect(dialog.getByTestId("discontinue-replacement-results")).toContainText("Cetirizine 10 Tablet");
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("Enter");
    await expect(dialog.getByTestId("discontinue-replacement-chosen")).toContainText("Cetirizine 10 Tablet");
    await page.keyboard.press("Control+Enter");
    await expect(dialog).toBeHidden();

    const list = page.getByTestId("discontinued-list");
    const row = list.getByTestId("discontinued-row");
    await expect(row).toHaveCount(1);
    await expect(row).toContainText("Amoxycillin 500 Capsule");
    await expect(row).toContainText("Maker stopped supplying");
    await expect(row.getByRole("link", { name: "Cetirizine 10 Tablet" })).toBeVisible();

    // A medicine already discontinued can't be picked again, and search finds it here.
    await page.getByTestId("mark-discontinued").click();
    await dialog.getByTestId("discontinue-medicine").fill("amoxy");
    await expect(dialog.getByTestId("discontinue-medicine-results")).toContainText("No active medicine matches.");
    await page.keyboard.press("Escape");
    await page.getByTestId("discontinued-search").fill("zzz");
    await expect(page.getByText("No discontinued medicine matches.")).toBeVisible();
    await page.getByTestId("discontinued-search").press("Escape");
    await expect(row).toHaveCount(1);

    // The version conflict: the reason is kept, a friendly message shows, and trying again works.
    await row.getByRole("button", { name: "Edit Amoxycillin 500 Capsule" }).click();
    await expect(dialog.getByTestId("discontinue-medicine")).toContainText("Amoxycillin 500 Capsule");
    await dialog.getByLabel("Reason").fill("Low demand now");
    await setConflict(page, true);
    await dialog.getByTestId("discontinue-save").click();
    await expect(dialog.getByText("Someone else changed this medicine.")).toBeVisible();
    await setConflict(page, false);
    await dialog.getByTestId("discontinue-save").click();
    await expect(dialog).toBeHidden();
    await expect(row).toContainText("Low demand now");

    // The Medicines list shows the badge and the details page the notice.
    await page.getByRole("link", { name: "Medicines", exact: true }).first().click();
    await expect(page.getByTestId("item-list").getByRole("listitem").filter({ hasText: "Amoxycillin 500 Capsule" }).getByTestId("item-discontinued-badge")).toBeVisible();
    await page.getByTestId("item-list").getByRole("link", { name: "Amoxycillin 500 Capsule" }).click();
    await expect(page.getByTestId("item-discontinued-notice")).toContainText("Low demand now");
    await expect(page.getByTestId("item-discontinued-notice")).toContainText("Cetirizine 10 Tablet");
    await page.getByTestId("item-discontinued-notice").getByRole("link", { name: "See all discontinued medicines" }).click();

    // Put it back in use: Cancel is focused first; a conflict shows inside the dialog; then it works.
    await expect(row).toHaveCount(1);
    await row.getByRole("button", { name: "Put Amoxycillin 500 Capsule back in use" }).click();
    await expect(page.getByRole("button", { name: "Cancel" })).toBeFocused();
    await setConflict(page, true);
    await page.getByTestId("confirm-action").click();
    await expect(page.getByRole("alert").filter({ hasText: "Someone else changed this medicine." })).toBeVisible();
    await setConflict(page, false);
    await page.getByTestId("confirm-action").click();
    await expect(page.getByText("No discontinued medicines.")).toBeVisible();
  });

  test("a person without access is turned away", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/masters/items/discontinued/");
    await expect(page.getByText("You don’t have access to the medicines.")).toBeVisible();
    await expect(page.getByTestId("mark-discontinued")).toBeHidden();
  });
});
