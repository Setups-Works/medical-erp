import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * /onboarding/practice (AUT-12) on the MSW mocks: start, open a step in the practice company, the practice
 * bar with the tour and the way out, a reload that stays in practice, end with a confirm, start again, an error with Try
 * again and the no-permission notice. The mocks have no second company: only the bar and the tour differ. Fake data only.
 */
async function openPractice(page: Page) {
  await page.goto("/onboarding/practice/");
  await expect(page.getByRole("heading", { level: 1, name: "Practice" })).toBeVisible();
}

const steps = (page: Page) => page.getByTestId("tour-step");
const status = (page: Page) => page.getByTestId("practice-status");

test.describe("practice step", () => {
  test("not started: explains the practice company and lists the tour, nothing to open yet", async ({ page }) => {
    await signUpThroughForm(page);
    await openPractice(page);
    await expect(status(page)).toHaveAttribute("data-status", "NOT_STARTED");
    await expect(page.getByTestId("practice-company")).toContainText("PRACTICE - NOT A TAX INVOICE");
    await expect(steps(page)).toHaveCount(4);
    await expect(steps(page).nth(0)).toContainText("Make a purchase");
    await expect(steps(page).nth(1)).toContainText("Bill at the counter with F2, F9, F10");
    await expect(steps(page).nth(2)).toContainText("Return an item");
    await expect(steps(page).nth(3)).toContainText("See the day book");
    await expect(page.getByText("Not available yet")).toHaveCount(0);
    await expect(page.getByRole("button", { name: /^Open / })).toHaveCount(0);
  });

  test("open a step, tick the day book by looking at it, reload, leave", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.practice", "billed"));
    await openPractice(page);
    await page.getByTestId("practice-start").click();
    await expect(status(page)).toHaveAttribute("data-status", "ACTIVE");
    await expect(page.getByTestId("practice-bar")).toHaveCount(0); // still the real business

    await page.getByRole("button", { name: "Open See the day book" }).click();
    await expect(page).toHaveURL(/\/finance\/day-book\/$/);
    const bar = page.getByTestId("practice-bar");
    await expect(bar).toContainText("Nothing here is real");
    await expect(page.getByTestId("practice-step-BILL")).toHaveAttribute("data-done", "true");
    await expect(page.getByTestId("practice-step-DAY_BOOK")).toHaveAttribute("data-done", "true");
    await expect(page.getByTestId("practice-step-RETURN")).toHaveAttribute("data-done", "false");

    await page.reload();
    await expect(bar).toBeVisible();
    // The mock business has two branches and practice keeps its own choice, so a fresh load asks which one.
    await page.getByTestId("branch-picker").getByRole("button", { name: "All branches" }).click();
    await page.getByTestId("practice-leave").click();
    await expect(page).toHaveURL(/\/onboarding\/practice\/$/);
    await expect(page.getByText("3 of 4 done")).toBeVisible();
    await expect(page.getByTestId("practice-bar")).toHaveCount(0);
  });

  test("end with a confirm, start again", async ({ page }) => {
    await signUpThroughForm(page);
    await openPractice(page);
    await page.getByTestId("practice-start").click();
    await expect(status(page)).toHaveAttribute("data-status", "ACTIVE");
    await expect(status(page)).toContainText("Started");
    await expect(page.getByTestId("practice-start")).toBeHidden();

    // End asks first; Cancel keeps practice on.
    await page.getByTestId("practice-end").click();
    const dialog = page.getByRole("dialog", { name: "End practice?" });
    await expect(dialog).toContainText("can't be opened again");
    await dialog.getByRole("button", { name: "Cancel" }).click();
    await expect(status(page)).toHaveAttribute("data-status", "ACTIVE");

    await page.getByTestId("practice-end").click();
    await dialog.getByRole("button", { name: "End practice" }).click();
    await expect(page.getByText("Practice ended")).toBeVisible();
    await expect(page.getByText("Saved", { exact: true })).toBeVisible(); // the checklist marks the Practice step done

    await page.getByTestId("practice-start").click();
    await expect(page.getByText("Practice is on")).toBeVisible();
  });

  test("skip for now moves on, and a failed load offers Try again", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.practice", "error"));
    await openPractice(page);
    await expect(page.getByText("Something went wrong on our side")).toBeVisible();
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.practice"));
    await page.getByRole("button", { name: "Try again" }).click();
    await expect(steps(page)).toHaveCount(4);

    await page.getByTestId("practice-skip").click();
    await expect(page).toHaveURL(/\/onboarding\/business\/$/); // the next step still to do
  });

  test("a person who may only look cannot start, and one without permission gets a notice", async ({ page }) => {
    await signUpThroughForm(page);
    // The invited staff member is a billing operator: may look at practice, not change it.
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/onboarding/practice/");
    await expect(steps(page)).toHaveCount(4);
    await expect(page.getByTestId("practice-start")).toBeHidden();
    await expect(page.getByTestId("practice-end")).toBeHidden();

    await page.evaluate(() => sessionStorage.setItem("meno.mock.practice", "noaccess"));
    await page.goto("/onboarding/practice/");
    await expect(page.getByText("You don’t have permission to see practice mode.")).toBeVisible();
    await expect(page.getByTestId("tour-list")).toBeHidden();
  });
});
