import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Single sign-on (/admin/sso; PLT-33, PLT-34) on the MSW mocks, and the sign-in page's SSO button. Fake data only. */
test.describe("single sign-on", () => {
  test("is set up with checks, gives a token once and revokes it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/sso/");
    await expect(page.getByRole("heading", { level: 1, name: "Single sign-on" })).toBeVisible();
    await expect(page.getByTestId("sso-token-create")).toBeDisabled();
    await page.getByTestId("sso-enforced").check();
    await page.getByTestId("sso-save").click();
    await expect(page.getByTestId("sso-form")).toContainText("Give a public https address.");
    await expect(page.getByTestId("sso-form")).toContainText("Switch single sign-on on before enforcing it.");
    await page.getByTestId("sso-issuer").fill("https://login.example.test/tenant");
    await page.getByTestId("sso-client-id").fill("client-1");
    await page.getByTestId("sso-secret").fill("test-secret");
    await page.getByTestId("sso-enabled").check();
    await page.getByTestId("sso-save").click();
    await expect(page.getByTestId("sso-addresses")).toContainText("login/?sso=abc");
    await page.getByTestId("sso-token-create").click();
    await expect(page.getByTestId("sso-new-token")).toContainText("scim_mock_token");
    await page.getByRole("button", { name: "Revoke" }).first().click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("sso-new-token")).toBeHidden();
    await page.getByRole("combobox", { name: "Protocol" }).click();
    await page.getByRole("option", { name: "SAML 2.0" }).click();
    await expect(page.getByTestId("sso-certificate")).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });

  test("the sign-in page offers the business's link and explains a refusal", async ({ page }) => {
    await page.goto("/login/?sso=abc123&ssoError=SSO_NOT_ALLOWED");
    await expect(page.getByTestId("sso-start")).toHaveAttribute("href", /\/api\/v1\/auth\/sso\/abc123\/start$/);
    await expect(page.getByTestId("sso-error")).toContainText("no account for you");
    await page.goto("/login/?sso=../../evil");
    await expect(page.getByTestId("sso-start")).toHaveCount(0);
  });
});
