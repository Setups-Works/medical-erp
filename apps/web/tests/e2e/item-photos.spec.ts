import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

// A few header bytes are enough: the mock (like the API) finds the type from the bytes.
const PNG = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 1, 2, 3, 4]);

/**
 * Medicine photos (CAT-13) on the MSW mocks: photos picked on the Add medicine form are saved with the medicine, shown
 * on its page and can be removed; a file that is not JPEG or PNG is refused with its name. Synthetic bytes only.
 */
test.describe("medicine photos", () => {
  test("photos picked on the form are saved with the medicine, shown and removed", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/");
    await page.getByTestId("item-add-link").click();
    await page.getByTestId("add-name").fill("Photo Tablet Sample");

    const staged = page.getByTestId("staged-photos");
    await staged.getByTestId("staged-photo-input").setInputFiles({ name: "notes.txt", mimeType: "text/plain", buffer: Buffer.from("hello") });
    await expect(staged.getByText("notes.txt isn't a JPEG or PNG photo.")).toBeVisible();
    await staged.getByTestId("staged-photo-input").setInputFiles({ name: "front.png", mimeType: "image/png", buffer: PNG });
    await expect(staged.getByText("front.png")).toBeVisible();
    await expect(staged).toContainText("1 of 5");

    await page.keyboard.press("Control+s");
    await expect(page.getByRole("heading", { name: "Photo Tablet Sample" })).toBeVisible();
    const photos = page.getByTestId("item-images");
    await expect(photos.getByText("Main photo")).toBeVisible();
    await expect(photos.getByRole("img", { name: "front.png" })).toBeVisible();

    await photos.getByTestId("photo-input").setInputFiles({ name: "side.png", mimeType: "image/png", buffer: PNG });
    await expect(photos.getByRole("img", { name: "side.png" })).toBeVisible();
    await expect(photos).toContainText("2 of 5");

    await photos.getByRole("button", { name: "Remove front.png" }).click();
    await expect(photos.getByRole("img", { name: "front.png" })).toBeHidden();
    await expect(photos.getByText("Main photo")).toBeVisible();
    await expect(photos).toContainText("1 of 5");
  });

  test("the limit is enforced on the medicine page", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/");
    await page.getByTestId("item-add-link").click();
    await page.getByTestId("add-name").fill("Many Photos Sample");
    await page.keyboard.press("Control+s");
    await expect(page.getByRole("heading", { name: "Many Photos Sample" })).toBeVisible();

    const photos = page.getByTestId("item-images");
    for (let i = 1; i <= 5; i++) await photos.getByTestId("photo-input").setInputFiles({ name: `p${i}.png`, mimeType: "image/png", buffer: PNG });
    await expect(photos).toContainText("5 of 5");
    await expect(photos.getByTestId("add-photo")).toBeDisabled();
  });
});
