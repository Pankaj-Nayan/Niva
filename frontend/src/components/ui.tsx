"use client";

import { usePathname } from "next/navigation";
import {
  useEffect,
  useId,
  useRef,
  type ButtonHTMLAttributes,
  type FormEvent,
  type InputHTMLAttributes,
  type ReactNode,
  type SelectHTMLAttributes,
} from "react";

import { ApiError } from "@/lib/api/errors";
import { sectionOf } from "@/lib/auth/staff-menu";

type ButtonProps = ButtonHTMLAttributes<HTMLButtonElement> & {
  look?: "primary" | "plain" | "danger" | "quiet";
  busy?: boolean;
};

const LOOKS = {
  // The light at the top lies over a flat colour, so the colour under it can change smoothly
  primary: "bg-accent bg-linear-to-b from-white/12 to-transparent text-white shadow-button hover:bg-accent-deep",
  plain: "border border-ink-soft/55 bg-paper hover:border-accent hover:bg-white hover:text-accent hover:shadow-card",
  danger: "border border-iodine/50 bg-sheet text-iodine hover:bg-iodine-tint",
  quiet: "text-accent underline-offset-4 hover:underline",
};

export function Button({ look = "plain", busy = false, className = "", children, ...props }: ButtonProps) {
  return (
    <button
      type="button"
      {...props}
      disabled={props.disabled || busy}
      aria-busy={busy || undefined}
      className={`min-h-11 rounded-xl font-semibold disabled:opacity-55 ${look === "quiet" ? "px-1" : "px-4"} ${LOOKS[look]} ${className}`}
    >
      {children}
    </button>
  );
}

const CONTROL =
  "min-h-11 w-full rounded-xl border border-ink-soft/70 bg-sheet px-3 placeholder:text-ink-soft aria-invalid:border-iodine aria-invalid:bg-iodine-tint/40";

type FieldProps = { label: string; name: string; hint?: string; error?: unknown };

/** Shows the message for this field if `error` is a validation error. */
function useField({ name, hint, error }: FieldProps) {
  const id = useId();
  const message = error instanceof ApiError ? error.fields[name] : undefined;
  const note = message ?? hint;
  return {
    id,
    note,
    failed: message !== undefined,
    control: { id, name, "aria-invalid": message !== undefined || undefined, "aria-describedby": note ? `${id}-note` : undefined },
  };
}

function FieldFrame({ label, field, children }: { label: string; field: ReturnType<typeof useField>; children: ReactNode }) {
  return (
    <div>
      <label htmlFor={field.id} className="mb-1 block font-medium">
        {label}
      </label>
      {children}
      {field.note && (
        <p id={`${field.id}-note`} className={`mt-1 text-sm ${field.failed ? "text-iodine" : "text-ink-soft"}`}>
          {field.note}
        </p>
      )}
    </div>
  );
}

export function TextField({ label, hint, error, ...props }: FieldProps & InputHTMLAttributes<HTMLInputElement>) {
  const field = useField({ label, name: props.name, hint, error });
  return (
    <FieldFrame label={label} field={field}>
      <input {...props} {...field.control} className={CONTROL} />
    </FieldFrame>
  );
}

export function SelectField({ label, hint, error, children, ...props }: FieldProps & SelectHTMLAttributes<HTMLSelectElement>) {
  const field = useField({ label, name: props.name, hint, error });
  return (
    <FieldFrame label={label} field={field}>
      <select {...props} {...field.control} className={CONTROL}>
        {children}
      </select>
    </FieldFrame>
  );
}

export function ErrorNote({ error, retry }: { error: unknown; retry?: () => void }) {
  if (!error) {
    return null;
  }
  return (
    <div role="alert" className="flex flex-wrap items-center gap-3 rounded-xl border border-iodine/30 border-l-4 border-l-iodine bg-iodine-tint px-4 py-2">
      <p>{error instanceof ApiError ? error.message : "This page could not be loaded. Reload it to try again."}</p>
      {retry && (
        <Button look="quiet" onClick={retry}>
          Try again
        </Button>
      )}
    </div>
  );
}

