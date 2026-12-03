import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Item merge (CAT-11) on the MSW mocks: pick the medicine to keep and the duplicate, compare them, get the mismatch
 * warning, confirm in a dialog (Esc closes, keyboard confirms), follow the link to the kept medicine, and see the
 * API's answers (422 per field, 409 stale version, no permission). Synthetic medicines only. Runs on counter-pc and phone.
 */
async function pick(page: Page, box: "pick-keep" | "pick-dup", search: string, name: string) {
  await page.getByTestId(`${box}-search`).fill(search);
  await page.getByTestId(`${box}-results`).getByRole("button", { name: new RegExp(name) }).click();
  await expect(page.getByTestId(`${box}-name`)).toHaveText(name);
}

test.describe("item merge", () => {
  test("owner merges a duplicate with the keyboard and finds it merged on the details page", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/");
    await page.getByTestId("item-merge-link").click();
    await expect(page.getByRole("heading", { level: 1, name: "Merge duplicate medicines" })).toBeVisible();
    await expect(page.getByTestId("merge-rules")).toContainText("A merge cannot be undone.");

    await pick(page, "pick-keep", "paracetamol 650", "Paracetamol 650 Tablet");
    await pick(page, "pick-dup", "metformin", "Metformin 500 Tablet");
    await expect(page.getByTestId("merge-compare")).toBeVisible();
    await expect(page.getByTestId("row-manufacturer")).toContainText("Matches");
    await expect(page.getByTestId("merge-mismatch")).toBeHidden();

    // Esc closes the dialog and merges nothing.
    await page.getByTestId("merge-submit").click();
    const dialog = page.getByRole("dialog");
    await expect(dialog).toContainText("Metformin 500 Tablet");
    await expect(dialog).toContainText("Paracetamol 650 Tablet");
    await expect(dialog).toContainText("This cannot be undone.");
    await expect(dialog.getByRole("button", { name: "Cancel" })).toBeFocused();
    await page.keyboard.press("Escape");
    await expect(dialog).toBeHidden();
    await expect(page.getByTestId("merge-success")).toBeHidden();

    // Cancel is focused first so Enter never confirms by accident; Tab to "Merge medicines" and Enter.
    await page.getByTestId("merge-submit").click();
    await page.keyboard.press("Tab");
    await expect(page.getByRole("button", { name: "Merge medicines" })).toBeFocused();
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("merge-success")).toContainText("Merged Metformin 500 Tablet into Paracetamol 650 Tablet.");

    await page.getByTestId("merge-success-link").click();
    await expect(page.getByRole("heading", { level: 1, name: "Paracetamol 650 Tablet" })).toBeVisible();
  });

  test("a merged medicine shows where it went and offers no edit", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/merge/");
    await pick(page, "pick-keep", "paracetamol 650", "Paracetamol 650 Tablet");
    await pick(page, "pick-dup", "metformin", "Metformin 500 Tablet");
    await page.getByTestId("merge-submit").click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("merge-success")).toBeVisible();

    await page.getByRole("link", { name: "Medicines" }).click();
    await page.getByTestId("item-search").fill("metformin");
    await page.getByRole("radio", { name: "Inactive" }).click();
    await page.getByRole("link", { name: "Metformin 500 Tablet" }).click();
    await expect(page.getByTestId("item-merged-banner")).toContainText("Merged into Paracetamol 650 Tablet");
    await expect(page.getByTestId("item-merged-link")).toBeVisible();
    await expect(page.getByTestId("item-edit-link")).toBeHidden();

    await page.getByTestId("item-merged-link").click();
    await expect(page.getByRole("heading", { level: 1, name: "Paracetamol 650 Tablet" })).toBeVisible();
    await expect(page.getByTestId("item-merged-banner")).toBeHidden();
  });

  test("Merge another starts again", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/merge/");
    await pick(page, "pick-keep", "paracetamol 650", "Paracetamol 650 Tablet");
    await pick(page, "pick-dup", "metformin", "Metformin 500 Tablet");
    await page.getByTestId("merge-submit").click();
    await page.getByTestId("confirm-action").click();
    await page.getByTestId("merge-another").click();
    await expect(page.getByTestId("pick-keep-search")).toBeVisible();
    await expect(page.getByTestId("merge-compare")).toBeHidden();
  });

  test("medicines that differ get a warning, and the API's answer shows against the rows", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/merge/");
    await pick(page, "pick-keep", "paracetamol 650", "Paracetamol 650 Tablet");
    await pick(page, "pick-dup", "cetirizine", "Cetirizine 10 Tablet");
    await expect(page.getByTestId("merge-mismatch")).toContainText("differ in manufacturer and schedule");
    await expect(page.getByTestId("row-manufacturer")).toContainText("Differs");
    await expect(page.getByTestId("row-schedule")).toContainText("Differs");
    await expect(page.getByTestId("row-dosageForm")).toContainText("Matches");

    await page.getByTestId("merge-submit").click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("merge-error")).toContainText("Couldn’t merge the medicines.");
    await expect(page.getByTestId("row-manufacturer")).toContainText("The two medicines have a different manufacturer.");
    await expect(page.getByTestId("row-schedule")).toContainText("The two medicines have a different schedule.");
    await expect(page.getByTestId("merge-success")).toBeHidden();
  });

  test("the same medicine can't be picked twice", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/merge/");
    await pick(page, "pick-keep", "paracetamol 650", "Paracetamol 650 Tablet");
    await page.getByTestId("pick-dup-search").fill("paracetamol 650");
    const same = page.getByTestId("pick-dup-results").getByRole("button", { name: /Paracetamol 650 Tablet/ });
    await expect(same).toBeDisabled();
    await expect(same).toContainText("Already chosen");
  });

  test("a stale version asks to reload", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.merge", "conflict"));
    await page.goto("/masters/items/merge/");
    await pick(page, "pick-keep", "paracetamol 650", "Paracetamol 650 Tablet");
    await pick(page, "pick-dup", "metformin", "Metformin 500 Tablet");
    await page.getByTestId("merge-submit").click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("merge-error")).toContainText("Someone changed one of these medicines just now.");
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.merge"));
    await page.getByTestId("merge-reload").click();
    await expect(page.getByTestId("merge-error")).toBeHidden();
    await expect(page.getByTestId("merge-compare")).toBeVisible();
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
    await page.goto("/masters/items/merge/");
    await expect(page.getByTestId("merge-denied")).toContainText("You don’t have permission to merge medicines.");
    await expect(page.getByTestId("pick-keep-search")).toBeHidden();
  });
});
