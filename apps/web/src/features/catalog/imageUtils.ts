/** Photo types the API accepts (it checks the bytes too; this only saves a round trip). */
export const IMAGE_TYPES = ["image/jpeg", "image/png"] as const;

const mb = (bytes: number) => `${Math.round((bytes / 1_048_576) * 10) / 10} MB`;

/** What is wrong with a picked file, in words for the person, or null when it can be uploaded. */
export function imageProblem(file: { name: string; type: string; size: number }, maxBytes: number): string | null {
  if (!(IMAGE_TYPES as readonly string[]).includes(file.type)) return `${file.name} isn't a JPEG or PNG photo.`;
  if (file.size === 0) return `${file.name} is empty.`;
  if (file.size > maxBytes) return `${file.name} is larger than ${mb(maxBytes)}.`;
  return null;
}

/** The first problem among the picked files, counting the ones already there against the limit. */
export function photoBatchProblem(files: { name: string; type: string; size: number }[], alreadyThere: number, maxPerItem: number, maxBytes: number): string | null {
  if (alreadyThere + files.length > maxPerItem) return `A medicine can have up to ${maxPerItem} photos.`;
  for (const f of files) {
    const problem = imageProblem(f, maxBytes);
    if (problem) return problem;
  }
  return null;
}
