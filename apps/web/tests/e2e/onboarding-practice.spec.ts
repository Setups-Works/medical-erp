import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * /onboarding/practice (AUT-12) on the MSW mocks: start, the guided tour with every step blocked (no module exists yet),
 * the honest "not built" note, a step that is available, end with a confirm, start again, an error with Try again and the
 * no-permission notice. Only the session and the tour list are real in the API; no sample data. Fake data only.
 */
async function openPractice(page: Page) {
  await page.goto("/onboarding/practice/");
  await expect(page.getByRole("heading", { level: 1, name: "Practice" })).toBeVisible();
}

const steps = (page: Page) => page.getByTestId("tour-step");
const status = (page: Page) => page.getByTestId("practice-status");

test.describe("practice step", () => {
  test("not started: says plainly what is not built and lists the tour as unavailable", async ({ page }) => {
    await signUpThroughForm(page);
    await openPractice(page);
    await expect(status(page)).toHaveAttribute("data-status", "NOT_STARTED");
    await expect(page.getByText("Not started", { exact: true })).toBeVisible();
    await expect(page.getByTestId("practice-not-built")).toContainText("come with billing and purchase (not built yet)");
    await expect(page.getByTestId("practice-not-built")).toContainText("Nothing practice-related is added to your real data");

    await expect(steps(page)).toHaveCount(4);
    await expect(steps(page).nth(0)).toContainText("Make a purchase");
    await expect(steps(page).nth(0)).toContainText("Not available yet: needs purchase");
    await expect(steps(page).nth(1)).toContainText("Bill at the counter with F2, F9, F10");
    await expect(steps(page).nth(2)).toContainText("Return an item");
    await expect(steps(page).nth(3)).toContainText("See the day book");
    await expect(page.getByRole("button", { name: /Mark .* done/ })).toHaveCount(0);
    await expect(page.getByTestId("practice-end")).toBeHidden();
  });

  test("start, tour stays blocked, end with a confirm, start again", async ({ page }) => {
    await signUpThroughForm(page);
    await openPractice(page);

    await page.getByTestId("practice-start").click();
    await expect(page.getByText("Practice is on")).toBeVisible();
    await expect(status(page)).toHaveAttribute("data-status", "ACTIVE");
    await expect(status(page)).toContainText("Started");
    await expect(page.getByTestId("practice-start")).toBeHidden();
    await expect(page.getByRole("button", { name: /Mark .* done/ })).toHaveCount(0);
    await expect(steps(page).nth(1)).toHaveAttribute("data-state", "blocked");

    // End asks first; Cancel keeps practice on.
    await page.getByTestId("practice-end").click();
    const dialog = page.getByRole("dialog", { name: "End practice?" });
    await expect(dialog).toContainText("Nothing else is cleared");
    await dialog.getByRole("button", { name: "Cancel" }).click();
    await expect(status(page)).toHaveAttribute("data-status", "ACTIVE");

    await page.getByTestId("practice-end").click();
    await page.getByRole("dialog", { name: "End practice?" }).getByRole("button", { name: "End practice" }).click();
    await expect(page.getByText("Practice ended")).toBeVisible();
    await expect(status(page)).toContainText("Ended");
    await expect(page.getByText("Saved", { exact: true })).toBeVisible(); // the checklist marks the Practice step done

    await page.getByTestId("practice-start").click();
    await expect(page.getByText("Practice is on")).toBeVisible();
  });

  test("a step whose module exists can be marked done, once", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.practice", "available"));
    await openPractice(page);
    await expect(steps(page).nth(3)).toHaveAttribute("data-state", "ready");
    await expect(page.getByRole("button", { name: /Mark .* done/ })).toHaveCount(0); // practice is not on yet

    await page.getByTestId("practice-start").click();
    await page.getByRole("button", { name: "Mark See the day book done" }).click();
    await expect(steps(page).nth(3)).toHaveAttribute("data-state", "done");
    await expect(steps(page).nth(3)).toContainText("Done");
    await expect(page.getByText("1 of 4 done")).toBeVisible();
    await expect(page.getByRole("button", { name: /Mark .* done/ })).toHaveCount(0);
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
