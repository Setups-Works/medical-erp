import { expect, test, type Page } from "@playwright/test";

/**
 * /platform/onboarding (PLT-28) on the MSW mocks: Marunthagam staff see where businesses are, filter to the stuck ones, assign a
 * helper and send one reminder. Runs on the counter-pc and phone projects. Fake data only.
 */
async function signIn(page: Page) {
  await page.goto("/platform/onboarding/");
  await expect(page).toHaveURL(/\/platform\/login\/\?next=/);
  await page.getByTestId("platform-login-email").fill("admin@meno.test");
  await page.getByTestId("platform-login-password").fill("platform-pass-12");
  await page.getByTestId("platform-login-submit").click();
  await expect(page).toHaveURL(/\/platform\/onboarding\/$/);
  await expect(page.getByRole("heading", { level: 1, name: "Onboarding pipeline" })).toBeVisible();
}

test.describe("onboarding pipeline", () => {
  test("a set-up call gets a helper and a time, then is finished", async ({ page }) => {
    await signIn(page);
    const row = page.getByTestId("help-call-row");
    await expect(row).toContainText("Lakeside Medicals");
    await expect(row).toContainText("Waiting");
    await page.getByTestId("help-call-handle").click();
    await page.getByTestId("help-call-schedule").click();
    await expect(page.getByText("Choose a helper.")).toBeVisible();
    await expect(page.getByText("Pick a time.")).toBeVisible();
    await page.getByRole("combobox", { name: "Who calls" }).click();
    await page.getByRole("option").first().click();
    await page.getByTestId("help-call-time").fill("15:30");
    await page.getByTestId("help-call-schedule").click();
    await expect(page.getByText("The owner is emailed at o***@shop.test.")).toBeVisible();
    await expect(page.getByTestId("help-call-when")).toContainText("3:30");
    await page.getByTestId("help-call-outcome").fill("Went through the licences step");
    await page.getByTestId("help-call-close").click();
    await expect(page.getByText("Nobody is waiting for a call.")).toBeVisible();
    await page.getByRole("radio", { name: "Finished" }).click();
    await expect(row).toContainText("Went through the licences step");
  });

  test("shows the funnel, the steps and who is stuck", async ({ page }) => {
    await signIn(page);
    await expect(page.getByTestId("funnel-SIGNED_UP")).toContainText("4 · 100%");
    await expect(page.getByTestId("funnel-FIRST_BILLS")).toContainText("1 · 25%");
    await page.getByRole("radio", { name: "30 days" }).click();
    await expect(page.getByTestId("funnel-SIGNED_UP")).toContainText("3 · 100%");

    // Longest without a move first; the finished business is only under its own step.
    await expect(page.getByTestId("pipeline-row")).toHaveCount(3);
    const first = page.getByTestId("pipeline-row").first();
    await expect(first).toContainText("Lakeside Medicals");
    await expect(first).toContainText("Stuck");
    await expect(first).toContainText("12 days here · 2 of 6 steps");
    await expect(first).toContainText("4 days of trial left");

    // By keyboard: choose a step, choose it again to see everyone.
    await page.getByTestId("stage-FIRST_BILLS").focus();
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("pipeline-row")).toHaveCount(1);
    await expect(page.getByTestId("pipeline-row")).toContainText("Market Drug House");
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("pipeline-row")).toHaveCount(3);

    // The search box stays inside its column, so the filter beside it can be used.
    await page.getByRole("combobox", { name: "Helper" }).click();
    await page.getByRole("option", { name: "Nobody yet" }).click();
    await expect(page.getByTestId("pipeline-row")).toHaveCount(3);
    const search = await page.getByTestId("pipeline-search").boundingBox();
    const helper = await page.getByRole("combobox", { name: "Helper" }).boundingBox();
    expect(search!.x + search!.width).toBeLessThanOrEqual(helper!.x);

    await page.getByTestId("pipeline-search").fill("nothing like this");
    await expect(page.getByText("No business matches.")).toBeVisible();
    const wide = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth);
    expect(wide).toBe(false);
  });

  test("assigns a helper and sends one reminder", async ({ page }) => {
    await signIn(page);
    await page.getByRole("button", { name: "Help Lakeside Medicals" }).click();
    const panel = page.getByTestId("onboarding-business");
    await panel.getByTestId("helper-select").click();
    await page.getByRole("option", { name: "Marunthagam Admin" }).click();
    await panel.getByTestId("helper-save").click();
    await expect(panel.getByText("Helper saved.")).toBeVisible();

    await expect(panel.getByTestId("nudge-preview")).toContainText("waiting at \"Licences & pharmacist\"");
    await expect(panel.getByText("WhatsApp is off: owners haven't been asked if they want it.")).toBeVisible();
    await panel.getByTestId("nudge-template").click();
    await page.getByRole("option", { name: "Offer a set-up call" }).click();
    await expect(panel.getByTestId("nudge-preview")).toContainText("Can we help you set up Lakeside Medicals?");
    await panel.getByTestId("nudge-send").click();
    await expect(panel.getByTestId("nudge-history")).toContainText("Email to o***@shop.test · Marunthagam Admin");
    await expect(panel.getByTestId("nudge-wait")).toBeVisible();
    await expect(panel.getByTestId("nudge-send")).toHaveCount(0);

    await page.keyboard.press("Escape");
    await expect(page.getByTestId("pipeline-row").first()).toContainText("Marunthagam Admin");
  });
});
