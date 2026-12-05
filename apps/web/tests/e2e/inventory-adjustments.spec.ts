import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Stock adjustments (INV-07) on the MSW mocks: the list and its filters, the drawer, creating one with the keyboard, the
 * checks before it is sent, approving (someone else's, and your own through the "other" switch), rejecting, cancelling your
 * own, the friendly error words and the no-permission notice. Four synthetic adjustments are seeded: #4 waits for approval
 * (written by someone else), #3 is approved, #2 rejected, #1 cancelled. Runs on the counter-pc and phone projects.
 */
async function openList(page: Page) {
  await page.goto("/inventory/adjustments/");
  await expect(page.getByRole("heading", { level: 1, name: "Stock adjustments" })).toBeVisible();
  await expect(page.getByTestId("adjustment-list")).toBeVisible();
}

const rows = (page: Page) => page.getByTestId("adjustment-list").locator("li");
const drawer = (page: Page) => page.getByTestId("sheet");

/** Fills the new-adjustment form for one batch found by `search`, picked by Enter; leaves the cursor in the change box. */
async function startAdjustment(page: Page, opts: { reason: string; note: string; search: string; qty: string }) {
  await page.getByTestId("new-adjustment").click();
  await expect(page.getByRole("heading", { level: 1, name: "New stock adjustment" })).toBeVisible();
  await page.getByRole("combobox", { name: /Reason/ }).click();
  await page.getByRole("option", { name: opts.reason }).click();
  await page.getByTestId("adjustment-note").fill(opts.note);
  await pickBatch(page, opts.search);
  await expect(page.getByTestId("adjustment-qty")).toBeFocused();
  await page.keyboard.type(opts.qty);
}

/** Types in the batch search, waits for the matches (the search is debounced) and picks the first with Enter. */
async function pickBatch(page: Page, search: string) {
  const box = page.getByTestId("batch-search");
  await box.fill(search);
  await expect(page.getByTestId("batch-option").first()).toBeVisible();
  await box.press("Enter");
}

async function joinWithoutPermissions(page: Page) {
  await page.goto("/invite?token=demo-invite");
  await page.getByLabel("Your name").fill("Test Cashier");
  await page.getByLabel("Mobile").fill("9876543299");
  await page.getByLabel(/^Password/).fill("e2e-pass-12345");
  await page.getByLabel("Type it again").fill("e2e-pass-12345");
  await page.getByRole("button", { name: "Join and sign in" }).click();
  await expect(page).toHaveURL(/\/dashboard\/$/);
}

test.describe("stock adjustments: the list", () => {
  test("shows each status in words, filters and searches, and says someone else must approve", async ({ page }) => {
    await signUpThroughForm(page);
    await openList(page);
    await expect(rows(page)).toHaveCount(4);
    await expect(rows(page).filter({ hasText: "000004" })).toContainText("Waiting for approval");
    await expect(rows(page).filter({ hasText: "000003" })).toContainText("Approved");
    await expect(rows(page).filter({ hasText: "000002" })).toContainText("Rejected");
    await expect(rows(page).filter({ hasText: "000001" })).toContainText("Cancelled");
    await expect(page.getByText("Someone else must approve it. Stock changes only when they do.").first()).toBeVisible();

    await page.getByRole("radio", { name: "Waiting for approval" }).click();
    await expect(rows(page)).toHaveCount(1);
    await page.getByRole("radio", { name: "All" }).click();

    const search = page.getByTestId("adjustment-search");
    await search.fill("s");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await search.fill("shelf");
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page)).toContainText("000003");
    await search.fill("zzzz");
    await expect(page.getByText("No adjustments match.")).toBeVisible();
    await search.press("Escape");
    await expect(rows(page)).toHaveCount(4);
  });

  test("an approved adjustment's drawer shows before and after; Esc closes it", async ({ page }) => {
    await signUpThroughForm(page);
    await openList(page);
    await rows(page).filter({ hasText: "000003" }).getByRole("button").click();
    await expect(drawer(page).getByTestId("adjustment-docno")).toHaveText("ADJ/26-27/000003");
    await expect(drawer(page).getByTestId("adjustment-line")).toHaveCount(1);
    await expect(drawer(page).getByTestId("adjustment-before-after")).toHaveText("On hand 32 before, 30 after");
    await expect(drawer(page).getByTestId("adjustment-decision-note")).toContainText("Checked on the shelf");
    await expect(drawer(page).getByTestId("adjustment-actions")).toBeHidden();
    await page.keyboard.press("Escape");
    await expect(drawer(page)).toBeHidden();
  });
});

