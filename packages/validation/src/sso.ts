import { z } from "zod";

// Single sign-on (PLT-33, PLT-34). The same rules as the API and the database; the API also checks that addresses are public https.
const httpsUrl = z.string().trim().max(500).regex(/^https:\/\/[^\s]+$/, "Give a public https address.");
const domain = /^[a-z0-9-]+(\.[a-z0-9-]+)+$/;

export const ssoDomains = (text: string) => [...new Set(text.split(/[\s,]+/).map((d) => d.trim().toLowerCase()).filter(Boolean))];

export const ssoSettingsForm = z
  .object({
    protocol: z.enum(["OIDC", "SAML"]),
    enabled: z.boolean(),
    enforced: z.boolean(),
    justInTime: z.boolean(),
    defaultRole: z.string(),
    domains: z.string().max(5000).refine((v) => ssoDomains(v).length <= 50 && ssoDomains(v).every((d) => domain.test(d)), "Give email domains such as example.com."),
    oidcIssuer: z.string(),
    oidcClientId: z.string().max(300),
    oidcClientSecret: z.string().max(1000),
    samlEntityId: z.string().max(500),
    samlSsoUrl: z.string(),
    samlCertificate: z.string().max(8000),
  })
  .superRefine((v, ctx) => {
    const need = (path: string, message: string) => ctx.addIssue({ code: "custom", path: [path], message });
    if (v.protocol === "OIDC") {
      if (!httpsUrl.safeParse(v.oidcIssuer).success) need("oidcIssuer", "Give a public https address.");
      if (!v.oidcClientId.trim()) need("oidcClientId", "Give the client id.");
    } else {
      if (!v.samlEntityId.trim()) need("samlEntityId", "Give the provider's entity id.");
      if (!httpsUrl.safeParse(v.samlSsoUrl).success) need("samlSsoUrl", "Give a public https address.");
      if (!v.samlCertificate.trim()) need("samlCertificate", "Paste the provider's signing certificate.");
    }
    if (v.enforced && !v.enabled) need("enforced", "Switch single sign-on on before enforcing it.");
    if (v.justInTime && !v.defaultRole) need("defaultRole", "Choose the role new people get.");
    if (v.justInTime && ssoDomains(v.domains).length === 0) need("domains", "Give at least one email domain.");
  });
