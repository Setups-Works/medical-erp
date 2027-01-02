import { Activity, Notification, User } from "./models";
import { publish } from "./events";
import { hubUrl, mailEnabled, sendMail } from "./mail";

export async function logActivity(a: { boardId?: string; taskId?: string; actor: string; action: string; detail?: string }) {
  await Activity.create(a);
}

export async function notify(n: {
  users: string[];
  actor: string;
  type: "assigned" | "mentioned" | "commented" | "review";
  text: string;
  boardId?: string;
  taskId?: string;
  href?: string;
}) {
  const targets = [...new Set(n.users.map(String))].filter((u) => u !== n.actor);
  if (!targets.length) return;
  await Notification.insertMany(targets.map((user) => ({ user, actor: n.actor, type: n.type, text: n.text, boardId: n.boardId, taskId: n.taskId, href: n.href })));
  for (const userId of targets) publish({ type: "notification", userId });
  if (EMAILED.has(n.type) && process.env.HUB_EMAIL_NOTIFICATIONS === "true") await emailNotification(targets, n);
}

/**
 * Notifications are in-app only. Email for these types is opt-in (HUB_EMAIL_NOTIFICATIONS=true), off by default so the
 * hub never emails the team on its own. Plain comments are never emailed. Password reset mail is separate (SMTP only).
 */
const EMAILED = new Set(["assigned", "mentioned", "review"]);

async function emailNotification(targets: string[], n: { text: string; boardId?: string; taskId?: string; href?: string }) {
  if (!mailEnabled()) return;
  const users = await User.find({ _id: { $in: targets }, active: true }).select("email").lean();
  const link = n.boardId ? hubUrl(`/boards/${n.boardId}${n.taskId ? `?task=${n.taskId}` : ""}`) : hubUrl(n.href || "/");
  await Promise.all(
    users.map((u) => sendMail({ to: u.email, subject: `[Marunthagam Hub] ${n.text}`, text: `${n.text}\n\nOpen it: ${link}\n\n— Marunthagam Hub` })),
  );
}

/** Finds @mentions by first name (case-insensitive), e.g. "@kamesh can you check?" */
export async function findMentions(body: string): Promise<string[]> {
  const names = [...body.matchAll(/@([a-z][a-z0-9_-]{1,30})/gi)].map((m) => m[1].toLowerCase());
  if (!names.length) return [];
  const users = await User.find({ active: true }).select("name").lean();
  return users.filter((u) => names.includes(u.name.split(" ")[0].toLowerCase())).map((u) => String(u._id));
}
