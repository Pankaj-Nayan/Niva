import Link from "next/link";
import { useId } from "react";

/**
 * The Niva sign: an arched doorway, as at the entrance of a hospital, in a blue tile. Decorative: the word
 * "Niva" next to it is the name.
 */
export function NivaMark({ className = "size-9" }: { className?: string }) {
  const id = `niva-mark-${useId().replace(/[^a-zA-Z0-9_-]/g, "")}`; // one gradient per sign: no shared ids
  return (
    <svg viewBox="0 0 32 32" aria-hidden="true" className={className}>
      <defs>
        <linearGradient id={id} x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stopColor="#1f74e0" />
          <stop offset="1" stopColor="#0a2350" />
        </linearGradient>
      </defs>
      <rect x="1" y="1" width="30" height="30" rx="8" fill={`url(#${id})`} />
      <path d="M9.5 25V15a6.5 6.5 0 0 1 13 0v10" fill="none" stroke="#fff" strokeWidth="3" strokeLinecap="round" />
      <path d="M14 25v-7.5a2 2 0 0 1 4 0V25" fill="none" stroke="#9fe3f0" strokeWidth="2.2" strokeLinecap="round" />
    </svg>
  );
}

/** The sign with the name in small letters, as a wordmark, linking to the entrance. At least 44px high, as every target. */
export function NivaSign({ href = "/", className = "" }: { href?: string; className?: string }) {
  return (
    <Link href={href} className={`inline-flex min-h-11 items-center gap-2.5 rounded-xl font-display text-2xl font-bold tracking-tight text-navy hover:text-accent ${className}`}>
      <NivaMark className="size-8" />
      niva
    </Link>
  );
}
