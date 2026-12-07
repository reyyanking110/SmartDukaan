import { useEffect, useRef, useState } from "react";
import { BrowserMultiFormatReader } from "@zxing/browser";
import { Alert, Modal, Spinner } from "../../components/ui";
export function Scanner({
  scanned,
  close,
}: {
  scanned: (value: string) => void;
  close: () => void;
}) {
  const video = useRef<HTMLVideoElement>(null),
    [error, setError] = useState(""),
    [ready, setReady] = useState(false);
  const callback = useRef(scanned);
  useEffect(() => {
    callback.current = scanned;
  }, [scanned]);
  useEffect(() => {
    const element = video.current;
    let disposed = false;
    let stop: (() => void) | undefined;
    const reader = new BrowserMultiFormatReader();
    if (!navigator.mediaDevices?.getUserMedia) {
      return;
    }
    void reader
      .decodeFromVideoDevice(undefined, video.current!, (result) => {
        if (result && !disposed) callback.current(result.getText());
      })
      .then((controls) => {
        if (disposed) controls.stop();
        else {
          stop = () => controls.stop();
          setReady(true);
        }
      })
      .catch((e) => {
        if (!disposed)
          setError(
            e instanceof Error ? e.message : "Camera could not be started.",
          );
      });
    return () => {
      disposed = true;
      stop?.();
      const stream = element?.srcObject;
      if (stream instanceof MediaStream)
        stream.getTracks().forEach((t) => t.stop());
    };
  }, []);
  return (
    <Modal
      title="Scan a barcode"
      subtitle="Allow camera access. Keep the code within the frame."
      close={close}
    >
      {!navigator.mediaDevices?.getUserMedia ? (
        <Alert>
          Camera access requires HTTPS and a supported browser. HID scanners
          still work in the search field.
        </Alert>
      ) : (
        <>
          <video className="scanner-video" ref={video} muted playsInline />
          {!ready && !error && (
            <div className="loading-panel">
              <Spinner /> Requesting camera access
            </div>
          )}
          {error && <Alert>{error}</Alert>}
        </>
      )}
    </Modal>
  );
}
