import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * /onboarding/help (AUT-14) on the MSW mocks: the empty state (nothing yet, no chat, no support tool uses the access),
 * a call request with validation and cancel, the consent flow (View only pre-selected, confirm names scope + duration +
 * end time, stop now), the states "granted", "expired", "callrequested", "partner", "events", an error with Try again,
 * keyboard use and no sideways scroll. The access is a consent record only: nothing here reads data with it. Fake data only.
 */
async function openHelp(page: Page, ...switches: string[]) {
  if (switches.length) await page.evaluate((v) => sessionStorage.setItem("meno.mock.help", v), switches.join(","));
  await page.goto("/onboarding/help/");
  await expect(page.getByRole("heading", { level: 1, name: "Set-up help" })).toBeVisible();
}

async function noSidewaysScroll(page: Page) {
  const wide = await page.evaluate(() => document.documentElement.scrollWidth > document.documentElement.clientWidth + 1);
  expect(wide).toBe(false);
}

/** The day label the date picker uses ("17 December 2026") for today in India. */
function todayLabel() {
  const iso = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(new Date());
  return new Date(`${iso}T00:00:00`).toLocaleDateString("en-GB", { day: "numeric", month: "long", year: "numeric" });
}

async function askForCall(page: Page) {
  await page.getByRole("button", { name: /Day you would like the call/ }).click();
  await page.getByRole("button", { name: todayLabel(), exact: true }).click();
  await page.getByRole("combobox", { name: "Time of day" }).click();
  await page.getByRole("option", { name: /Afternoon/ }).click();
  await page.getByLabel("Phone number to call").fill("98765 43210");
  await page.getByLabel(/^Note/).fill("Please call after lunch");
  await page.getByTestId("help-call-submit").click();
}

