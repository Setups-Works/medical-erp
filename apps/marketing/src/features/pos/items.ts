/* Sample medicines for the practice counter. Prices are per strip or pack, in paise, including 5% GST. */
export type Item = { id: string; name: string; salt: string; pack: string; mrp: number; batch: string; exp: string; near?: boolean; rx?: boolean };

export const items: Item[] = [
  { id: "pcm", name: "Paracetamol 650", salt: "Paracetamol", pack: "Strip of 10", mrp: 3200, batch: "PX204", exp: "08/28" },
  { id: "ctz", name: "Cetirizine 10", salt: "Cetirizine", pack: "Strip of 10", mrp: 3800, batch: "CT118", exp: "03/28" },
  { id: "cfx", name: "Cefixime 200", salt: "Cefixime", pack: "Strip of 10", mrp: 10920, batch: "CF2291", exp: "02/27", near: true, rx: true },
  { id: "ors", name: "ORS sachet", salt: "Oral rehydration salts", pack: "Sachet", mrp: 2200, batch: "OR077", exp: "11/27" },
  { id: "pan", name: "Pantoprazole 40", salt: "Pantoprazole", pack: "Strip of 15", mrp: 9600, batch: "PT0922", exp: "01/28" },
  { id: "met", name: "Metformin 500", salt: "Metformin", pack: "Strip of 20", mrp: 4500, batch: "MF331", exp: "06/28" },
  { id: "tel", name: "Telmisartan 40", salt: "Telmisartan", pack: "Strip of 15", mrp: 7200, batch: "TL540", exp: "05/28" },
  { id: "lev", name: "Levofloxacin 500", salt: "Levofloxacin", pack: "Strip of 10", mrp: 8400, batch: "LV118", exp: "12/27", rx: true },
  { id: "cal", name: "Calcium with vitamin D3", salt: "Calcium carbonate, cholecalciferol", pack: "Strip of 15", mrp: 11200, batch: "CA902", exp: "09/28" },
  { id: "tel-gel", name: "Diclofenac gel 30 g", salt: "Diclofenac", pack: "Tube", mrp: 8800, batch: "DG045", exp: "07/28" },
];

export const GST_RATE = 5;