test.describe("stock adjustments: deciding", () => {
  test("the owner approves someone else's adjustment and the stock moves", async ({ page }) => {
    await signUpThroughForm(page);
    await openList(page);
    await rows(page).filter({ hasText: "000004" }).getByRole("button").click();
    await expect(drawer(page)).toContainText("Waiting for approval");
    await expect(drawer(page)).toContainText("Someone else must approve it");
    await expect(drawer(page).getByTestId("adjustment-cancel")).toBeHidden(); // only the writer can cancel
    await drawer(page).getByTestId("adjustment-approve").click();
    await page.getByTestId("decision-note").fill("Looks right");
    await page.getByTestId("decision-confirm").click();
    await expect(drawer(page)).toBeHidden();
    await expect(rows(page).filter({ hasText: "000004" })).toContainText("Approved");

    await rows(page).filter({ hasText: "000004" }).getByRole("button").click();
    const lines = drawer(page).getByTestId("adjustment-before-after");
    await expect(lines.nth(0)).toHaveText("On hand 40 before, 35 after");
    await expect(lines.nth(1)).toHaveText("On hand 15 before, 0 after");
  });

  test("rejecting needs a reason", async ({ page }) => {
    await signUpThroughForm(page);
    await openList(page);
    await rows(page).filter({ hasText: "000004" }).getByRole("button").click();
    await drawer(page).getByTestId("adjustment-reject").click();
    await page.getByTestId("decision-confirm").click();
    await expect(page.getByText("Give a note of 3 to 200 characters.")).toBeVisible();
    await page.getByTestId("decision-note").fill("Please count again");
    await expect(page.getByText("18 of 200")).toBeVisible();
    await page.getByTestId("decision-confirm").click();
    await expect(rows(page).filter({ hasText: "000004" })).toContainText("Rejected");
    await rows(page).filter({ hasText: "000004" }).getByRole("button").click();
    await expect(drawer(page).getByTestId("adjustment-decision-note")).toContainText("Please count again");
  });

  test("a stale version offers Reload; stock that is gone is named by batch", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.adjustments", "conflict"));
    await openList(page);
    await rows(page).filter({ hasText: "000004" }).getByRole("button").click();
    await drawer(page).getByTestId("adjustment-approve").click();
    await page.getByTestId("decision-confirm").click();
    await expect(drawer(page).getByText("Someone else changed this adjustment just now. Reload to see where it stands.")).toBeVisible();
    await expect(drawer(page).getByRole("button", { name: "Reload" })).toBeVisible();

    await page.evaluate(() => sessionStorage.setItem("meno.mock.adjustments", "stale-stock"));
    await drawer(page).getByRole("button", { name: "Reload" }).click();
    await drawer(page).getByTestId("adjustment-approve").click();
    await page.getByTestId("decision-confirm").click();
    await expect(drawer(page).getByText(/Batch PCM-B2 no longer has enough stock/)).toBeVisible();
  });
});