/** The part of the workspace the page belongs to, its name, a line on what it is for, and what can be done on it. */
export function PageHeader({ title, lead, children }: { title: string; lead?: string; children?: ReactNode }) {
  const section = sectionOf(usePathname());
  return (
    <header className="mb-6 flex flex-wrap items-end justify-between gap-x-6 gap-y-3">
      <div className="min-w-0">
        {section && <p className="eyebrow mb-1">{section}</p>}
        <h1>{title}</h1>
        {lead && <p className="mt-2 max-w-[65ch] text-ink-soft">{lead}</p>}
      </div>
      {children && <div className="flex flex-wrap items-center gap-3">{children}</div>}
    </header>
  );
}

export function Loading({ what }: { what: string }) {
  return (
    <p role="status" className="py-6 text-ink-soft">
      Loading {what}
    </p>
  );
}

export function Empty({ children }: { children: ReactNode }) {
  return <p className="panel px-5 py-8 text-ink-soft">{children}</p>;
}

type Tone = "neutral" | "good" | "attention" | "active";

const TONES: Record<Tone, string> = {
  neutral: "bg-rule/60 text-ink-soft",
  good: "bg-linen text-linen-deep",
  attention: "bg-iodine-tint text-iodine",
  active: "bg-accent-tint text-accent",
};

export function Tag({ tone, children }: { tone: Tone; children: ReactNode }) {
  return <span className={`inline-block rounded-full px-2.5 text-sm font-medium ${TONES[tone]}`}>{children}</span>;
}

/** On narrow screens each row becomes a block, with the column names in front of the values. */
export function Table({ label, columns, children }: { label: string; columns: string[]; children: ReactNode }) {
  return (
    <div className="panel overflow-x-auto">
    <table className="w-full border-collapse text-left max-md:block">
      <caption className="sr-only">{label}</caption>
      <thead className="max-md:sr-only">
        <tr className="border-b border-rule text-sm text-ink-soft">
          {columns.map((column) => (
            <th key={column} scope="col" className="px-4 py-3 font-medium">
              {column}
            </th>
          ))}
        </tr>
      </thead>
      <tbody className="max-md:block">{children}</tbody>
    </table>
    </div>
  );
}

export function Row({ children }: { children: ReactNode }) {
  return <tr className="border-b border-rule last:border-b-0 hover:bg-white/45 max-md:block max-md:py-3">{children}</tr>;
}

export function Cell({ label, children }: { label?: string; children: ReactNode }) {
  return (
    <td className="px-4 py-2.5 align-middle max-md:block max-md:py-1">
      {label && <span className="mr-2 text-sm text-ink-soft md:hidden">{label}</span>}
      {children}
    </td>
  );
}

/** A modal that is mounted while open. The browser keeps the focus inside and closes it on Escape. */
export function Dialog({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  useEffect(() => {
    const dialog = ref.current;
    if (dialog && !dialog.open) {
      dialog.showModal();
    }
  }, []);
  return (
    <dialog
      ref={ref}
      aria-labelledby={titleId}
      onClose={onClose}
      className="m-auto max-h-[92dvh] w-[min(34rem,calc(100vw-1.5rem))] overflow-y-auto rounded-card bg-sheet p-6 text-ink shadow-card"
    >
      <div className="mb-4 flex items-start justify-between gap-4">
        <h2 id={titleId}>{title}</h2>
        <Button look="quiet" onClick={() => ref.current?.close()}>
          Close
        </Button>
      </div>
      {children}
    </dialog>
  );
}

type FormProps = {
  onSubmit: (values: FormData) => void;
  submit: string;
  busy: boolean;
  error?: unknown;
  disabled?: boolean;
  children: ReactNode;
};

/** The browser checks required fields and formats; everything else is up to the backend. */
export function Form({ onSubmit, submit, busy, error, disabled, children }: FormProps) {
  function handle(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    onSubmit(new FormData(event.currentTarget));
  }
  return (
    <form onSubmit={handle} className="grid gap-4">
      {children}
      <ErrorNote error={error} />
      <div>
        <Button type="submit" look="primary" busy={busy} disabled={disabled}>
          {submit}
        </Button>
      </div>
    </form>
  );
}

/** A trimmed form value; undefined if empty. */
export function text(values: FormData, name: string): string | undefined {
  const value = values.get(name);
  return typeof value === "string" && value.trim() ? value.trim() : undefined;
}
