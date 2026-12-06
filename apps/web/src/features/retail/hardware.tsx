import { useState } from "react";
import { Bluetooth, Printer, Usb } from "lucide-react";
import { Alert } from "../../components/ui";
interface UsbEndpoint {
  direction: string;
  endpointNumber: number;
  type: string;
}
interface UsbAlternate {
  interfaceClass: number;
  alternateSetting: number;
  endpoints: UsbEndpoint[];
}
interface UsbDevice {
  productName?: string;
  configuration?: {
    interfaces: { interfaceNumber: number; alternates: UsbAlternate[] }[];
  };
  open(): Promise<void>;
  selectConfiguration(n: number): Promise<void>;
  claimInterface(n: number): Promise<void>;
  selectAlternateInterface(n: number, setting: number): Promise<void>;
  transferOut(endpoint: number, data: Uint8Array): Promise<{ status: string }>;
  close(): Promise<void>;
}
interface BleCharacteristic {
  writeValueWithResponse(value: Uint8Array): Promise<void>;
}
interface BleDevice {
  name?: string;
  gatt?: {
    connect(): Promise<{
      getPrimaryService(id: string | number): Promise<{
        getCharacteristic(id: string | number): Promise<BleCharacteristic>;
      }>;
    }>;
    disconnect(): void;
  };
}
import { escPos, getPrinter, setPrinter } from "./escpos";
import type { PrinterSink } from "./escpos";
export function HardwarePanel() {
  const [status, setStatus] = useState(""),
    [error, setError] = useState(""),
    [writer, setWriter] = useState<PrinterSink | null>(getPrinter),
    [width, setWidth] = useState<58 | 80>(80),
    [service, setService] = useState("0000ffe0-0000-1000-8000-00805f9b34fb"),
    [characteristic, setCharacteristic] = useState(
      "0000ffe1-0000-1000-8000-00805f9b34fb",
    );
  function choose(value: PrinterSink | null) {
    setPrinter(value);
    setWriter(value);
  }
  async function usb() {
    setError("");
    try {
      const api = (
        navigator as Navigator & {
          usb?: {
            requestDevice(options: {
              filters: { classCode: number }[];
            }): Promise<UsbDevice>;
          };
        }
      ).usb;
      if (!api)
        throw new Error(
          "WebUSB is not available in this browser. Use a supported Chromium browser or the system print dialog.",
        );
      const device = await api.requestDevice({ filters: [{ classCode: 7 }] });
      await device.open();
      if (!device.configuration) await device.selectConfiguration(1);
      const ports =
        device.configuration?.interfaces.flatMap((i) =>
          i.alternates
            .filter((a) => a.interfaceClass === 7)
            .map((a) => ({ i, a })),
        ) || [];
      const port = ports.find((p) =>
        p.a.endpoints.some((e) => e.direction === "out" && e.type === "bulk"),
      );
      if (!port)
        throw new Error(
          "No compatible USB Printer Class bulk output endpoint.",
        );
      const endpoint = port.a.endpoints.find(
        (e) => e.direction === "out" && e.type === "bulk",
      )!;
      await device.claimInterface(port.i.interfaceNumber);
      await device.selectAlternateInterface(
        port.i.interfaceNumber,
        port.a.alternateSetting,
      );
      choose({
        name: device.productName || "USB printer",
        write: async (bytes) => {
          for (let i = 0; i < bytes.length; i += 1024) {
            const result = await device.transferOut(
              endpoint.endpointNumber,
              bytes.slice(i, i + 1024),
            );
            if (result.status !== "ok")
              throw new Error("Printer rejected the data.");
          }
        },
        close: () => void device.close(),
      });
      setStatus(
        "USB endpoint connected. Use test print to verify this physical device.",
      );
    } catch (e) {
      setError((e as Error).message);
    }
  }
  async function bluetooth() {
    setError("");
    try {
      const api = (
        navigator as Navigator & {
          bluetooth?: {
            requestDevice(options: {
              acceptAllDevices: boolean;
              optionalServices: string[];
            }): Promise<BleDevice>;
          };
        }
      ).bluetooth;
      if (!api)
        throw new Error(
          "Web Bluetooth is not available. Classic Bluetooth SPP printers are not supported by browser Bluetooth APIs.",
        );
      const device = await api.requestDevice({
        acceptAllDevices: true,
        optionalServices: [service],
      });
      const server = await device.gatt?.connect();
      if (!server) throw new Error("Bluetooth GATT is unavailable.");
      const output = await (
        await server.getPrimaryService(service)
      ).getCharacteristic(characteristic);
      choose({
        name: device.name || "BLE printer",
        write: async (bytes) => {
          for (let i = 0; i < bytes.length; i += 20)
            await output.writeValueWithResponse(bytes.slice(i, i + 20));
        },
        close: () => device.gatt?.disconnect(),
      });
      setStatus(
        "GATT output connected. Actual ESC/POS compatibility still requires a test print.",
      );
    } catch (e) {
      setError((e as Error).message);
    }
  }
  async function send(drawer = false) {
    if (!writer) return;
    try {
      if (
        drawer &&
        !window.confirm(
          "Pulse the connected cash drawer now? Only use this with a compatible ESC/POS drawer.",
        )
      )
        return;
      await writer.write(
        drawer
          ? new Uint8Array([27, 112, 0, 25, 250])
          : escPos(
              `SMART DUKAAN POS\nPrinter connection test\n${new Date().toISOString()}\n${width}mm receipt layout\nSMART BUSINESS. SIMPLE MANAGEMENT.`,
              width,
            ),
      );
      setStatus(
        drawer
          ? "Drawer pulse sent. Check the physical drawer."
          : "Print data sent. Check the physical printout before using this device.",
      );
    } catch (e) {
      setError((e as Error).message);
    }
  }
  return (
    <section className="panel hardware-panel">
      <div className="panel-heading">
        <div>
          <h3>Hardware connections</h3>
          <p>
            Real browser transport adapters. No physical device has been
            certified in this environment.
          </p>
        </div>
        <Printer size={20} />
      </div>
      <div className="hardware-body">
        <p>
          USB and Bluetooth HID scanners work as keyboard input in the POS
          search field. For ordinary printing, open an invoice and use the
          system print dialog. Direct adapters below require HTTPS, user
          permission, and compatible hardware.
        </p>
        <div className="hardware-actions">
          <button className="button secondary" onClick={() => void usb()}>
            <Usb size={15} /> Select USB printer
          </button>
          <button className="button secondary" onClick={() => void bluetooth()}>
            <Bluetooth size={15} /> Select BLE printer
          </button>
          <select
            aria-label="Thermal printer width"
            value={width}
            onChange={(e) => setWidth(Number(e.target.value) as 58 | 80)}
          >
            <option value="58">58 mm</option>
            <option value="80">80 mm</option>
          </select>
        </div>
        <div className="form-grid">
          <label>
            BLE service UUID
            <input
              value={service}
              onChange={(e) => setService(e.target.value)}
            />
          </label>
          <label>
            BLE write characteristic
            <input
              value={characteristic}
              onChange={(e) => setCharacteristic(e.target.value)}
            />
          </label>
        </div>
        <small>
          UUIDs are common serial-over-BLE defaults, not a compatibility
          guarantee. Use your printer’s documented service/characteristic.
          English ASCII output only; Urdu requires a raster-capable driver.
        </small>
        {writer && (
          <div className="hardware-actions">
            <span>{writer.name}</span>
            <button className="button secondary" onClick={() => void send()}>
              Test print
            </button>
            <button
              className="button secondary"
              onClick={() => void send(true)}
            >
              Test cash drawer
            </button>
            <button
              className="text-button"
              onClick={() => {
                choose(null);
                setStatus("Disconnected.");
              }}
            >
              Disconnect
            </button>
          </div>
        )}
        {status && (
          <div className="info-box" role="status">
            {status}
          </div>
        )}
        {error && <Alert>{error}</Alert>}
      </div>
    </section>
  );
}
