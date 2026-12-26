"use client";

import { addDays } from "@/lib/time";

import { Button } from "./ui";

type Props = { day: string; today: string; onChange: (day: string) => void };

export function DayPicker({ day, today, onChange }: Props) {
  return (
    <div role="group" aria-label="Day" className="flex flex-wrap items-center gap-2">
      <Button onClick={() => onChange(addDays(day, -1))}>Previous</Button>
      <input
        type="date"
        aria-label="Show day"
        value={day}
        onChange={(event) => event.target.value && onChange(event.target.value)}
        className="min-h-10 rounded-lg border border-ink-soft/50 bg-sheet px-2"
      />
      <Button onClick={() => onChange(addDays(day, 1))}>Next</Button>
      <Button look="quiet" disabled={day === today} onClick={() => onChange(today)}>
        Today
      </Button>
    </div>
  );
}
