/*
 * The owner overview's notifications (MOB-01, ADR-0029). It only opens the page when one is tapped: no fetch handler, so
 * nothing is cached and no business data is kept. There is no push: the open page raises the notification.
 */
self.addEventListener("notificationclick", (e) => {
  e.notification.close();
  const url = new URL(e.notification.data?.url ?? "/dashboard/owner/", self.location.origin);
  if (url.origin !== self.location.origin) return;
  e.waitUntil(
    self.clients.matchAll({ type: "window", includeUncontrolled: true }).then((open) => {
      const there = open.find((c) => new URL(c.url).pathname === url.pathname);
      return there ? there.focus() : self.clients.openWindow(url.href);
    }),
  );
});
