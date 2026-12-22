import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * /onboarding/devices (AUT-11) on the MSW mocks: register, duplicate name, rename, retire, and the browser scan test.
 * Branches are seeded because the branch step is its own page. Fake data only.
 */
async function seedBranches(page: Page, name = "Main shop") {
  await page.evaluate((name) => {
    const key = "meno.mock-db.v1";
    const s = JSON.parse(sessionStorage.getItem(key) ?? "{}");
    const tenant = s.tenants[s.users[0].tenantId];
    tenant.branches = [{ id: crypto.randomUUID(), headOffice: true, details: { name, code: "HO" } }];
    sessionStorage.setItem(key, JSON.stringify(s));
  }, name);
}

test.describe("devices step", () => {
  test("register, reject a duplicate name, rename and retire", async ({ page }) => {
    await signUpThroughForm(page);
    await seedBranches(page);
    await page.goto("/onboarding/devices/");

    const form = page.getByTestId("device-form");
    await expect(form).toBeVisible();
    await expect(page.getByText("desktop app isn't released yet")).toBeVisible();
    await expect(page.getByRole("button", { name: "Open drawer" })).toBeDisabled();

    await form.getByLabel(/Device name/).fill("Counter 1");
    await form.getByLabel(/Device name/).press("Enter");
    const list = page.getByTestId("device-list");
    await expect(list.getByText("Counter 1")).toBeVisible();
    await expect(list.getByText("Main shop")).toBeVisible();

    // The same name again at the same branch is refused on the field.
    await page.getByRole("button", { name: "Register another device" }).click();
    await page.getByTestId("device-form").getByLabel(/Device name/).fill("counter 1");
    await page.getByTestId("device-save").click();
    await expect(page.getByText("already has this name")).toBeVisible();
    await page.getByTestId("device-form").getByRole("button", { name: "Cancel" }).click();

    await list.getByRole("button", { name: "Rename Counter 1" }).click();
    await page.getByLabel("New name for Counter 1").fill("Billing desk");
    await page.getByLabel("New name for Counter 1").press("Enter");
    await expect(list.getByText("Billing desk")).toBeVisible();

    await list.getByRole("button", { name: "Retire Billing desk" }).click();
    await list.getByRole("button", { name: "Confirm retiring Billing desk" }).click();
    await expect(list.getByText("Retired")).toBeVisible();
    await list.getByRole("button", { name: "Bring back Billing desk" }).click();
    await expect(list.getByText("Active")).toBeVisible();
  });

  test("scan test tells a scanner from typing", async ({ page }, testInfo) => {
    test.skip(testInfo.project.name === "phone", "keyboard-driven check is for the counter PC");
    await signUpThroughForm(page);
    await seedBranches(page);
    await page.goto("/onboarding/devices/");

    const input = page.getByTestId("scan-input");
    await input.focus();
    await page.keyboard.type("8901234567890", { delay: 120 });
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("scan-result")).toHaveText("Needs a look");
    await expect(page.getByText("looks typed by hand")).toBeVisible();

    await input.focus();
    await page.keyboard.type("8901234567890", { delay: 0 });
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("scan-result")).toHaveText("Works");
  });

  test("a long branch name stays on one line in the select, which looks enabled", async ({ page }) => {
    const longName = "SAMPLE HERBAL AND SURGICAL DISTRIBUTORS PRIVATE LIMITED";
    await signUpThroughForm(page);
    await seedBranches(page, longName);
    await page.goto("/onboarding/devices/");

    const form = page.getByTestId("device-form");
    const branch = form.getByRole("combobox");
    await expect(branch).toHaveText(longName);
    await expect(branch.getByTitle(longName)).toBeVisible();
    for (const width of [1280, 375]) {
      await page.setViewportSize({ width, height: 800 });
      const look = await branch.evaluate((el: HTMLElement) => {
        const text = el.querySelector("span")!;
        return { lines: Math.round(text.offsetHeight / parseFloat(getComputedStyle(text).lineHeight)), inside: text.offsetHeight <= el.offsetHeight, background: getComputedStyle(el).backgroundColor };
      });
      expect(look.lines).toBe(1);
      expect(look.inside).toBe(true);
      // A button always matches :read-only, which used to paint every working select grey like a disabled one.
      await expect(form.getByLabel(/Device name/)).toHaveCSS("background-color", look.background);
      expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
      await form.screenshot({ path: test.info().outputPath(`branch-select-${width}.png`) });
    }
  });
});
