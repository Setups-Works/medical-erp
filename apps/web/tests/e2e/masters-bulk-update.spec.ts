import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Master bulk update (PLT-25) on the MSW mocks, synthetic medicines only. The owner picks medicines, ticks a field,
 * previews and applies from the keyboard; is told when nothing would change; sends a bigger update for approval and (as
 * another owner, via the mock switch) approves or rejects it; sees the "selection changed" message; and a person without
 * the permission gets a notice. Switches: sessionStorage "meno.mock.bulk" = approval | other-creator | conflict (comma separated to combine).
 */
const setSwitch = (page: Page, value: string) => page.evaluate((v) => sessionStorage.setItem("meno.mock.bulk", v), value);

async function openPage(page: Page) {
  await signUpThroughForm(page);
  await page.goto("/masters/bulk-update/");
  await expect(page.getByRole("heading", { name: "Master bulk update" })).toBeVisible();
}

async function pickTablets(page: Page) {
  await page.getByRole("combobox", { name: "Dosage form" }).click();
  await page.getByRole("option", { name: "Tablet", exact: true }).click();
}

test.describe("master bulk update", () => {
  test("owner filters, changes, previews and applies from the keyboard", async ({ page }) => {
    await openPage(page);
    await expect(page.getByTestId("bulk-rules")).toContainText("Only HSN code, brand, dosage form, category and maximum discount");
    await expect(page.getByTestId("bulk-elsewhere").getByRole("link", { name: "Reorder level" })).toHaveAttribute("href", /inventory\/low-stock/);
    await expect(page.getByTestId("bulk-jobs")).toContainText("No bulk updates yet.");

    // Nothing ticked yet: the form says so and the Apply button is off.
    await expect(page.getByTestId("bulk-apply")).toBeDisabled();
    await page.getByTestId("bulk-preview-button").click();
    await expect(page.getByTestId("bulk-no-field")).toContainText("Choose at least one field to change.");

    await pickTablets(page);
    await page.getByTestId("bulk-use-hsnCode").check();
    await page.getByTestId("bulk-value-hsnCode").fill("12");
    await page.getByTestId("bulk-value-hsnCode").press("Enter");
    await expect(page.getByText("HSN codes have 4, 6 or 8 digits.")).toBeVisible();

    await page.getByTestId("bulk-value-hsnCode").fill("30049099");
    await page.getByTestId("bulk-value-hsnCode").press("Enter");
    await expect(page.getByTestId("bulk-summary")).toContainText("4 medicines will change");
    await expect(page.getByTestId("bulk-sample").getByRole("listitem")).toHaveCount(4);
    await expect(page.getByTestId("bulk-sample")).toContainText("Not set");
    await expect(page.getByTestId("bulk-sample")).toContainText("30049099");

    // Changing the field makes the preview stale; Apply waits for a new one.
    await page.getByTestId("bulk-value-hsnCode").fill("3004");
    await expect(page.getByTestId("bulk-apply")).toBeDisabled();
    await expect(page.getByText("Preview again to apply.")).toBeVisible();
    await page.getByTestId("bulk-value-hsnCode").press("Enter");
    await expect(page.getByTestId("bulk-summary")).toContainText("4 medicines will change");

    await page.getByTestId("bulk-apply").focus();
    await page.keyboard.press("Enter");
    const dialog = page.getByRole("dialog");
    await expect(dialog).toContainText("Apply to 4 medicines?");
    await page.keyboard.press("Escape");
    await expect(dialog).toBeHidden();
    await page.getByTestId("bulk-apply").click();
    await dialog.getByTestId("confirm-action").click();

    await expect(page.getByTestId("bulk-notice")).toContainText("BU-000001 applied: 4 medicines changed.");
    await expect(page.getByTestId("bulk-job-status").first()).toHaveText("Applied");
    await expect(page.getByTestId("bulk-job-list")).toContainText("HSN code: 3004");

    // The same change again: nothing to change.
    await page.getByTestId("bulk-preview-button").click();
    await expect(page.getByTestId("bulk-summary")).toContainText("0 medicines will change");
    await expect(page.getByTestId("bulk-summary")).toContainText("4 already have these values");
    await expect(page.getByTestId("bulk-apply")).toBeDisabled();
  });

  test("a maximum discount is checked and applied; the category can be cleared", async ({ page }) => {
    await openPage(page);
    await pickTablets(page);
    await page.getByTestId("bulk-use-maxDiscountPct").check();
    await page.getByTestId("bulk-value-maxDiscountPct").fill("120");
    await page.getByTestId("bulk-preview-button").click();
    await expect(page.getByText("Enter 0 to 100, with up to 2 decimals.")).toBeVisible();
    await page.getByTestId("bulk-value-maxDiscountPct").fill("12.5");
    await page.getByTestId("bulk-use-category").check();
    await expect(page.getByRole("combobox", { name: /New Category/ })).toContainText("No category");
    await page.getByTestId("bulk-preview-button").click();
    await expect(page.getByTestId("bulk-summary")).toContainText("4 medicines will change");
    await expect(page.getByTestId("bulk-sample")).toContainText("12.5");
    await page.getByTestId("bulk-apply").click();
    await page.getByRole("dialog").getByTestId("confirm-action").click();
    await expect(page.getByTestId("bulk-notice")).toContainText("4 medicines changed.");
    await expect(page.getByTestId("bulk-job-list")).toContainText("Maximum discount %: 12.5");
  });

  test("a bigger update waits for another owner; the creator cannot approve it", async ({ page }) => {
    await openPage(page);
    await setSwitch(page, "approval");
    await pickTablets(page);
    await page.getByTestId("bulk-use-brand").check();
    await page.getByTestId("bulk-value-brand").fill("Acme Care");
    await page.getByTestId("bulk-preview-button").click();
    await expect(page.getByText("Needs approval by another owner because more than 1 medicines change")).toBeVisible();
    await expect(page.getByTestId("bulk-apply")).toHaveText("Send for approval");
    await page.getByTestId("bulk-apply").click();
    await expect(page.getByRole("dialog")).toContainText("Send 4 medicines for approval?");
    await page.getByRole("dialog").getByTestId("confirm-action").click();

    await expect(page.getByTestId("bulk-notice")).toContainText("BU-000001 is waiting for approval");
    const job = page.getByTestId("bulk-job").first();
    await expect(job.getByTestId("bulk-job-status")).toHaveText("Waiting for approval");
    // Your own update: no Approve button.
    await expect(job.getByTestId("bulk-waiting-other")).toHaveText("Waiting for another owner");
    await expect(job.getByTestId("bulk-approve")).toBeHidden();
  });

  test("another owner's update can be rejected with a reason, or approved", async ({ page }) => {
    await openPage(page);
    await setSwitch(page, "approval,other-creator");
    await pickTablets(page);
    await page.getByTestId("bulk-use-brand").check();
    await page.getByTestId("bulk-value-brand").fill("Acme Care");
    await page.getByTestId("bulk-preview-button").click();
    await page.getByTestId("bulk-apply").click();
    await page.getByRole("dialog").getByTestId("confirm-action").click();
    await expect(page.getByTestId("bulk-job-status").first()).toHaveText("Waiting for approval");
    await expect(page.getByTestId("bulk-job").first()).toContainText("Started by Another Owner");

    await page.getByTestId("bulk-reject").click();
    const dialog = page.getByTestId("reject-dialog");
    await expect(dialog.getByText("0/200")).toBeVisible();
    await dialog.getByTestId("reject-reason").fill("Wrong brand");
    await expect(dialog.getByText("11/200")).toBeVisible();
    await dialog.getByTestId("reject-reason").press("Enter");
    await expect(page.getByTestId("bulk-job-message")).toContainText("BU-000001 rejected");
    await expect(page.getByTestId("bulk-job").first().getByTestId("bulk-job-status")).toHaveText("Rejected");
    await expect(page.getByTestId("bulk-job").first()).toContainText("Reason: Wrong brand");

    // A new one, approved.
    await page.getByTestId("bulk-preview-button").click();
    await page.getByTestId("bulk-apply").click();
    await page.getByRole("dialog").getByTestId("confirm-action").click();
    await expect(page.getByTestId("bulk-job-status").first()).toHaveText("Waiting for approval");
    await page.getByTestId("bulk-approve").click();
    await page.getByRole("dialog").getByTestId("confirm-action").click();
    await expect(page.getByTestId("bulk-job-message")).toContainText("BU-000002 applied: 4 medicines changed.");
    await expect(page.getByTestId("bulk-job").first().getByTestId("bulk-job-status")).toHaveText("Applied");
  });

  test("tells the person when the medicines changed since the preview", async ({ page }) => {
    await openPage(page);
    await pickTablets(page);
    await page.getByTestId("bulk-use-brand").check();
    await page.getByTestId("bulk-value-brand").fill("Acme Care");
    await page.getByTestId("bulk-preview-button").click();
    await expect(page.getByTestId("bulk-summary")).toContainText("4 medicines will change");
    await setSwitch(page, "conflict");
    await page.getByTestId("bulk-apply").click();
    await page.getByRole("dialog").getByTestId("confirm-action").click();
    await expect(page.getByTestId("bulk-problem")).toHaveText("The medicines changed since the preview. Preview again.");
    await expect(page.getByTestId("bulk-summary")).toBeHidden();
    await expect(page.getByTestId("bulk-apply")).toBeDisabled();
  });

  test("warns when too many medicines match", async ({ page }) => {
    await openPage(page);
    await setSwitch(page, "too-many");
    await page.getByTestId("bulk-use-brand").check();
    await page.getByTestId("bulk-value-brand").fill("Acme Care");
    await page.getByTestId("bulk-preview-button").click();
    await expect(page.getByTestId("bulk-problem")).toContainText("Narrow the filters");
    await expect(page.getByTestId("bulk-apply")).toBeDisabled();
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
    await page.goto("/masters/bulk-update/");
    await expect(page.getByText("You don’t have permission to change many medicines at once.")).toBeVisible();
    await expect(page.getByTestId("bulk-form")).toBeHidden();
  });
});
