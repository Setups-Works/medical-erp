import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Banned and recalled drugs happy path (CAT-12, CMP-06) on the MSW mocks: the list starts empty, the page says it is kept
 * by the pharmacy and not enforced yet, the owner records a recall, finds it by search and tab, and lifts it with a note.
 * Runs on the counter PC and the phone project (no sideways scrolling). Entries are synthetic.
 */
test.describe("banned and recalled drugs", () => {
  test("owner records, finds and lifts an entry", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/compliance/banned-drugs/");
    await expect(page.getByRole("heading", { name: "Banned & recalled drugs" })).toBeVisible();

    // Honest about what this is: nothing shipped, nothing enforced.
    const notices = page.getByTestId("banned-notices");
    await expect(notices).toContainText("This list is kept by your pharmacy from official CDSCO and gazette notices. Marunthagam does not supply or update it.");
    await expect(notices).toContainText("Not enforced yet: billing and purchase do not check this list until they are built.");
    await expect(page.getByTestId("banned-list")).toContainText("No banned or recalled drugs recorded.");
    await expect(page.getByTestId("banned-tab-active")).toHaveText("Active (0)");

    // The form checks what the API checks; a batch is asked only for a recall.
    await page.getByTestId("banned-add").click();
    const dialog = page.getByTestId("banned-dialog");
    await expect(dialog.getByTestId("banned-batch")).toHaveCount(0);
    await page.getByTestId("banned-save").click();
    await expect(dialog.getByText("Choose banned or recalled.")).toBeVisible();
    await expect(dialog.getByText("Enter what is banned or recalled.")).toBeVisible();
    await expect(dialog.getByText("Enter the gazette or notice number.")).toBeVisible();

    await dialog.getByRole("radio", { name: "Recalled" }).click();
    await page.getByTestId("banned-title").fill("Test Syrup recall");
    await expect(dialog.getByTestId("banned-batch")).toBeVisible();
    await dialog.getByTestId("banned-batch").fill("TEST-B7");
    await page.getByTestId("banned-reference").fill("TEST-NOTICE-22");
    await page.getByTestId("banned-save").click();
    await expect(dialog).toBeHidden();

    await expect(page.getByTestId("banned-list")).toContainText("Test Syrup recall");
    await expect(page.getByTestId("banned-list")).toContainText("Recalled");
    await expect(page.getByTestId("banned-tab-active")).toHaveText("Active (1)");
    await expect(page.getByTestId("banned-tab-all")).toHaveText("All (1)");

    // Search and the kind filter.
    await page.getByTestId("banned-search").fill("test-b7");
    await expect(page.getByTestId("banned-list")).toContainText("Test Syrup recall");
    await page.getByTestId("banned-search").fill("zzz");
    await expect(page.getByTestId("banned-list")).toContainText("No entries match.");
    await page.getByTestId("banned-search").fill("");
    await page.getByRole("radio", { name: "Banned" }).click();
    await expect(page.getByTestId("banned-list")).toContainText("No entries match.");
    await page.getByRole("radio", { name: "All kinds" }).click();

    // Open it and lift it: the confirmation says what happens; Cancel keeps it active.
    await page.getByTestId("banned-list").getByText("Test Syrup recall").click();
    const details = page.getByTestId("banned-details");
    await expect(details).toContainText("TEST-NOTICE-22");
    await expect(details).toContainText("Batch TEST-B7");
    await page.getByTestId("banned-lift").click();
    const lift = page.getByTestId("banned-lift-dialog");
    await expect(lift).toContainText("It can't be edited or reopened afterwards.");
    await page.getByTestId("banned-lift-confirm").click();
    await expect(lift.getByText("Write a note of 3 to 200 characters.")).toBeVisible();
    await page.getByTestId("banned-lift-cancel").click();
    await expect(lift).toBeHidden();
    await page.getByTestId("banned-lift").click();
    await page.getByTestId("banned-lift-note").fill("Notice withdrawn");
    await page.getByTestId("banned-lift-confirm").click();
    await expect(lift).toBeHidden();
    await expect(page.getByTestId("banned-details")).toContainText("Notice withdrawn");
    await expect(page.getByTestId("banned-lift")).toHaveCount(0);
    await page.keyboard.press("Escape");

    await expect(page.getByTestId("banned-tab-active")).toHaveText("Active (0)");
    await expect(page.getByTestId("banned-tab-lifted")).toHaveText("Lifted (1)");
    await page.getByTestId("banned-tab-lifted").click();
    await expect(page.getByTestId("banned-list")).toContainText("Test Syrup recall");

    // No sideways scrolling at the page level on any screen size.
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(overflow).toBeLessThanOrEqual(0);

    await page.getByRole("heading", { name: "Banned & recalled drugs" }).click();
    await page.keyboard.press("/");
    await expect(page.getByTestId("banned-search")).toBeFocused();
  });

  test("a failed list can be retried", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/compliance/banned-drugs/");
    await expect(page.getByTestId("banned-list")).toBeVisible();
    await page.evaluate(() => sessionStorage.setItem("meno.mock.banned", "error"));
    await page.reload();
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible();
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.banned"));
    await page.getByRole("button", { name: "Try again" }).click();
    await expect(page.getByTestId("banned-list")).toContainText("No banned or recalled drugs recorded.");
  });
});
