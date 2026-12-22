import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Clone set-up (/admin/clone; PLT-31) on the MSW mocks: pick two branches, see the preview, clone, see the history. Fake data only. */
test.describe("clone set-up", () => {
  test("previews and clones a branch's set-up", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/clone/");
    await expect(page.getByRole("heading", { level: 1, name: "Clone set-up" })).toBeVisible();
    await expect(page.getByTestId("clone-page")).toContainText("Already shared by every branch");
    await page.getByTestId("clone-run").click();
    await expect(page.getByTestId("clone-page")).toContainText("Choose the branch to copy from.");
    await page.getByRole("combobox", { name: "Copy from" }).click();
    await page.getByRole("option", { name: /North shop/ }).click();
    await page.getByRole("combobox", { name: "Copy to" }).click();
    await page.getByRole("option", { name: /West shop/ }).click();
    await expect(page.getByTestId("clone-preview")).toContainText("Will copy");
    await page.getByTestId("clone-run").click();
    await expect(page.getByTestId("clone-page")).toContainText("Choose at least one thing to copy.");
    await page.getByTestId("clone-kind-RACKS").check();
    await page.getByTestId("clone-run").click();
    await expect(page.getByTestId("clone-result")).toContainText("Racks and shelves: 3 copied");
    await expect(page.getByTestId("clone-history")).toContainText("North shop → West shop");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
