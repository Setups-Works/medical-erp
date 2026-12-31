import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * The keys that work on every screen (KEYBOARD_SHORTCUTS.md "Lists" and "Forms"), driven on the supplier list and its
 * new-supplier form with no mouse. Synthetic data on the MSW mocks.
 */
test.describe("keyboard navigation", () => {
  test("list rows, Go To, the menu, new form and Enter to the next field", async ({ page, isMobile }) => {
    test.skip(isMobile, "A phone has no keyboard.");
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");

    const rows = page.getByTestId("supplier-list").getByRole("listitem");
    await expect(rows).toHaveCount(5);
    const focusedRow = () => page.evaluate(() => [...document.querySelectorAll("[data-testid=supplier-list] li")].findIndex((li) => li.contains(document.activeElement)));

    // ↓ from the search box walks into the list; ↑ from the first row goes back.
    await page.keyboard.press("/");
    await page.keyboard.press("ArrowDown");
    expect(await focusedRow()).toBe(0);
    await page.keyboard.press("ArrowDown");
    expect(await focusedRow()).toBe(1);
    await page.keyboard.press("End");
    expect(await focusedRow()).toBe(4);
    await page.keyboard.press("Home");
    await page.keyboard.press("ArrowUp");
    await expect(page.getByTestId("supplier-search")).toBeFocused();

    // Esc leaves the field; Alt+M reaches the menu; Alt+G opens Go To.
    await page.keyboard.press("Escape");
    await page.keyboard.press("Alt+m");
    expect(await page.evaluate(() => Boolean(document.activeElement?.closest("nav[aria-label=Main]")))).toBe(true);
    await page.keyboard.press("Alt+g");
    await expect(page.getByRole("dialog")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByRole("dialog")).toBeHidden();

    // F1 shows the shortcut sheet.
    await page.keyboard.press("F1");
    await expect(page.getByTestId("shortcut-sheet")).toBeVisible();
    await page.keyboard.press("Escape");

    // C is "New": here it opens the Add supplier page.
    await page.locator("#main").focus();
    await page.keyboard.press("c");
    await expect(page).toHaveURL(/\/masters\/suppliers\/new\/$/, { timeout: 30_000 });

    // A new page starts in its first field; Enter moves on and Shift+Enter goes back.
    const active = () => page.evaluate(() => (document.activeElement as HTMLInputElement | null)?.name || document.activeElement?.id || "");
    await expect.poll(() => page.evaluate(() => document.activeElement?.tagName), { timeout: 15_000 }).toBe("INPUT");
    const first = await active();
    await page.keyboard.type("Keyboard Test Traders");
    await page.keyboard.press("Enter");
    await expect.poll(active).not.toBe(first);
    await page.keyboard.press("Shift+Enter");
    await expect.poll(active).toBe(first);
  });
});
