import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Sidebar on counter PCs: going to another page folds the panel to the rail, and pointing at the rail shows a group's pages in a
 * fly-out beside the rail (the dashboard demo's hover). Runs on the counter-pc project only (the phone has no rail).
 */
test.describe("sidebar folds on navigation and flies out on hover", () => {
  test("fold on navigation, fly-out on hover", async ({ page }, info) => {
    test.skip(info.project.name !== "counter-pc", "the rail only exists on counter PCs");
    await signUpThroughForm(page);
    await page.goto("/dashboard/");
    const sidebar = page.getByTestId("sidebar");
    await expect(sidebar).toHaveAttribute("data-state", "open");

    // Moving to another page folds it, even with the pointer still over the sidebar.
    await sidebar.getByRole("link", { name: "Activity timeline" }).click();
    await expect(page).toHaveURL(/\/activity\/$/);
    await expect(sidebar).toHaveAttribute("data-state", "rail");

    // Pointing at a group's icon shows its pages in a fly-out beside the rail; leaving closes it.
    await page.mouse.move(700, 300);
    await sidebar.getByRole("button", { name: "Purchase" }).hover();
    const fly = page.getByTestId("sidebar-flyout");
    await expect(fly).toBeVisible();
    await expect(fly.getByRole("link", { name: "Goods Received" })).toBeVisible();
    await fly.hover(); // moving onto the fly-out keeps it open
    await expect(fly).toBeVisible();
    await fly.getByRole("link", { name: "Goods Received" }).click();
    await expect(page).toHaveURL(/\/purchase\/grn\/$/);
    await expect(fly).toBeHidden();
    await expect(sidebar).toHaveAttribute("data-state", "rail");
  });
});
