"use client";

import { useMutation } from "@tanstack/react-query";
import { useId, useState, type FormEvent } from "react";

import { Button, ErrorNote } from "@/components/ui";
import type { RevealReason } from "@/lib/api/types";

export const REVEAL_REASONS: Record<RevealReason, string> = {
  CALLING_PATIENT: "Calling the patient",
  CONFIRMING_IDENTITY: "Confirming who they are",
  BOOKING: "Booking or changing a visit",
  UPDATING_DETAILS: "Updating their details",
  OTHER: "Other",
};

type Props = {
  /** What is shown, for screen readers: "Show the number of Asha Verma". */
  label: string;
  onReveal: (reason: RevealReason) => Promise<unknown>;
  defaultReason?: RevealReason;
};

/** Shows a masked value in full after the member of staff says why. The access log keeps the reason. */
export function RevealButton({ label, onReveal, defaultReason = "CALLING_PATIENT" }: Props) {
  const [open, setOpen] = useState(false);
  const id = useId();
  const reveal = useMutation({ mutationFn: onReveal, onSuccess: () => setOpen(false) });
  if (!open) {
    return (
      <Button look="quiet" aria-label={label} onClick={() => setOpen(true)}>
        Show
      </Button>
    );
  }
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    reveal.mutate(new FormData(event.currentTarget).get("reason") as RevealReason);
  }
  return (
    <form onSubmit={submit} aria-label={label} className="mt-1 grid max-w-xs gap-2 rounded-sm border border-rule bg-sheet p-2 text-sm">
      <label htmlFor={id} className="font-medium">
        Why do you need it?
      </label>
      <select id={id} name="reason" defaultValue={defaultReason} className="min-h-10 rounded-sm border border-ink-soft/40 bg-sheet px-2">
        {Object.entries(REVEAL_REASONS).map(([value, text]) => (
          <option key={value} value={value}>
            {text}
          </option>
        ))}
      </select>
      <p className="text-ink-soft">This is recorded in the access log.</p>
      <ErrorNote error={reveal.error} />
      <div className="flex gap-2">
        <Button type="submit" look="primary" busy={reveal.isPending}>
          Show
        </Button>
        <Button look="quiet" onClick={() => setOpen(false)}>
          Cancel
        </Button>
      </div>
    </form>
  );
}

type PhoneProps = {
  /** As the server sends it: only the last four digits. */
  masked: string;
  label: string;
  reveal: (reason: RevealReason) => Promise<string | null | undefined>;
  defaultReason?: RevealReason;
  /** Without it, the number stays masked: for roles that may not reveal it. */
  canReveal?: boolean;
  callText?: string;
};

/** A masked number that becomes a link to call it, once revealed. */
export function MaskedPhone({ masked, label, reveal, defaultReason, canReveal = true, callText = "" }: PhoneProps) {
  const [phone, setPhone] = useState<string | null>();
  if (phone) {
    return (
      <a href={`tel:${phone}`} className="font-semibold text-gentian underline underline-offset-4">
        {callText}
        {phone}
      </a>
    );
  }
  return (
    <span>
      <span aria-label={`${masked.replace(/[^0-9]/g, "")}, the last four digits`}>{masked}</span>{" "}
      {canReveal && <RevealButton label={label} defaultReason={defaultReason} onReveal={async (reason) => setPhone((await reveal(reason)) ?? null)} />}
    </span>
  );
}
