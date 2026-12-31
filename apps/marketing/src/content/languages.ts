/* Words of the app's own phrase book (apps/web/src/locales/phrases.ts), copied as they are. Change them there first. */
export const languages = [
  { code: "en", name: "English" },
  { code: "ta", name: "தமிழ்" },
  { code: "hi", name: "हिन्दी" },
] as const;
export type Lang = (typeof languages)[number]["code"];

export const words = {
  menu: { en: ["Dashboard", "Sales", "Purchase", "Inventory", "Finance", "Reports"], ta: ["முகப்பு", "விற்பனை", "கொள்முதல்", "சரக்கு இருப்பு", "நிதி", "அறிக்கைகள்"], hi: ["डैशबोर्ड", "बिक्री", "खरीद", "इन्वेंटरी", "वित्त", "रिपोर्ट"] },
  title: { en: "POS Billing", ta: "கவுண்டர் பில்லிங்", hi: "काउंटर बिलिंग" },
  customer: { en: "Walk-in customer", ta: "நேரடி வாடிக்கையாளர்", hi: "वॉक-इन ग्राहक" },
  medicine: { en: "Medicine", ta: "மருந்து", hi: "दवा" },
  expiry: { en: "Expiry", ta: "காலாவதி", hi: "एक्सपायरी" },
  qty: { en: "Qty", ta: "அளவு", hi: "मात्रा" },
  amount: { en: "Amount", ta: "தொகை", hi: "राशि" },
  toPay: { en: "Amount to pay", ta: "செலுத்த வேண்டிய தொகை", hi: "देय राशि" },
  cash: { en: "Cash", ta: "ரொக்கம்", hi: "नकद" },
  card: { en: "Card", ta: "அட்டை", hi: "कार्ड" },
  hold: { en: "Hold", ta: "நிறுத்தி வை", hi: "रोकें" },
  save: { en: "Save & print", ta: "சேமித்து அச்சிடு", hi: "सहेजें और प्रिंट करें" },
} as const;
