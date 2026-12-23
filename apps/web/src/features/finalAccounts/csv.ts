/** Downloads rows as CSV. A cell that a spreadsheet would run as a formula is quoted out; plain negative amounts stay. */
export function csvText(rows: string[][]): string {
  const cell = (value: string) => {
    const safe = /^[=+@]|^-(?![0-9.]+$)/.test(value) ? `'${value}` : value;
    return `"${safe.replaceAll('"', '""')}"`;
  };
  return rows.map((r) => r.map(cell).join(",")).join("\r\n");
}

export function downloadCsv(name: string, rows: string[][]) {
  const url = URL.createObjectURL(new Blob([csvText(rows)], { type: "text/csv" }));
  const link = document.createElement("a");
  link.href = url;
  link.download = name;
  link.click();
  URL.revokeObjectURL(url);
}
