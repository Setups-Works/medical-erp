import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Security centre (/admin/security-center; SEC-12, SEC-13) on the MSW mocks: the score and what to do next, the policy, sessions and events. The mock has no passkey hardware, so the passkey card says passkeys are not set up. Fake data only. */
test.describe("security centre", () => {
  test("shows the score, changes the policy and signs a session out", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/security-center/");
    await expect(page.getByRole("heading", { level: 1, name: "Security centre" })).toBeVisible();
    await expect(page.getByTestId("score-value")).toBeVisible();
    await expect(page.getByTestId("security-recommendations")).toContainText("passkey");
    await expect(page.getByTestId("check-STEP_UP")).toContainText("No");
    await expect(page.getByTestId("passkey-not-configured")).toBeVisible();
    await page.getByTestId("policy-stepup").check();
    await page.getByTestId("policy-save").click();
    await expect(page.getByTestId("check-STEP_UP")).toContainText("Yes");
    await expect(page.getByTestId("event-table")).toContainText("Sign-in from a new device");
    await page.getByTestId("session-end").first().click();
    await page.getByRole("button", { name: "Sign out" }).last().click();
    await expect(page.getByTestId("session-table")).toContainText("Nobody is signed in.");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
