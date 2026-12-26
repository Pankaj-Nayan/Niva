"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { Button, Empty, ErrorNote, Loading } from "@/components/ui";
import { api, call } from "@/lib/api/client";
import type { WorkingHours } from "@/lib/api/types";

export const DAYS = [
  { value: "MONDAY", label: "Monday" },
  { value: "TUESDAY", label: "Tuesday" },
  { value: "WEDNESDAY", label: "Wednesday" },
  { value: "THURSDAY", label: "Thursday" },
  { value: "FRIDAY", label: "Friday" },
  { value: "SATURDAY", label: "Saturday" },
  { value: "SUNDAY", label: "Sunday" },
] as const;

const INPUT = "min-h-10 rounded-lg border border-ink-soft/50 bg-sheet px-2";

export function WorkingHoursEditor({ doctorId }: { doctorId: string }) {
  const hours = useQuery({
    queryKey: ["availability", doctorId],
    queryFn: () => call<WorkingHours[]>(api.GET("/api/v1/doctors/{id}/availability", { params: { path: { id: doctorId } } })),
    staleTime: Infinity, // don't replace what is being edited
  });
  return (
    <>
      <ErrorNote error={hours.error} retry={() => void hours.refetch()} />
      {hours.isPending && <Loading what="working hours" />}
      {hours.data && <Editor doctorId={doctorId} saved={hours.data} />}
    </>
  );
}

type Line = WorkingHours & { key: number };

function Editor({ doctorId, saved }: { doctorId: string; saved: WorkingHours[] }) {
  const client = useQueryClient();
  const [lines, setLines] = useState<Line[]>(() => saved.map((hours, key) => ({ ...hours, startTime: hours.startTime.slice(0, 5), endTime: hours.endTime.slice(0, 5), key })));
  const save = useMutation({
    mutationFn: () =>
      call<WorkingHours[]>(
        api.PUT("/api/v1/doctors/{id}/availability", {
          params: { path: { id: doctorId } },
          body: { workingHours: lines.map(({ dayOfWeek, startTime, endTime }) => ({ dayOfWeek, startTime, endTime })) },
        }),
      ),
    onSuccess: async (stored) => {
      client.setQueryData(["availability", doctorId], stored);
      await client.invalidateQueries({ queryKey: ["slots", doctorId] });
    },
  });

  function change(next: Line[]) {
    save.reset();
    setLines(next);
  }

  function add() {
    const previous = lines.at(-1);
    const day = DAYS[Math.min(previous ? DAYS.findIndex((d) => d.value === previous.dayOfWeek) + 1 : 0, 6)] ?? DAYS[0];
    const key = Math.max(-1, ...lines.map((line) => line.key)) + 1;
    change([...lines, { key, dayOfWeek: day.value, startTime: previous?.startTime ?? "09:00", endTime: previous?.endTime ?? "17:00" }]);
  }

  return (
    <form
      onSubmit={(event) => {
        event.preventDefault();
        save.mutate();
      }}
      className="grid gap-3"
    >
      {lines.length === 0 && <Empty>No working hours, so nobody can book this doctor. Add the first day.</Empty>}
      {lines.map((line, index) => {
        const set = (values: Partial<WorkingHours>) => change(lines.map((l) => (l.key === line.key ? { ...l, ...values } : l)));
        const n = index + 1;
        return (
          <div key={line.key} className="flex flex-wrap items-center gap-2">
            <select aria-label={`Day, line ${n}`} value={line.dayOfWeek} onChange={(e) => set({ dayOfWeek: e.target.value as WorkingHours["dayOfWeek"] })} className={INPUT}>
              {DAYS.map(({ value, label }) => (
                <option key={value} value={value}>
                  {label}
                </option>
              ))}
            </select>
            <input aria-label={`From, line ${n}`} type="time" required value={line.startTime} onChange={(e) => set({ startTime: e.target.value })} className={INPUT} />
            <span>to</span>
            <input aria-label={`To, line ${n}`} type="time" required value={line.endTime} onChange={(e) => set({ endTime: e.target.value })} className={INPUT} />
            <Button look="quiet" aria-label={`Remove line ${n}`} onClick={() => change(lines.filter((l) => l.key !== line.key))}>
              Remove
            </Button>
          </div>
        );
      })}
      <ErrorNote error={save.error} />
      <div className="flex flex-wrap items-center gap-3">
        <Button onClick={add}>Add hours</Button>
        <Button type="submit" look="primary" busy={save.isPending}>
          Save hours
        </Button>
        <p role="status">{save.isSuccess && "Hours saved"}</p>
      </div>
    </form>
  );
}
