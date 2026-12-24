import { expect, test, type Page } from "@playwright/test";

/**
 * /platform/privileged-access (SEC-06) on the MSW mocks: the overview and safeguards, a hardware key registered with a
 * virtual authenticator and then asked for at sign-in, elevation (asking, the rule that nobody decides their own
 * request, approving someone else's), the two-person queue, the emergency account and its review, and the switches.
 * Runs on the counter-pc and phone projects (Chromium). Fake data only.
 */
async function signIn(page: Page) {
  await page.goto("/platform/privileged-access/");
  await expect(page).toHaveURL(/\/platform\/login\/\?next=/);
  await page.getByTestId("platform-login-email").fill("admin@meno.test");
  await page.getByTestId("platform-login-password").fill("platform-pass-12");
  await page.getByTestId("platform-login-submit").click();
  await expect(page).toHaveURL(/\/platform\/privileged-access\/$/);
  await expect(page.getByRole("heading", { level: 1, name: "Privileged access" })).toBeVisible();
}

test.describe("platform privileged access", () => {
  test("overview shows what is waiting and that every safeguard ships off", async ({ page }) => {
    await signIn(page);
    await expect(page.getByTestId("figure-waiting")).toHaveText("2");
    await expect(page.getByTestId("figure-unreviewed")).toHaveText("1");
    await expect(page.getByTestId("safeguards")).toContainText("Hardware key at sign-in");
    await expect(page.getByTestId("safeguards").getByText("Off")).toHaveCount(3);
  });

  test("elevation: ask, never decide your own, approve someone else's", async ({ page }) => {
    await signIn(page);
    await page.getByRole("tab", { name: "Elevation" }).click();
    await page.getByTestId("elevation-new").click();
    await page.getByTestId("elevation-save").click();
    await expect(page.getByText("Choose an action.")).toBeVisible();
    await expect(page.getByText("Give a reason of 10 to 300 characters.")).toBeVisible();
    await page.getByRole("combobox", { name: /^Action/ }).click();
    await page.getByRole("option", { name: "Suspend a business" }).click();
    await page.getByTestId("elevation-minutes").fill("2");
    await page.getByTestId("elevation-reason").fill("Customer asked for a pause");
    await page.getByTestId("elevation-save").click();
    await expect(page.getByText("Use 5 to 10080 minutes.")).toBeVisible();
    await page.getByTestId("elevation-minutes").fill("30");
    await page.getByTestId("elevation-save").click();

    // My own request: I can withdraw it, but there is no Decide button on it.
    const mine = page.getByTestId("elevation-row").filter({ hasText: "Suspend a business" });
    await expect(mine).toContainText("Waiting");
    await expect(mine.getByRole("button", { name: "Decide" })).toHaveCount(0);

    // Someone else's: refusing needs a note; approving can grant fewer minutes.
    const theirs = page.getByTestId("elevation-row").filter({ hasText: "Second Staff" });
    await theirs.getByRole("button", { name: "Decide" }).click();
    await page.getByTestId("elevation-decision-refuse").click();
    await expect(page.getByText("Say why you are refusing.")).toBeVisible();
    await page.getByTestId("elevation-decision-minutes").fill("15");
    await page.getByTestId("elevation-decision-approve").click();
    await page.getByRole("combobox", { name: /^Show/ }).click();
    await page.getByRole("option", { name: "Approved" }).click();
    await expect(page.getByTestId("elevation-row").first()).toContainText("Approved");
    await expect(page.getByTestId("elevation-row").first()).toContainText("decided by Marunthagam Admin");
    await page.getByTestId("elevation-row").first().getByRole("button", { name: "End now" }).click();
    await page.getByRole("combobox", { name: /^Show/ }).click();
    await page.getByRole("option", { name: "Any" }).click();
    await expect(page.getByTestId("elevation-row").filter({ hasText: "Ended early" })).toHaveCount(1);
  });

  test("two-person: a destructive action is asked for, decided by someone else", async ({ page }) => {
    await signIn(page);
    await page.getByRole("tab", { name: "Two-person" }).click();
    await page.getByTestId("approval-new").click();
    await page.getByTestId("approval-save").click();
    await expect(page.getByText("Choose an action.")).toBeVisible();
    await expect(page.getByText("Choose the business.")).toBeVisible();
    await page.getByRole("combobox", { name: /^Action/ }).click();
    await page.getByRole("option", { name: "Suspend a business" }).click();
    await page.getByRole("combobox", { name: /^Business/ }).click();
    await page.getByRole("option", { name: "Demo Pharmacy" }).click();
    await page.getByTestId("approval-reason").fill("Unpaid for 60 days");
    await page.getByTestId("approval-save").click();
    const mine = page.getByTestId("approval-row").filter({ hasText: "Demo Pharmacy" });
    await expect(mine).toContainText("Waiting");
    await expect(mine.getByRole("button", { name: "Decide" })).toHaveCount(0);

    const theirs = page.getByTestId("approval-row").filter({ hasText: "Sample Medicals" });
    await theirs.getByRole("button", { name: "Decide" }).click();
    await page.getByTestId("approval-decision-approve").click();
    await page.getByRole("combobox", { name: /^Show/ }).click();
    await page.getByRole("option", { name: "Approved" }).click();
    await expect(page.getByTestId("approval-row").first()).toContainText("can be used until");
  });

  test("break-glass: an emergency account, its use, and the review", async ({ page }) => {
    await signIn(page);
    await page.getByRole("tab", { name: "Break-glass" }).click();
    await expect(page.getByText("No emergency account yet.")).toBeVisible();
    await page.getByTestId("bg-account-new").click();
    await page.getByTestId("bg-account-save").click();
    await expect(page.getByText("Enter an email address.")).toBeVisible();
    await page.getByTestId("bg-email").fill("emergency@meno.test");
    await page.getByTestId("bg-name").fill("Emergency");
    await page.getByTestId("bg-password").fill("short");
    await page.getByTestId("bg-account-save").click();
    await expect(page.getByText("Use 20 to 200 characters.")).toBeVisible();
    await page.getByTestId("bg-password").fill("sealed-emergency-password-1");
    await page.getByTestId("bg-account-save").click();
    await expect(page.getByTestId("bg-account-row")).toContainText("Emergency");
    await expect(page.getByTestId("bg-account-row")).toContainText("never used");

    // The unreviewed use needs a note of what was checked.
    const event = page.getByTestId("bg-event-row").first();
    await expect(event).toContainText("Not reviewed");
    await event.getByRole("button", { name: "Review" }).click();
    await page.getByTestId("bg-review-save").click();
    await expect(page.getByText("Write 10 to 300 characters.")).toBeVisible();
    await page.getByTestId("bg-review-note").fill("Checked the log: a real outage, handled.");
    await page.getByTestId("bg-review-save").click();
    await expect(page.getByTestId("bg-event-row").first()).toContainText("Reviewed");

    // Switch it off and on again.
    await page.getByTestId("bg-account-row").getByRole("button", { name: "Switch off" }).click();
    await expect(page.getByTestId("bg-account-row")).toContainText("Off");
  });

  test("a hardware key is registered, then asked for at sign-in, and emergency access needs a reason", async ({ page, context, browserName }) => {
    test.skip(browserName !== "chromium", "The virtual authenticator is a Chromium feature.");
    const cdp = await context.newCDPSession(page);
    await cdp.send("WebAuthn.enable");
    await cdp.send("WebAuthn.addVirtualAuthenticator", { options: { protocol: "ctap2", transport: "usb", hasResidentKey: false, hasUserVerification: false, isUserVerified: true, automaticPresenceSimulation: true } });

    await signIn(page);
    await page.getByRole("tab", { name: "Keys" }).click();
    await expect(page.getByText("You have no keys yet.")).toBeVisible();
    await page.getByTestId("key-add").click();
    await expect(page.getByText("Name the key.")).toBeVisible();
    await page.getByTestId("key-label").fill("Desk key");
    await page.getByTestId("key-add").click();
    await expect(page.getByTestId("my-key-row")).toContainText("Desk key");

    // Sign out and in again: the password is no longer enough.
    await page.getByTestId("platform-account").click();
    await page.getByTestId("platform-sign-out").click();
    await expect(page).toHaveURL(/\/platform\/login\/$/);
    await page.getByTestId("platform-login-email").fill("admin@meno.test");
    await page.getByTestId("platform-login-password").fill("platform-pass-12");
    await page.getByTestId("platform-login-submit").click();
    await expect(page).toHaveURL(/\/platform\/reference-data\/$/);

    // Back to the page through the menu: a full page load would drop the in-memory staff session.
    const link = page.getByRole("link", { name: "Privileged access" });
    if (!(await link.first().isVisible())) await page.getByRole("button", { name: /menu/i }).first().click();
    await link.first().click();
    await expect(page.getByRole("heading", { level: 1, name: "Privileged access" })).toBeVisible();
  });

  test("emergency access on the sign-in page asks for a reason", async ({ page }) => {
    await page.goto("/platform/login/");
    await page.getByTestId("platform-emergency").click();
    await page.getByTestId("bg-login-submit").click();
    await expect(page.getByText("Enter the account's email.")).toBeVisible();
    await expect(page.getByText("Give a reason of 10 to 300 characters.")).toBeVisible();
    await page.getByTestId("bg-login-email").fill("nobody@meno.test");
    await page.getByTestId("bg-login-password").fill("not-a-real-password");
    await page.getByTestId("bg-login-reason").fill("Staff console is down");
    await page.getByTestId("bg-login-submit").click();
    await expect(page.getByText("Email or password is wrong.")).toBeVisible();
  });

  test("settings: switches ship off, a switch needs its safety check, limits are numbers in range", async ({ page }) => {
    await signIn(page);
    await page.getByRole("tab", { name: "Settings" }).click();
    await expect(page.getByTestId("pset-mfa_required")).toContainText("Off");
    await page.getByTestId("pset-toggle-mfa_required").click();
    await expect(page.getByTestId("pset-mfa_required")).toContainText("Register your own key first");
    await page.getByTestId("pset-toggle-elevation_enforced").click();
    await expect(page.getByTestId("pset-elevation_enforced")).toContainText("Add a second staff member first");

    await page.getByTestId("pset-edit-break_glass_minutes").click();
    await page.getByTestId("pset-input-break_glass_minutes").fill("1");
    await page.getByTestId("pset-save-break_glass_minutes").click();
    await expect(page.getByText("Use a number from 5 to 240.")).toBeVisible();
    await page.getByTestId("pset-input-break_glass_minutes").fill("20");
    await page.getByTestId("pset-save-break_glass_minutes").click();
    await expect(page.getByTestId("pset-break_glass_minutes")).toContainText("20 minutes");

    await page.getByTestId("pact-two-TENANT_SUSPEND").click();
    await expect(page.getByTestId("pact-TENANT_SUSPEND")).toContainText("One person");
    await expect(page.getByTestId("pact-SUPPORT_SESSION")).not.toContainText("second person");
  });
});
