export function downloadCsv(name: string, rows: Record<string, unknown>[]) {
  const columns = Object.keys(rows[0] || {}),
    cell = (v: unknown) => {
      let value = String(v ?? "");
      if (typeof v === "string" && /^[=+\-@\t\r]/.test(value))
        value = "'" + value;
      return `"${value.replaceAll('"', '""')}"`;
    };
  const blob = new Blob(
      [
        "\uFEFF" +
          [
            columns.map(cell).join(","),
            ...rows.map((r) => columns.map((c) => cell(r[c])).join(",")),
          ].join("\r\n"),
      ],
      { type: "text/csv;charset=utf-8" },
    ),
    url = URL.createObjectURL(blob),
    a = document.createElement("a");
  a.href = url;
  a.download = name;
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
