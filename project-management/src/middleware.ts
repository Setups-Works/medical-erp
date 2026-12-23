import { NextResponse, type NextRequest } from "next/server";
import { SESSION_COOKIE, verifySession } from "@/lib/session";

const SIGNED_OUT_PAGES = new Set(["/login", "/forgot-password", "/reset-password"]);

// AI crawlers burn the host's CPU quota. robots.txt asks them to stay away; this refuses the ones that do not listen.
const AI_BOTS = /GPTBot|ChatGPT-User|OAI-SearchBot|ClaudeBot|Claude-User|Claude-SearchBot|anthropic-ai|CCBot|PerplexityBot|Perplexity-User|Bytespider|Amazonbot|meta-externalagent|meta-externalfetcher|cohere-ai|Diffbot|ImagesiftBot|Omgilibot|YouBot|DuckAssistBot|MistralAI-User/i;

/** Refuses AI crawlers, then sends signed-out visitors to /login for every page (API routes check the session themselves). */
export async function middleware(req: NextRequest) {
  if (AI_BOTS.test(req.headers.get("user-agent") ?? "")) return new NextResponse(null, { status: 403 });
  if (req.nextUrl.pathname.startsWith("/api/")) return NextResponse.next();

  const session = await verifySession(req.cookies.get(SESSION_COOKIE)?.value);
  const isPublic = SIGNED_OUT_PAGES.has(req.nextUrl.pathname);
  if (!session && !isPublic) return NextResponse.redirect(new URL("/login", req.url));
  if (session && isPublic) return NextResponse.redirect(new URL("/", req.url));
  return NextResponse.next();
}

export const config = { matcher: ["/((?!_next|favicon.ico|robots.txt|.*\\.svg$).*)"] };
