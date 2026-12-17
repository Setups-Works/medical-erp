import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Party merge (PTY-31) on the MSW mocks: choose a kind, pick the party to keep and the duplicate, compare them and their
 * linked records, tick the GSTIN confirmation when the GSTINs differ, confirm in a dialog (Esc closes, keyboard confirms),
 * follow the link to the survivor, and see the API's answers (kind mismatch, clash, stale version, server error, no
 * permission). Synthetic parties only. Runs on counter-pc and phone.
 */
async function pick(page: Page, box: "pick-keep" | "pick-dup", search: string, name: string) {
  await page.getByTestId(`${box}-search`).fill(search);
  await page.getByTestId(`${box}-results`).getByRole("button", { name: new RegExp(name) }).click();
  await expect(page.getByTestId(`${box}-name`)).toHaveText(name);
}
const setSwitch = (page: Page, value: string) => page.evaluate((v) => sessionStorage.setItem("meno.mock.partyMerge", v), value);

test.describe("party merge", () => {
  test("owner merges a duplicate supplier with the keyboard and finds it merged on the details page", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/parties/merge/");
    await expect(page.getByRole("heading", { level: 1, name: "Merge duplicate parties" })).toBeVisible();
    await expect(page.getByTestId("merge-rules")).toContainText("Nothing is copied from the duplicate.");
    await expect(page.getByTestId("merge-rules")).toContainText("A merge cannot be undone.");

    await pick(page, "pick-keep", "sample distributors", "Sample Distributors");
    await pick(page, "pick-dup", "test healthcare", "Test Healthcare Agencies");
    await expect(page.getByTestId("merge-compare")).toBeVisible();
    await expect(page.getByTestId("row-name")).toContainText("Differs");
    await expect(page.getByTestId("merge-links")).toBeVisible();
    await expect(page.getByTestId("link-purchaseInvoices-note")).toContainText("Moves to the party you keep");
    await expect(page.getByTestId("link-contacts-note")).toContainText("Stays on the retired record");
    await expect(page.getByTestId("merge-gstin-warning")).toBeHidden();

    // Esc closes the dialog and merges nothing.
    await page.getByTestId("merge-submit").click();
    const dialog = page.getByRole("dialog");
    await expect(dialog).toContainText("Test Healthcare Agencies");
    await expect(dialog).toContainText("SUP-001 Sample Distributors");
    await expect(dialog).toContainText("This cannot be undone.");
    await expect(dialog.getByRole("button", { name: "Cancel" })).toBeFocused();
    await page.keyboard.press("Escape");
    await expect(dialog).toBeHidden();
    await expect(page.getByTestId("merge-success")).toBeHidden();

    await page.getByTestId("merge-submit").click();
    await page.keyboard.press("Tab");
    await expect(page.getByRole("button", { name: "Merge parties" })).toBeFocused();
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("merge-success")).toContainText("Test Healthcare Agencies into SUP-001 Sample Distributors.");
    await expect(page.getByTestId("moved-purchaseInvoices")).toBeVisible();

    await page.getByTestId("merge-success-link").click();
    await expect(page.getByRole("heading", { level: 1, name: "Sample Distributors" })).toBeVisible();
    await expect(page.getByTestId("party-merged-banner")).toBeHidden();
  });

  test("a merged supplier shows where it went", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/parties/merge/");
    await pick(page, "pick-keep", "sample distributors", "Sample Distributors");
    await pick(page, "pick-dup", "test healthcare", "Test Healthcare Agencies");
    await page.getByTestId("merge-submit").click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("merge-success")).toBeVisible();

    await page.goto("/masters/suppliers/detail/?id=00000000-0000-4000-8000-000000000a04");
    await expect(page.getByTestId("party-merged-banner")).toContainText("Merged into Sample Distributors");
    await page.getByTestId("party-merged-link").click();
    await expect(page.getByRole("heading", { level: 1, name: "Sample Distributors" })).toBeVisible();
  });

  test("differing GSTINs warn and block Merge until the owner ticks the confirmation", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/parties/merge/");
    await pick(page, "pick-keep", "sample distributors", "Sample Distributors");
    await pick(page, "pick-dup", "demo pharma", "Demo Pharma Traders");
    await expect(page.getByTestId("merge-gstin-warning")).toContainText("The two GSTINs differ");
    await expect(page.getByTestId("row-gstin")).toContainText("Differs");
    await expect(page.getByTestId("merge-submit")).toBeDisabled();
    await page.getByTestId("merge-gstin-confirm").check();
    await expect(page.getByTestId("merge-submit")).toBeEnabled();
    await page.getByTestId("merge-submit").click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("merge-success")).toContainText("Demo Pharma Traders into SUP-001 Sample Distributors.");
  });

  test("switching the kind clears both picks and retailers merge too", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/parties/merge/");
    await pick(page, "pick-keep", "sample distributors", "Sample Distributors");
    await page.getByRole("radio", { name: "Retailers" }).click();
    await expect(page.getByTestId("pick-keep-search")).toBeVisible();
    await expect(page.getByTestId("pick-keep-name")).toBeHidden();
    await pick(page, "pick-keep", "example medicals", "Example Medicals");
    await pick(page, "pick-dup", "placeholder chemists", "Placeholder Chemists");
    await page.getByTestId("merge-submit").click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("merge-success")).toContainText("Placeholder Chemists into RET-001 Example Medicals.");
    await page.getByTestId("merge-success-link").click();
    await expect(page.getByRole("heading", { level: 1, name: "Example Medicals" })).toBeVisible();
  });

  test("Merge another starts again", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/parties/merge/");
    await pick(page, "pick-keep", "sample distributors", "Sample Distributors");
    await pick(page, "pick-dup", "test healthcare", "Test Healthcare Agencies");
    await page.getByTestId("merge-submit").click();
    await page.getByTestId("confirm-action").click();
    await page.getByTestId("merge-another").click();
    await expect(page.getByTestId("pick-keep-search")).toBeVisible();
    await expect(page.getByTestId("merge-compare")).toBeHidden();
  });

  test("the same party can't be picked twice", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/parties/merge/");
    await pick(page, "pick-keep", "sample distributors", "Sample Distributors");
    await page.getByTestId("pick-dup-search").fill("sample distributors");
    const same = page.getByTestId("pick-dup-results").getByRole("button", { name: /Sample Distributors/ });
    await expect(same).toBeDisabled();
    await expect(same).toContainText("Already chosen");
  });

  test("a kind mismatch from the API shows in words next to the picks", async ({ page }) => {
    await signUpThroughForm(page);
    await setSwitch(page, "mismatch");
    await page.goto("/masters/parties/merge/");
    await pick(page, "pick-keep", "sample distributors", "Sample Distributors");
    await pick(page, "pick-dup", "test healthcare", "Test Healthcare Agencies");
    await expect(page.getByTestId("merge-preview-error")).toContainText("own kind");
    await expect(page.getByTestId("merge-submit")).toBeHidden();
  });

  for (const [name, text] of [
    ["clash", "Both suppliers booked supplier invoice INV-1001"],
    ["error", "Couldn’t merge the parties."],
    ["forbidden", "You don’t have permission to merge parties."],
  ] as const) {
    test(`the API's "${name}" answer is shown inline`, async ({ page }) => {
      await signUpThroughForm(page);
      await setSwitch(page, name);
      await page.goto("/masters/parties/merge/");
      await pick(page, "pick-keep", "sample distributors", "Sample Distributors");
      await pick(page, "pick-dup", "test healthcare", "Test Healthcare Agencies");
      await page.getByTestId("merge-submit").click();
      await page.getByTestId("confirm-action").click();
      await expect(page.getByTestId("merge-error")).toContainText(text);
      await expect(page.getByTestId("merge-error")).not.toContainText("PARTY_");
      await expect(page.getByTestId("merge-success")).toBeHidden();
    });
  }

  test("a stale version asks to reload", async ({ page }) => {
    await signUpThroughForm(page);
    await setSwitch(page, "conflict");
    await page.goto("/masters/parties/merge/");
    await pick(page, "pick-keep", "sample distributors", "Sample Distributors");
    await pick(page, "pick-dup", "test healthcare", "Test Healthcare Agencies");
    await page.getByTestId("merge-submit").click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("merge-error")).toContainText("Someone changed one of these parties just now.");
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.partyMerge"));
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
    await page.goto("/masters/parties/merge/");
    await expect(page.getByTestId("merge-denied")).toContainText("You don’t have permission to merge parties.");
    await expect(page.getByTestId("pick-keep-search")).toBeHidden();
  });
});
