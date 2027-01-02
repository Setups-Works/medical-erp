import { useMemo } from "react";
import { Linking, Platform } from "react-native";
import { useToast } from "@/ui";

const INDIA = "91";

/** The first address some app on the phone opens. */
async function first(...urls: string[]): Promise<boolean> {
  for (const url of urls) {
    try {
      await Linking.openURL(url);
      return true;
    } catch {
      // No app for it; the next one.
    }
  }
  return false;
}

/** Digits, with the country code; ten digits are an Indian number, as everywhere in the product. */
export function internationalNumber(phone: string): string {
  const digits = phone.replace(/\D/g, "").replace(/^0+/, "");
  return digits.length === 10 ? INDIA + digits : digits;
}

export type Place = { lat: number | string; lng: number | string; name?: string } | { address: string };

/** An iPhone opens Apple Maps, Android the person's own map app, or the web's map where there is none. */
export function mapAddresses(place: Place, os: string = Platform.OS): string[] {
  const point = "lat" in place ? `${place.lat},${place.lng}` : null;
  const query = encodeURIComponent(point ?? ("address" in place ? place.address : ""));
  const name = "lat" in place && place.name ? encodeURIComponent(place.name) : null;
  if (os === "ios") return [point ? `https://maps.apple.com/?ll=${point}&q=${name ?? query}` : `https://maps.apple.com/?q=${query}`];
  return [point ? `geo:${point}?q=${point}${name ? `(${name})` : ""}` : `geo:0,0?q=${query}`, `https://www.google.com/maps/search/?api=1&query=${query}`];
}

/**
 * Other apps: `const open = useOpen(); await open.call(phone)`. True when one opened; otherwise the person reads why. Opening is not
 * doing: a payment counts when the server says so, never because the UPI app opened.
 */
export function useOpen() {
  const toast = useToast();
  return useMemo(() => {
    const tell = async (opened: boolean | Promise<boolean>, problem: string) => {
      if (await opened) return true;
      toast({ text: problem, tone: "critical" });
      return false;
    };
    return {
      /** The server's own link (`SalesPrintView.upiUri`, a counter payment's `url`). */
      upi: (link: string) => tell(link.startsWith("upi://pay?") && first(link), "No app on this phone can open a UPI payment. Show the QR code to the customer instead."),
      call: (phone: string) => tell(!!phone.replace(/\D/g, "") && first(`tel:${phone.replace(/[^\d+]/g, "")}`), "This phone can't make a call."),
      map: (place: Place) => tell(first(...mapAddresses(place)), "No app on this phone can open a map."),
      /** Without a number WhatsApp asks whom to send it to. The server's own sending is `POST /api/v1/crm/invoice-shares`. */
      whatsapp: (text: string, phone = "") => tell(first(`https://wa.me/${internationalNumber(phone)}?text=${encodeURIComponent(text)}`), "Couldn't open WhatsApp on this phone."),
    };
  }, [toast]);
}
