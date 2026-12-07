export function escPos(text: string, width: 58 | 80 = 80) {
  const safe = text.replace(/[^\x20-\x7e\n]/g, "?");
  return new Uint8Array([
    27,
    64,
    27,
    97,
    0,
    ...new TextEncoder().encode(
      `${safe}\n${"-".repeat(width === 58 ? 32 : 48)}\n\n\n`,
    ),
    29,
    86,
    65,
    3,
  ]);
}
export type PrinterSink = {
  name: string;
  write: (bytes: Uint8Array) => Promise<void>;
  close: () => void;
};
let activePrinter: PrinterSink | null = null;
export function getPrinter() {
  return activePrinter;
}
export function setPrinter(printer: PrinterSink | null) {
  activePrinter?.close();
  activePrinter = printer;
}

/** A successful USB transfer may still be short; never drop the remaining bytes. */
export async function writeUsbBytes(
  transfer: (
    bytes: Uint8Array,
  ) => Promise<{ status: string; bytesWritten: number }>,
  bytes: Uint8Array,
) {
  let offset = 0;
  while (offset < bytes.length) {
    const chunk = bytes.slice(offset, offset + 1024);
    const result = await transfer(chunk);
    if (
      result.status !== "ok" ||
      !Number.isInteger(result.bytesWritten) ||
      result.bytesWritten <= 0 ||
      result.bytesWritten > chunk.length
    )
      throw new Error(
        "Printer transfer failed or made no progress. Inspect the physical receipt before retrying.",
      );
    offset += result.bytesWritten;
  }
}
