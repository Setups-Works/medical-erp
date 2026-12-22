import { expect, test, type Page } from "@playwright/test";

/**
 * Accessibility statement (PLT-42, /accessibility) on the MSW mocks, and the label check that runs in CI: on every
 * public page each form control, button and link has an accessible name, the page has one h1, a main landmark and a
 * language. The colour contrast check is a unit test over the design tokens (packages/ui/tests/contrast.test.ts).
 */
const PUBLIC_PAGES = ["/accessibility/", "/login/", "/signup/", "/forgot-password/"];

/** Names every control the way a screen reader would (aria-label, aria-labelledby, label, text, title, alt). */
async function unnamed(page: Page): Promise<string[]> {
  return page.evaluate(() => {
    const text = (el: Element | null) => (el?.textContent ?? "").replace(/\s+/g, " ").trim();
    const named = (el: Element): boolean => {
      if ((el.getAttribute("aria-label") ?? "").trim()) return true;
      const by = el.getAttribute("aria-labelledby");
      if (by && by.split(" ").some((id) => text(document.getElementById(id)))) return true;
      if (el instanceof HTMLInputElement || el instanceof HTMLSelectElement || el instanceof HTMLTextAreaElement) {
        if (Array.from(el.labels ?? []).some((l) => text(l))) return true;
      }
      if (el instanceof HTMLInputElement && ["button", "submit", "reset"].includes(el.type) && el.value) return true;
      if (text(el)) return true;
      if (el.querySelector("img[alt]:not([alt=''])")) return true;
      return Boolean((el.getAttribute("title") ?? "").trim());
    };
    const visible = (el: Element) => !!(el as HTMLElement).offsetParent || getComputedStyle(el).position === "fixed";
    return Array.from(document.querySelectorAll("input:not([type=hidden]), select, textarea, button, a[href], [role=button], [role=checkbox], [role=switch]"))
      .filter(visible)
      .filter((el) => !named(el))
      .map((el) => `${el.tagName.toLowerCase()}${el.id ? `#${el.id}` : ""} ${(el.getAttribute("class") ?? "").slice(0, 40)}`);
  });
}

test("the statement says what is in place, what is not, and how to report a barrier", async ({ page }) => {
  await page.goto("/accessibility/");
  await expect(page.getByRole("heading", { level: 1, name: "Accessibility statement" })).toBeVisible();
  await expect(page.getByTestId("accessibility-conformance")).toContainText("partly meets");
  await expect(page.getByTestId("accessibility-conformance")).toContainText("No independent audit");
  await expect(page.getByRole("heading", { level: 2, name: "What is in place" })).toBeVisible();
  await expect(page.getByRole("heading", { level: 2, name: "What is not yet right" })).toBeVisible();
  await expect(page.getByTestId("accessibility-contact")).toHaveAttribute("href", /^mailto:access@sample\.test/);
  await expect(page.getByTestId("accessibility-reviewed")).toContainText("Last reviewed");
  // The keyboard reaches the contact link.
  for (let i = 0; i < 6 && !(await page.getByTestId("accessibility-contact").evaluate((el) => el === document.activeElement)); i++) await page.keyboard.press("Tab");
  await expect(page.getByTestId("accessibility-contact")).toBeFocused();
});

for (const route of PUBLIC_PAGES) {
  test(`${route} names every control and has one h1, a main landmark and a language`, async ({ page }) => {
    await page.goto(route);
    await expect(page.locator("main")).toHaveCount(1);
    await expect(page.locator("h1")).toHaveCount(1);
    expect(await page.locator("html").getAttribute("lang")).toBeTruthy();
    expect(await unnamed(page), `${route}: controls without an accessible name`).toEqual([]);
  });
}
