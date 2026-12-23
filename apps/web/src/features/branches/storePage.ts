/** In the API's order: day 1 is Monday. */
export const WEEKDAYS = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"];

/** A WhatsApp chat with the shop, with the order typed in. The customer sends it from their own phone. */
export const orderLink = (whatsapp: string, order: string) => `https://wa.me/${whatsapp.replace(/\D/g, "")}?text=${encodeURIComponent(`Order: ${order.trim()}`)}`;
