import { useState } from "react";
import type { FormEvent } from "react";
import { Alert, Modal, Spinner } from "../../components/ui";
import { api } from "../../api";
export type Field = {
  name: string;
  label: string;
  type?: string;
  required?: boolean;
  value?: string | number;
  options?: { id: string; name: string }[];
  step?: string;
  min?: string;
  max?: string;
  hint?: string;
};
export function ResourceForm({
  title,
  fields,
  path,
  method = "POST",
  initial = {},
  transform,
  close,
  saved,
  idempotent = false,
}: {
  title: string;
  fields: Field[];
  path: string;
  method?: string;
  initial?: Record<string, unknown>;
  transform?: (input: Record<string, unknown>) => Record<string, unknown>;
  close: () => void;
  saved: (result: unknown) => void;
  idempotent?: boolean;
}) {
  const [busy, setBusy] = useState(false),
    [error, setError] = useState(""),
    [result, setResult] = useState<{
      temporaryPassword: string;
      email: string;
    } | null>(null),
    [key] = useState(() => crypto.randomUUID());
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError("");
    try {
      let values: Record<string, unknown> = {
        ...initial,
        ...Object.fromEntries(new FormData(e.currentTarget)),
      };
      for (const f of fields) {
        if (f.type === "number")
          values[f.name] = values[f.name] === "" ? 0 : values[f.name];
        if (f.type === "json")
          values[f.name] = JSON.parse(String(values[f.name] || "{}"));
      }
      if (transform) values = transform(values);
      const r = await api(path, {
        method,
        headers: idempotent ? { "Idempotency-Key": key } : {},
        body: JSON.stringify(values),
      });
      saved(r);
      if (r && typeof r === "object" && "temporaryPassword" in r)
        setResult(r as { temporaryPassword: string; email: string });
      else close();
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <Modal
      title={result ? "Employee credentials" : title}
      subtitle={
        result ? "Shown once. Share securely with the employee." : undefined
      }
      close={close}
    >
      {result ? (
        <div className="credentials">
          <label>
            Email<code>{result.email}</code>
          </label>
          <label>
            Temporary password<code>{result.temporaryPassword}</code>
          </label>
          <p>
            The employee must change this password before accessing business
            data.
          </p>
          <button className="button primary" onClick={close}>
            I’ve saved these details
          </button>
        </div>
      ) : (
        <form className="business-form" onSubmit={submit}>
          {fields.map((f) => (
            <label key={f.name}>
              {f.label}
              {f.options ? (
                <select
                  name={f.name}
                  required={f.required !== false}
                  defaultValue={f.value ?? ""}
                >
                  <option value="" disabled>
                    Select…
                  </option>
                  {f.options.map((o) => (
                    <option key={o.id} value={o.id}>
                      {o.name}
                    </option>
                  ))}
                </select>
              ) : f.type === "json" ? (
                <textarea
                  name={f.name}
                  rows={4}
                  defaultValue={f.value ?? "{}"}
                  required
                />
              ) : (
                <input
                  name={f.name}
                  type={f.type || "text"}
                  defaultValue={f.value ?? ""}
                  required={f.required !== false}
                  step={f.step}
                  min={f.min}
                  max={f.max}
                  maxLength={f.type === "email" ? 254 : 240}
                />
              )}
              {f.hint && <small className="field-hint">{f.hint}</small>}
            </label>
          ))}
          {error && <Alert>{error}</Alert>}
          <div className="modal-actions">
            <button type="button" className="button secondary" onClick={close}>
              Cancel
            </button>
            <button className="button primary" disabled={busy}>
              {busy ? <Spinner /> : "Save record"}
            </button>
          </div>
        </form>
      )}
    </Modal>
  );
}
