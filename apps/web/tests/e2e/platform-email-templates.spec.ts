import { expect, test } from "@playwright/test";

/** /platform/email-templates (NTF-09) on the MSW mocks: staff change an email, see it, test it and put it back. Runs on counter-pc and phone. */
test.describe("platform email templates", () => {
  test("staff change an email, test it and go back to the original", async ({ page }) => {
    await page.goto("/platform/email-templates/");
    await page.getByTestId("platform-login-email").fill("admin@meno.test");
    await page.getByTestId("platform-login-password").fill("platform-pass-12");
    await page.getByTestId("platform-login-submit").click();
    await expect(page.getByRole("heading", { level: 1, name: "Email templates" })).toBeVisible();

    await page.getByRole("button", { name: "Edit License key" }).click();
    await expect(page.frameLocator('[data-testid="email-preview"]').getByText("MENO-XXXXX-XXXXX-XXXXX-XXXXX")).toBeVisible();
    await page.getByTestId("email-body").fill("Here is your key.");
    await expect(page.getByText("Keep {{licenseKey}} in the message: License key.")).toBeVisible();
    await page.getByTestId("email-body").fill("Here is your key: ");
    await page.getByTestId("email-var-licenseKey").click();
    await expect(page.getByTestId("email-body")).toHaveValue("Here is your key: {{licenseKey}}");
    await page.getByTestId("email-subject").fill("Key for {{name}}");
    await expect(page.getByTestId("email-preview-subject")).toHaveText("Key for Priya Raman");

    await page.getByTestId("email-test-send").click();
    await expect(page.getByText("Test sent to admin@meno.test.")).toBeVisible();

    await page.getByTestId("email-template-save").click();
    await expect(page.getByTestId("email-template-reset")).toBeVisible();
    await page.getByTestId("email-subject").fill("Something else");
    await page.getByTestId("email-template-back").click();
    await page.getByRole("button", { name: "Keep editing" }).click();
    await page.getByTestId("email-template-reset").click();
    await page.getByRole("dialog").getByRole("button", { name: "Use the original" }).click();
    await expect(page.getByTestId("email-subject")).toHaveValue("Your Marunthagam license key");
    await expect(page.getByTestId("email-template-reset")).toHaveCount(0);
  });

  test("staff change the footer", async ({ page }) => {
    await page.goto("/platform/email-templates/");
    await page.getByTestId("platform-login-email").fill("admin@meno.test");
    await page.getByTestId("platform-login-password").fill("platform-pass-12");
    await page.getByTestId("platform-login-submit").click();
    await page.getByTestId("email-footer").click();
    await page.getByTestId("email-layout-support").fill("nope");
    await page.getByTestId("email-layout-save").click();
    await expect(page.getByText("Enter a valid email address.")).toBeVisible();
    await page.getByTestId("email-layout-support").fill("");
    await page.getByTestId("email-layout-footer").fill("Our own footer");
    await page.getByTestId("email-layout-save").click();
    await page.getByRole("button", { name: "Edit Test email" }).click();
    await expect(page.frameLocator('[data-testid="email-preview"]').getByText("Our own footer")).toBeVisible();
  });
});