test.describe("stock adjustments: writing one", () => {
  test("write one with the keyboard, send it for approval, then cancel it as its writer", async ({ page }) => {
    await signUpThroughForm(page);
    await openList(page);
    await startAdjustment(page, { reason: "Damaged", note: "Box crushed in the storeroom", search: "para", qty: "-3" });
    await expect(page.getByTestId("adjustment-branch-rule")).toContainText("This adjustment is for Main shop");
    await page.getByRole("button", { name: "Send for approval" }).click();

    await expect(page).toHaveURL(/\/inventory\/adjustments\/$/);
    const mine = rows(page).filter({ hasText: "000005" });
    await expect(mine).toContainText("Waiting for approval");
    await expect(mine).toContainText("Test Owner");
    await mine.getByRole("button").click();
    await expect(drawer(page).getByTestId("adjustment-line")).toContainText("−3");
    await expect(drawer(page)).toContainText("You wrote this one, so another person has to decide it.");
    await expect(drawer(page).getByTestId("adjustment-approve")).toBeHidden(); // never your own
    await drawer(page).getByTestId("adjustment-cancel").click();
    await page.getByTestId("confirm-action").click();
    await expect(rows(page).filter({ hasText: "000005" })).toContainText("Cancelled");
  });

  test("an empty form says what is missing; the checks name the problem before it is sent", async ({ page }) => {
    await signUpThroughForm(page);
    await openList(page);
    await page.getByTestId("new-adjustment").click();
    await page.getByRole("button", { name: "Send for approval" }).click();
    await expect(page.getByText("Choose a reason.")).toBeVisible();
    await expect(page.getByText("Give a note of 3 to 200 characters.")).toBeVisible();
    await expect(page.getByTestId("adjustment-lines-error")).toHaveText("Add at least one batch.");

    // Reason "Damaged" takes stock out: a positive number is refused, and so is more than is on hand.
    await page.getByRole("combobox", { name: /Reason/ }).click();
    await page.getByRole("option", { name: "Damaged" }).click();
    await expect(page.getByText("This reason takes stock out: enter a negative number, like -3.")).toBeVisible();
    await page.getByTestId("adjustment-note").fill("Leaked syrup");
    await pickBatch(page, "PCM-B2");
    await expect(page.getByTestId("adjustment-qty")).toBeFocused();
    await page.keyboard.type("5");
    await page.getByRole("button", { name: "Send for approval" }).click();
    await expect(page.getByText("This reason takes stock out: use a negative number.")).toBeVisible();
    await page.getByTestId("adjustment-qty").fill("-50");
    await page.getByRole("button", { name: "Send for approval" }).click();
    await expect(page.getByText("Only 40 on hand in this batch.")).toBeVisible();
    await page.getByTestId("adjustment-qty").fill("abc");
    await page.getByRole("button", { name: "Send for approval" }).click();
    await expect(page.getByText("Use a number with up to 4 decimals, like -3 or 12.5.")).toBeVisible();
  });

  test("one branch only: after the first batch the picker lists that branch, and a batch can't be added twice", async ({ page }) => {
    await signUpThroughForm(page);
    await openList(page);
    await page.getByTestId("new-adjustment").click();
    await expect(page.getByTestId("adjustment-branch-rule")).toContainText("The first batch you add decides the branch.");
    await page.getByTestId("batch-search").fill("vitamin");
    await expect(page.getByTestId("batch-option")).toContainText("Anna Nagar shop");
    await pickBatch(page, "PCM-A1");
    await expect(page.getByTestId("adjustment-qty")).toBeFocused();
    await page.keyboard.type("-1");
    await page.getByTestId("batch-search").fill("vitamin");
    await expect(page.getByText("No batch matches.")).toBeVisible();
    await page.getByTestId("batch-search").fill("para");
    await expect(page.getByTestId("batch-option")).toHaveCount(4);
    await expect(page.getByTestId("batch-option").filter({ hasText: "PCM-A1" })).toBeDisabled();
    await expect(page.getByTestId("batch-option").filter({ hasText: "PCM-A1" })).toContainText("Already on the list");
  });

  test("Enter on the last line goes back to the batch search; Ctrl+Delete removes a line", async ({ page }) => {
    await signUpThroughForm(page);
    await openList(page);
    await page.getByTestId("new-adjustment").click();
    await pickBatch(page, "PCM-A1");
    await expect(page.getByTestId("adjustment-qty")).toBeFocused();
    await page.keyboard.type("-1");
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("batch-search")).toBeFocused();
    await pickBatch(page, "PCM-B2");
    await expect(page.getByTestId("adjustment-new-line")).toHaveCount(2);
    await page.keyboard.type("-2");
    await page.keyboard.press("Control+Delete");
    await expect(page.getByTestId("adjustment-new-line")).toHaveCount(1);
  });

  test("the API's problems are said in words: no number series, no open year", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.adjustments", "no-series"));
    await openList(page);
    await startAdjustment(page, { reason: "Damaged", note: "Broken vial", search: "PCM-A1", qty: "-1" });
    await page.getByRole("button", { name: "Send for approval" }).click();
    await expect(page.getByText("No adjustment number series is set up for this branch. Ask the owner to add one in Number series.")).toBeVisible();

    await page.evaluate(() => sessionStorage.setItem("meno.mock.adjustments", "fy-closed"));
    await page.getByRole("button", { name: "Send for approval" }).click();
    await expect(page.getByText("No financial year is open for this branch today.")).toBeVisible();
  });

  test("a second person approves what the first wrote (the 'other' switch)", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.adjustments", "other"));
    await openList(page);
    await startAdjustment(page, { reason: "Count correction", note: "Recount of the shelf", search: "CET-77", qty: "-2" });
    await page.getByRole("button", { name: "Send for approval" }).click();
    const row = rows(page).filter({ hasText: "000005" });
    await expect(row).toContainText("Priya Pharmacist");
    await row.getByRole("button").click();
    await expect(drawer(page).getByTestId("adjustment-cancel")).toBeHidden();
    await drawer(page).getByTestId("adjustment-approve").click();
    await page.getByTestId("decision-confirm").click();
    await expect(rows(page).filter({ hasText: "000005" })).toContainText("Approved");
  });

  test("the keyboard opens an adjustment: Tab to a row, Enter opens the drawer", async ({ page }) => {
    await signUpThroughForm(page);
    await openList(page);
    const row = rows(page).filter({ hasText: "000002" }).getByRole("button");
    await row.focus();
    await page.keyboard.press("Enter");
    await expect(drawer(page).getByTestId("adjustment-docno")).toHaveText("ADJ/26-27/000002");
  });
});

test.describe("stock adjustments: failures and permissions", () => {
  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.adjustments", "error"));
    await page.goto("/inventory/adjustments/");
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.adjustments"));
    await page.getByRole("button", { name: "Try again" }).click();
    await expect(page.getByTestId("adjustment-list")).toBeVisible();
  });

  test("a person without the permission gets a friendly notice, on the list and on the new page", async ({ page }) => {
    await signUpThroughForm(page);
    await joinWithoutPermissions(page);
    await page.goto("/inventory/adjustments/");
    await expect(page.getByText("You don’t have permission to see stock adjustments.")).toBeVisible();
    await expect(page.getByTestId("adjustment-list")).toBeHidden();
    await expect(page.getByTestId("new-adjustment")).toBeHidden();
    await page.goto("/inventory/adjustments/new/");
    await expect(page.getByText("You don’t have permission to write stock adjustments.")).toBeVisible();
    await expect(page.getByTestId("adjustment-form")).toBeHidden();
  });
});
