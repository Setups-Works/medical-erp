import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * /onboarding/license (LIC-03) on the MSW mocks: the key box groups what is typed, the check character is validated in
 * the browser before any request, every key problem shows one neutral sentence, the demo key activates and shows the
 * plan, a rate limit says when to try again, an already activated business and a person who isn't the owner see notices.
 * Keys here are made up: the mock accepts one demo key (documented in lib/mocks/handlers.ts), the other is a valid-looking
 * key from contracts/licensing/license-key-vectors.json that the mock does not know. Fake data only.
 */
const DEMO_KEY = "MENO-DEM0M-0CKKE-Y0TES-T000S";
const UNKNOWN_KEY = "MENO-5NS3J-RB2M2-4QZRH-F7SW3";
const TYPO_KEY = "MENO-5NS3J-RB2M2-4QZRH-F7SW4";

async function openLicense(page: Page, switches?: string) {
  await signUpThroughForm(page);
  if (switches) await page.evaluate((v) => sessionStorage.setItem("meno.mock.license", v), switches);
  await page.goto("/onboarding/license/");
  await expect(page.getByRole("heading", { level: 1, name: "License activation" })).toBeVisible();
}

const keyBox = (page: Page) => page.getByTestId("license-key");

test.describe("license activation", () => {
  test("typing groups the key, a typing mistake is told in the browser before any request", async ({ page }) => {
    const posts: string[] = [];
    page.on("request", (r) => r.method() === "POST" && r.url().includes("/license/activate") && posts.push(r.url()));
    await openLicense(page);

    await keyBox(page).fill("");
    await keyBox(page).pressSequentially("meno5ns3jrb2m24qzrhf7sw4", { delay: 5 });
    await expect(keyBox(page)).toHaveValue(TYPO_KEY);
    await expect(page.getByText("That key has a typing mistake")).toBeVisible();
    await keyBox(page).press("Enter");
    await expect(page.getByText("That key has a typing mistake")).toBeVisible();
    expect(posts).toHaveLength(0);

    // Pasting only the 20 characters (any case, spaces) is fine: Marunthagam is added.
    await keyBox(page).fill("5ns3j rb2m2 4qzrh f7sw3");
    await expect(keyBox(page)).toHaveValue(UNKNOWN_KEY);
    await expect(page.getByText("typing mistake")).toBeHidden();

    // Something that is not a key at all.
    await keyBox(page).fill("hello");
    await keyBox(page).press("Enter");
    await expect(page.getByText("doesn't look like a Marunthagam license key")).toBeVisible();
    expect(posts).toHaveLength(0);
  });

  test("a well-formed key the server does not accept gets one neutral sentence, and Enter submits", async ({ page }) => {
    await openLicense(page);
    await keyBox(page).fill(UNKNOWN_KEY);
    await keyBox(page).press("Enter");
    const error = page.getByTestId("license-error");
    await expect(error).toHaveText("This license key could not be activated. Check it and try again, or contact support.");
    await expect(error).toHaveAttribute("data-code", "SUBSCRIPTION_LICENSE_INVALID");
    // Editing clears the message.
    await keyBox(page).press("Backspace");
    await expect(error).toBeHidden();
  });

  test("the demo key activates and shows the plan, the dates and the limits in words", async ({ page }) => {
    await openLicense(page);
    await keyBox(page).fill(DEMO_KEY.toLowerCase().replaceAll("-", " "));
    await page.getByTestId("license-activate").click();
    await expect(page.getByText("License activated")).toBeVisible();
    const summary = page.getByTestId("license-summary");
    await expect(summary).toContainText("Retail Standard (1 year)");
    await expect(summary).toContainText(`ending ${DEMO_KEY.slice(-4)}`);
    await expect(summary).toContainText("Up to 5 people");
    await expect(summary).toContainText("Up to 1 branch");
    await expect(summary).toContainText("No limit");
    // The key is not left on the page, in the address or in browser storage.
    await expect(page.locator("body")).not.toContainText(DEMO_KEY);
    expect(page.url()).not.toContain("MENO");
    const stored = await page.evaluate(() => JSON.stringify({ ...localStorage, ...sessionStorage }));
    expect(stored).not.toContain("DEM0M");
    await page.getByTestId("license-continue").click();
    await expect(page).not.toHaveURL(/\/onboarding\/license/);
  });

  test("an activated business sees Already activated and no form", async ({ page }) => {
    await openLicense(page, "activated");
    await expect(page.getByText("Already activated")).toBeVisible();
    await expect(page.getByTestId("license-summary")).toContainText("Retail Standard (1 year)");
    await expect(page.getByTestId("license-form")).toHaveCount(0);
  });

  test("too many attempts says when to try again and holds the button", async ({ page }) => {
    await openLicense(page, "ratelimited");
    await keyBox(page).fill(UNKNOWN_KEY);
    await keyBox(page).press("Enter");
    await expect(page.getByTestId("license-error")).toHaveText("Too many attempts. Try again in 7 minutes.");
    await expect(page.getByTestId("license-activate")).toBeDisabled();
  });

  test("five wrong keys in a row are stopped like the server does", async ({ page }) => {
    await openLicense(page);
    for (let i = 0; i < 5; i++) {
      await keyBox(page).fill(UNKNOWN_KEY);
      await keyBox(page).press("Enter");
      await expect(page.getByTestId("license-error")).toHaveAttribute("data-code", "SUBSCRIPTION_LICENSE_INVALID");
    }
    await keyBox(page).fill(UNKNOWN_KEY);
    await keyBox(page).press("Enter");
    await expect(page.getByTestId("license-error")).toContainText("Too many attempts");
  });

  test("a person who is not the owner gets a notice instead of the form", async ({ page }) => {
    await openLicense(page, "noaccess");
    await expect(page.getByText("Only the business owner can activate a license key")).toBeVisible();
    await expect(page.getByTestId("license-key")).toHaveCount(0);
  });

  test("a server fault is said in words, with Try again", async ({ page }) => {
    await openLicense(page, "error");
    await expect(page.getByRole("button", { name: "Try again" })).toBeVisible();
    await expect(page.getByText("Something went wrong on our side")).toBeVisible();
  });

  test("Skip for now and Back move along the set-up steps; nothing sideways at this width", async ({ page }) => {
    await openLicense(page);
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(overflow).toBeLessThanOrEqual(0);
    await page.getByTestId("license-skip").click();
    await expect(page).not.toHaveURL(/\/onboarding\/license/);
    await page.goBack();
    await page.getByRole("link", { name: "Back" }).click();
    await expect(page).not.toHaveURL(/\/onboarding\/license/);
  });
});
