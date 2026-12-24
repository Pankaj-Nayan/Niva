"use client";

import { useQuery } from "@tanstack/react-query";
import { useState } from "react";

import { ErrorNote, SelectField } from "@/components/ui";
import { api, call } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";

type Report = components["schemas"]["ResponseTimesResponse"];
type Measure = components["schemas"]["MeasureResponse"];

/** "4 min", "1 h 5 min", "under a minute". */
export function formatWait(seconds: number | null | undefined): string {
  if (seconds === null || seconds === undefined) return "No answers yet";
  if (seconds < 60) return "Under a minute";
  const minutes = Math.round(seconds / 60);
  if (minutes < 60) return `${minutes} min`;
  const hours = Math.floor(minutes / 60);
  return minutes % 60 === 0 ? `${hours} h` : `${hours} h ${minutes % 60} min`;
}

const ROWS: { key: Exclude<keyof Report, "days">; label: string }[] = [
  { key: "careTaken", label: "Urgent case taken" },
  { key: "careResolved", label: "Urgent case resolved" },
  { key: "callbacksClosed", label: "Question called back" },
];

/** How quickly the hospital answers what the assistant hands over. Counts only: nothing about a patient. */
export function ResponseTimes() {
  const [days, setDays] = useState(7);
  const report = useQuery({
    queryKey: ["response-times", days],
    queryFn: () => call<Report>(api.GET("/api/v1/receptionist/response-times", { params: { query: { days } } })),
    refetchInterval: 60_000,
  });
  return (
    <section aria-labelledby="response-times" className="mb-6">
      <div className="mb-2 flex flex-wrap items-end justify-between gap-3">
        <h2 id="response-times">Response times</h2>
        <div className="w-44">
          <SelectField label="Came in during" name="days" value={days} onChange={(event) => setDays(Number(event.target.value))}>
            <option value={1}>Last day</option>
            <option value={7}>Last 7 days</option>
            <option value={30}>Last 30 days</option>
          </SelectField>
        </div>
      </div>
      <ErrorNote error={report.error} retry={() => void report.refetch()} />
      {report.data && (
        <table className="w-full border-y border-rule bg-sheet text-left">
          <thead>
            <tr className="text-sm text-ink-soft">
              <th scope="col" className="px-3 py-2 font-medium">From the assistant to</th>
              <th scope="col" className="px-3 py-2 font-medium">Typical</th>
              <th scope="col" className="px-3 py-2 font-medium">9 in 10 within</th>
              <th scope="col" className="px-3 py-2 font-medium">Answered</th>
              <th scope="col" className="px-3 py-2 font-medium">Still waiting</th>
            </tr>
          </thead>
          <tbody>
            {ROWS.map(({ key, label }) => {
              const measure: Measure = report.data[key];
              return (
                <tr key={key} className="border-t border-rule">
                  <th scope="row" className="px-3 py-2 font-medium">{label}</th>
                  <td className="px-3 py-2">{formatWait(measure.medianSeconds)}</td>
                  <td className="px-3 py-2">{measure.answered > 0 ? formatWait(measure.slowestTenthSeconds) : "–"}</td>
                  <td className="px-3 py-2">{measure.answered}</td>
                  <td className={`px-3 py-2 ${measure.waiting > 0 ? "font-semibold text-iodine" : ""}`}>{measure.waiting}</td>
                </tr>
              );
            })}
          </tbody>
        </table>
      )}
    </section>
  );
}
