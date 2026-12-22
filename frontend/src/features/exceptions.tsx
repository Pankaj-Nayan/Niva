"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { Button, Cell, Dialog, Empty, ErrorNote, Form, Loading, Row, SelectField, Table, text, TextField } from "@/components/ui";
import { api, call } from "@/lib/api/client";
import type { ScheduleException } from "@/lib/api/types";
import { addDays, formatDay } from "@/lib/time";

/** Leave and extra hours of a doctor in the coming year. */
export function Exceptions({ doctorId, from }: { doctorId: string; from: string }) {
  const [adding, setAdding] = useState(false);
  const client = useQueryClient();
  const path = { id: doctorId };
  const changed = () =>
    Promise.all([client.invalidateQueries({ queryKey: ["exceptions", doctorId] }), client.invalidateQueries({ queryKey: ["slots", doctorId] })]);
  const list = useQuery({
    queryKey: ["exceptions", doctorId, from],
    queryFn: () => call<ScheduleException[]>(api.GET("/api/v1/doctors/{id}/exceptions", { params: { path, query: { from, to: addDays(from, 365) } } })),
  });
  const remove = useMutation({
    mutationFn: (exceptionId: string) => call(api.DELETE("/api/v1/doctors/{id}/exceptions/{exceptionId}", { params: { path: { id: doctorId, exceptionId } } })),
    onSettled: changed,
  });
  const add = useMutation({
    mutationFn: (values: FormData) =>
      call(
        api.POST("/api/v1/doctors/{id}/exceptions", {
          params: { path },
          body: {
            kind: values.get("kind") as ScheduleException["kind"],
            startDate: text(values, "startDate") ?? "",
            endDate: text(values, "endDate") ?? "",
            startTime: text(values, "startTime"),
            endTime: text(values, "endTime"),
            reason: text(values, "reason"),
          },
        }),
      ),
    onSuccess: async () => {
      await changed();
      setAdding(false);
    },
  });

  return (
    <div className="grid gap-4">
      <ErrorNote error={list.error ?? remove.error} />
      {list.isPending && <Loading what="time off" />}
      {list.data?.length === 0 && <Empty>No time off or extra hours in the coming year.</Empty>}
      {list.data && list.data.length > 0 && (
        <Table label="Time off and extra hours" columns={["Kind", "Days", "Times", "Reason", "Remove"]}>
          {list.data.map((exception) => (
            <Row key={exception.id}>
              <Cell>{exception.kind === "TIME_OFF" ? "Time off" : "Extra hours"}</Cell>
              <Cell label="Days">
                {formatDay(exception.startDate, "short")} to {formatDay(exception.endDate, "short")}
              </Cell>
              <Cell label="Times">{exception.startTime && exception.endTime ? `${exception.startTime.slice(0, 5)} to ${exception.endTime.slice(0, 5)}` : "All day"}</Cell>
              <Cell label="Reason">{exception.reason ?? "Not given"}</Cell>
              <Cell>
                <Button look="quiet" busy={remove.isPending} onClick={() => remove.mutate(exception.id)}>
                  Remove
                </Button>
              </Cell>
            </Row>
          ))}
        </Table>
      )}
      <div>
        <Button
          onClick={() => {
            add.reset();
            setAdding(true);
          }}
        >
          Add time off or extra hours
        </Button>
      </div>
      {adding && (
        <Dialog title="Add time off or extra hours" onClose={() => setAdding(false)}>
          <Form submit="Add" busy={add.isPending} error={add.error} onSubmit={add.mutate}>
            <SelectField label="Kind" name="kind" error={add.error}>
              <option value="TIME_OFF">Time off</option>
              <option value="EXTRA_HOURS">Extra hours</option>
            </SelectField>
            <div className="grid gap-4 xs:grid-cols-2">
              <TextField label="First day" name="startDate" type="date" min={from} required error={add.error} />
              <TextField label="Last day" name="endDate" type="date" min={from} required error={add.error} />
              <TextField label="From" name="startTime" type="time" error={add.error} hint="Leave empty for whole days off" />
              <TextField label="To" name="endTime" type="time" error={add.error} />
            </div>
            <TextField label="Reason" name="reason" maxLength={200} error={add.error} />
          </Form>
        </Dialog>
      )}
    </div>
  );
}
