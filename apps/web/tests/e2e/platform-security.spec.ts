import { expect, test, type Page } from "@playwright/test";

/**
 * /platform/security (PLT-44, SEC-07) on the MSW mocks: Marunthagam staff record a finding (deadline from the severity,
 * risk acceptance needs a reason), run an incident through the CERT-In clock, review a release against the ASVS
 * chapters, handle an alert, switch a detection rule and update a control. Runs on the counter-pc and phone projects.
 * Fake data only.
 */
async function signIn(page: Page) {
  await page.goto("/platform/security/");
  await expect(page).toHaveURL(/\/platform\/login\/\?next=/);
  await page.getByTestId("platform-login-email").fill("admin@meno.test");
  await page.getByTestId("platform-login-password").fill("platform-pass-12");
  await page.getByTestId("platform-login-submit").click();
  await expect(page).toHaveURL(/\/platform\/security\/$/);
  await expect(page.getByRole("heading", { level: 1, name: "Security assurance" })).toBeVisible();
}

test.describe("platform security", () => {
  test("overview shows the numbers, certification status and the log retention", async ({ page }) => {
    await signIn(page);
    await expect(page.getByTestId("figure-findings")).toHaveText("0");
    await expect(page.getByTestId("figure-alerts")).toHaveText("1");
    await expect(page.getByTestId("cert-ISO27001")).toContainText("Not started");
    await expect(page.getByTestId("retention")).toContainText("kept 365 days");
    await expect(page.getByTestId("retention")).toContainText("180 days in India");

    await page.getByTestId("setting-input-security_event_keep_days").fill("90");
    await page.getByTestId("setting-save-security_event_keep_days").click();
    await expect(page.getByTestId("setting-security_event_keep_days")).toContainText("Keep events at least as long");
    await page.getByTestId("setting-input-security_event_keep_days").fill("0");
    await page.getByTestId("setting-save-security_event_keep_days").click();
    await expect(page.getByTestId("setting-security_event_keep_days")).toContainText("Use a number from 1 to 3650.");

    await page.getByTestId("cert-edit-VAPT").click();
    await page.getByTestId("cert-form").getByRole("combobox", { name: /^Status/ }).click();
    await page.getByRole("option", { name: "In progress" }).click();
    await page.getByTestId("cert-save").click();
    await expect(page.getByTestId("cert-VAPT")).toContainText("In progress");
  });

  test("staff record a finding, move it on, and accepting a risk needs a reason", async ({ page }) => {
    await signIn(page);
    await page.getByRole("tab", { name: "Findings" }).click();
    await expect(page.getByText("No findings match.")).toBeVisible();
    await page.getByTestId("finding-new").click();
    await page.getByTestId("finding-save").click();
    await expect(page.getByText("Choose where it came from.")).toBeVisible();
    await expect(page.getByText("Choose a severity.")).toBeVisible();

    await page.getByRole("combobox", { name: /^Where it came from/ }).click();
    await page.getByRole("option", { name: /VAPT/ }).click();
    await page.getByTestId("finding-form").getByRole("combobox", { name: /^Severity/ }).click();
    await page.getByRole("option", { name: "Critical (7 days)" }).click();
    await page.getByTestId("finding-title").fill("Auth bypass on the staff login");
    await page.getByTestId("finding-save").click();

    const row = page.getByTestId("finding-row").first();
    await expect(row).toContainText("Auth bypass on the staff login");
    await expect(row).toContainText("Critical");
    await expect(row).toContainText("fix by");

    await row.getByRole("button", { name: "Change" }).click();
    await page.getByTestId("finding-edit-form").getByRole("combobox", { name: /^Status/ }).click();
    await page.getByRole("option", { name: "Risk accepted" }).click();
    await page.getByTestId("finding-update").click();
    await expect(page.getByText("Say why the risk is accepted")).toBeVisible();
    await page.getByTestId("finding-detail").fill("Behind the VPN until the 1.5 release");
    await page.getByTestId("finding-update").click();
    await expect(page.getByTestId("finding-row").first()).toContainText("Risk accepted");

    await page.getByTestId("finding-search").fill("nothing like this");
    await expect(page.getByText("No findings match.")).toBeVisible();
  });

  test("an incident carries the CERT-In clock and can't be resolved before it is reported", async ({ page }) => {
    await signIn(page);
    await page.getByRole("tab", { name: "Incidents" }).click();
    await page.getByTestId("incident-new").click();
    await page.getByTestId("incident-save").click();
    await expect(page.getByText("Use 3 to 160 characters.")).toBeVisible();
    await page.getByTestId("incident-title").fill("Leaked test API key");
    await page.getByTestId("incident-form").getByRole("combobox", { name: /^Severity/ }).click();
    await page.getByRole("option", { name: "High" }).click();
    await page.getByTestId("incident-reportable").check();
    await page.getByTestId("incident-save").click();

    const row = page.getByTestId("incident-row").first();
    await expect(row).toContainText("Report due");
    await expect(row).toContainText("left");

    await row.getByTestId(/incident-resolve-/).click();
    await expect(row).toContainText("Report this incident to CERT-In before resolving it.");
    await row.getByTestId(/incident-report-/).click();
    await page.getByTestId("certin-save").click();
    await expect(page.getByText("Enter the CERT-In reference.")).toBeVisible();
    await page.getByTestId("certin-reference").fill("CIVN-2026-0001");
    await page.getByTestId("certin-save").click();
    await expect(page.getByTestId("incident-row").first()).toContainText("Reported in time");
    await page.getByTestId("incident-row").first().getByTestId(/incident-resolve-/).click();
    await expect(page.getByTestId("incident-row").first()).toContainText("Resolved");
  });

  test("a release is reviewed against the ASVS chapters", async ({ page }) => {
    await signIn(page);
    await page.getByRole("tab", { name: "Release reviews" }).click();
    await page.getByTestId("review-create").click();
    await expect(page.getByText("Enter the release.")).toBeVisible();
    await page.getByTestId("review-label").fill("1.4.0");
    await page.getByTestId("review-create").click();
    const card = page.getByTestId("review-1.4.0");
    await expect(card).toContainText("0 passed · 0 failed · 14 pending");
    await page.getByTestId("review-open-1.4.0").click();
    await page.getByRole("combobox", { name: "Result for V2" }).click();
    await page.getByRole("option", { name: "Fail" }).click();
    await page.getByTestId("check-save-V2").click();
    await expect(page.getByText("Say what failed.")).toBeVisible();
    await page.getByTestId("check-note-V2").fill("No lockout on staff sign-in");
    await page.getByTestId("check-save-V2").click();
    await expect(card).toContainText("1 failed");
    await expect(card).toContainText("Has failures");

    await page.getByTestId("review-label").fill("1.4.0");
    await page.getByTestId("review-create").click();
    await expect(page.getByText("This release already has a review.")).toBeVisible();
  });

  test("staff handle an alert, switch a detection rule and update a control", async ({ page }) => {
    await signIn(page);
    await page.getByRole("tab", { name: "Monitoring" }).click();
    const alert = page.getByTestId("alert-row").first();
    await expect(alert).toContainText("Brute force");
    await alert.getByRole("button", { name: "Acknowledge" }).click();
    await page.getByRole("combobox", { name: /^Status/ }).click();
    await page.getByRole("option", { name: "Acknowledged" }).click();
    await expect(page.getByTestId("alert-row").first()).toContainText("Acknowledged");
    await page.getByTestId("alert-row").first().getByRole("button", { name: "Resolve" }).click();
    await page.getByRole("combobox", { name: /^Status/ }).click();
    await page.getByRole("option", { name: "Any" }).click();
    await expect(page.getByTestId("alert-row").first()).toContainText("Resolved");

    await page.getByTestId("rule-edit-BRUTE_FORCE").click();
    await page.getByTestId("rule-threshold").fill("0");
    await page.getByTestId("rule-save").click();
    await expect(page.getByText("Use 1 to 100000.")).toBeVisible();
    await page.getByTestId("rule-threshold").fill("5");
    await page.getByTestId("rule-enabled").uncheck();
    await page.getByTestId("rule-save").click();
    await expect(page.getByTestId("rule-BRUTE_FORCE")).toContainText("Off");
    await expect(page.getByTestId("rule-BRUTE_FORCE")).toContainText("Alerts at 5 events");

    await page.getByRole("tab", { name: "Controls" }).click();
    await expect(page.getByTestId("control-protected_branches")).toContainText("Not yet");
    await page.getByTestId("control-edit-protected_branches").click();
    await page.getByTestId("control-form").getByRole("combobox", { name: /^Status/ }).click();
    await page.getByRole("option", { name: "In place" }).click();
    await page.getByTestId("control-save").click();
    await expect(page.getByTestId("control-protected_branches")).toContainText("In place");

    await page.getByRole("tab", { name: "Recent changes" }).click();
    await expect(page.getByTestId("change-list")).toContainText("Control protected_branches is now IN_PLACE");
  });
});