test.describe("set-up help", () => {
  test("an arranged call says who calls and when", async ({ page }) => {
    await signUpThroughForm(page);
    await openHelp(page, "callarranged");
    await expect(page.getByTestId("help-call-open")).toContainText("Call arranged");
    await expect(page.getByTestId("help-call-open")).toContainText("Asha will call you on");
    await expect(page.getByTestId("help-call-cancel")).toBeVisible();
  });

  test("nothing yet: says plainly what is and is not there", async ({ page }) => {
    await signUpThroughForm(page);
    await openHelp(page);
    await expect(page.getByTestId("help-call-form")).toBeVisible();
    await expect(page.getByTestId("help-call")).toContainText("You see it here and get an email");
    await expect(page.getByTestId("help-not-usable")).toContainText("support can only look at your account, even with Assist");
    await expect(page.getByTestId("help-activity-empty")).toHaveText("No support activity yet.");
    await expect(page.getByTestId("help-chat")).toContainText("Chat is not available yet");
    await expect(page.getByTestId("help-not-built")).toContainText("Changes made for you by support");
    await expect(page.getByTestId("help-partner")).toHaveCount(0);
    // View only is the suggested choice, 24 hours the default; nothing is given until the owner confirms.
    await expect(page.getByRole("radio", { name: /View only/ })).toBeChecked();
    await expect(page.getByLabel("For how many hours?")).toHaveValue("24");
    await expect(page.getByTestId("help-active")).toHaveCount(0);
    await noSidewaysScroll(page);
  });

  test("a call request: checked first, then saved, shown and cancelled with a confirm", async ({ page }) => {
    await signUpThroughForm(page);
    await openHelp(page);
    await page.getByTestId("help-call-submit").click();
    await expect(page.getByText("Pick the day you would like the call.")).toBeVisible();
    await expect(page.getByText("Choose a time of day.")).toBeVisible();
    await expect(page.getByText("Enter a 10-digit mobile number starting with 6, 7, 8 or 9.")).toBeVisible();

    await askForCall(page);
    const open = page.getByTestId("help-call-open");
    await expect(open).toContainText("Call requested");
    await expect(open).toContainText("Afternoon (12 noon to 4 pm)");
    await expect(open).toContainText("+91 98765 43210");
    await expect(open).toContainText("Please call after lunch");
    await expect(page.getByTestId("help-call-form")).toHaveCount(0);
    await noSidewaysScroll(page);

    await page.getByTestId("help-call-cancel").click();
    const dialog = page.getByRole("dialog", { name: "Cancel the call request?" });
    await dialog.getByRole("button", { name: "Keep it" }).click();
    await expect(open).toBeVisible();
    await page.getByTestId("help-call-cancel").click();
    await page.getByRole("dialog", { name: "Cancel the call request?" }).getByRole("button", { name: "Cancel request" }).click();
    await expect(page.getByTestId("help-call-form")).toBeVisible();
  });

  test("an open request from before is shown and blocks a second one", async ({ page }) => {
    await signUpThroughForm(page);
    await openHelp(page, "callrequested");
    await expect(page.getByTestId("help-call-open")).toContainText("Please call after lunch");
    await expect(page.getByTestId("help-call-form")).toHaveCount(0);
  });

  test("consent: confirm names scope, duration and end time; stop now is final", async ({ page }) => {
    await signUpThroughForm(page);
    await openHelp(page);
    await page.getByRole("radio", { name: /Assist/ }).click();
    await page.getByLabel("For how many hours?").fill("36");
    await expect(page.getByText("1 day 12 hours (36 hours)")).toBeVisible();
    await page.getByTestId("help-grant-submit").click();

    const dialog = page.getByRole("dialog", { name: "Give support access?" });
    await expect(dialog.getByTestId("help-confirm-text")).toContainText("Assist");
    await expect(dialog.getByTestId("help-confirm-text")).toContainText("1 day 12 hours (36 hours)");
    await expect(dialog.getByTestId("help-confirm-text")).toContainText("India time");
    await expect(dialog).toContainText("You can stop this any time.");
    await dialog.getByRole("button", { name: "Cancel" }).click();
    await expect(page.getByTestId("help-active")).toHaveCount(0); // cancelling gives nothing

    await page.getByTestId("help-grant-submit").click();
    await page.getByRole("dialog", { name: "Give support access?" }).getByRole("button", { name: "Give access" }).click();
    const active = page.getByTestId("help-active");
    await expect(active).toContainText("Marunthagam support has access");
    await expect(page.getByTestId("help-active-scope")).toHaveText("Assist");
    await expect(page.getByTestId("help-active-expiry")).toContainText("India time");
    await expect(page.getByTestId("help-active-left")).toContainText("1 day 11 hours left");
    await expect(page.getByTestId("help-grant-form")).toHaveCount(0); // one grant at a time
    await noSidewaysScroll(page);

    await page.getByTestId("help-revoke").click();
    const stop = page.getByRole("dialog", { name: "Stop access now?" });
    await expect(stop).toContainText("This can't be undone");
    await stop.getByRole("button", { name: "Keep it" }).click();
    await expect(active).toBeVisible();
    await page.getByTestId("help-revoke").click();
    await page.getByRole("dialog", { name: "Stop access now?" }).getByRole("button", { name: "Stop access" }).click();
    await expect(page.getByTestId("help-active")).toHaveCount(0);
    await expect(page.getByTestId("help-history-row")).toHaveCount(1);
    await expect(page.getByTestId("help-history-row")).toContainText("Stopped");
    await expect(page.getByTestId("help-grant-form")).toBeVisible(); // a new grant is the only way to continue
  });

  test("hours outside the limits are refused before anything is asked", async ({ page }) => {
    await signUpThroughForm(page);
    await openHelp(page);
    for (const hours of ["0", "169"]) {
      await page.getByLabel("For how many hours?").fill(hours);
      await page.getByTestId("help-grant-submit").click();
      await expect(page.getByText("Enter whole hours from 1 to 168.")).toBeVisible();
      await expect(page.getByRole("dialog")).toHaveCount(0);
    }
    await page.getByLabel("Why do you want help?").fill("x".repeat(201));
    await page.getByLabel("For how many hours?").fill("2");
    await page.getByTestId("help-grant-submit").click();
    await expect(page.getByText("Keep it under 200 characters.")).toBeVisible();
  });

  test("the choices work from the keyboard", async ({ page }) => {
    await signUpThroughForm(page);
    await openHelp(page);
    await page.getByRole("radio", { name: /View only/ }).focus();
    await page.keyboard.press("ArrowRight");
    await expect(page.getByRole("radio", { name: /Assist/ })).toBeChecked();
    await page.getByLabel("For how many hours?").fill("5");
    await page.keyboard.press("Enter");
    await expect(page.getByRole("dialog", { name: "Give support access?" })).toContainText("5 hours");
    await page.keyboard.press("Escape");
    await expect(page.getByRole("dialog")).toHaveCount(0);
  });

  test("a grant in force is shown with its time; one that ran out is only history", async ({ page }) => {
    await signUpThroughForm(page);
    await openHelp(page, "granted");
    await expect(page.getByTestId("help-active")).toContainText("Marunthagam support has access");
    await expect(page.getByTestId("help-active-scope")).toHaveText("View only");
    await expect(page.getByTestId("help-active-left")).toContainText("hours");

    // A fresh pharmacy (the mock data lives in sessionStorage) whose earlier grant has run out.
    await page.evaluate(() => sessionStorage.clear());
    await page.goto("/login/");
    await signUpThroughForm(page);
    await openHelp(page, "expired");
    await expect(page.getByTestId("help-active")).toHaveCount(0);
    await expect(page.getByTestId("help-grant-form")).toBeVisible(); // an expired grant never blocks a new one
    await expect(page.getByTestId("help-history-row")).toContainText("Ran out");
  });

  test("the partner code from sign-up can be given the same consent", async ({ page }) => {
    await signUpThroughForm(page);
    await openHelp(page, "partner");
    await expect(page.getByTestId("help-partner-code")).toHaveText("PARTNER-7");
    await expect(page.getByTestId("help-partner-status")).toContainText("Not linked");
    await page.getByRole("radio", { name: /Your partner/ }).click();
    await page.getByTestId("help-grant-submit").click();
    await expect(page.getByRole("dialog", { name: "Give support access?" })).toContainText("Your partner (code PARTNER-7)");
    await page.getByRole("dialog", { name: "Give support access?" }).getByRole("button", { name: "Give access" }).click();
    await expect(page.getByTestId("help-active")).toContainText("Your partner (code PARTNER-7) has access");
    await expect(page.getByTestId("help-partner-status")).toContainText("Linked");
  });

  test("what support did lists activity, newest first", async ({ page }) => {
    await signUpThroughForm(page);
    await openHelp(page, "granted", "events");
    await expect(page.getByTestId("help-event")).toHaveCount(1);
    await expect(page.getByTestId("help-event")).toContainText("Looked at the medicine list");
    await expect(page.getByTestId("help-event")).toContainText("Asha (Marunthagam support)");
    await expect(page.getByTestId("help-activity-empty")).toHaveCount(0);
  });

  test("a failed load offers Try again; a person without permission gets a notice", async ({ page }) => {
    await signUpThroughForm(page);
    await openHelp(page, "error");
    await expect(page.getByText("Something went wrong on our side")).toBeVisible();
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.help"));
    await page.getByRole("button", { name: "Try again" }).click();
    await expect(page.getByTestId("help-call")).toBeVisible();

    await page.evaluate(() => sessionStorage.setItem("meno.mock.help", "noaccess"));
    await page.goto("/onboarding/help/");
    await expect(page.getByText("Only the business owner can use set-up help.")).toBeVisible();
    await expect(page.getByTestId("help-call")).toHaveCount(0);
  });
});
