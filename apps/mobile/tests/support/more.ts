/** Made-up answers for the person's own choices, for the tests and the flows. */
const CHOICES = [{ code: "EN", label: "English" }, { code: "TA", label: "தமிழ்" }, { code: "HI", label: "हिन्दी" }];
/** `own`: null follows the business, which has chosen English. */
export const languageAnswer = (own: string | null = null) => ({ language: own ?? "EN", own: own ?? undefined, business: "EN", choices: CHOICES });

const at = { signedInAt: "2026-12-20T03:30:00Z", lastUsedAt: "2027-01-02T03:30:00Z", ip: "192.0.2.10" };
export const sessionsAnswer = () => [
  { id: "s1", device: "MarunthagamApp (iPhone; iOS)", current: true, ...at },
  { id: "s2", device: "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/149.0.0.0 Safari/537.36", current: false, ...at },
  { id: "s3", device: "Mozilla/5.0 (X11; Linux x86_64; rv:150.0) Gecko/20100101 Firefox/150.0", current: false, ...at },
];
