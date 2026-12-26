"use client";

import { queryOptions, useQuery, useQueryClient } from "@tanstack/react-query";

import { api, call } from "./api/client";
import type { Appointment, CurrentHospital, Department, Doctor, QueueTicket, Slot, Workload } from "./api/types";
import { dayOf } from "./time";

export function useHospital() {
  return useQuery({
    queryKey: ["hospital"],
    queryFn: () => call<CurrentHospital>(api.GET("/api/v1/hospital")),
    staleTime: Infinity,
  });
}

export function useDepartments() {
  return useQuery({
    queryKey: ["departments"],
    queryFn: () => call<Department[]>(api.GET("/api/v1/departments")),
  });
}

export function useDoctors() {
  return useQuery({ queryKey: ["doctors"], queryFn: () => call<Doctor[]>(api.GET("/api/v1/doctors")) });
}

export function useAppointments(from: string, to: string, enabled = true) {
  return useQuery({
    queryKey: ["appointments", from, to],
    queryFn: () => call<Appointment[]>(api.GET("/api/v1/appointments", { params: { query: { from, to } } })),
    refetchInterval: 60_000,
    enabled,
  });
}

export function slotsQuery(doctorId: string, day: string) {
  return queryOptions({
    queryKey: ["slots", doctorId, day],
    queryFn: () =>
      call<Slot[]>(
        api.GET("/api/v1/doctors/{id}/slots", { params: { path: { id: doctorId }, query: { from: day, to: day } } }),
      ),
    refetchInterval: 60_000,
  });
}

/** How much waits for the front desk: numbers only, so asking for them is no entry in the access log. */
export function useWorkload(enabled: boolean) {
  return useQuery({
    queryKey: ["workload"],
    queryFn: () => call<Workload>(api.GET("/api/v1/receptionist/workload")),
    refetchInterval: 30_000,
    enabled,
  });
}

/** Today's tokens by appointment. */
export function useQueue(enabled: boolean) {
  return useQuery({
    queryKey: ["queue"],
    queryFn: () => call<QueueTicket[]>(api.GET("/api/v1/queue")),
    select: (tickets) => new Map(tickets.map((ticket) => [ticket.appointmentId, ticket])),
    refetchInterval: 20_000,
    enabled,
  });
}

/** After anything that changes an appointment. */
export function useRefreshAppointments() {
  const client = useQueryClient();
  return () =>
    Promise.all([
      client.invalidateQueries({ queryKey: ["appointments"] }),
      client.invalidateQueries({ queryKey: ["slots"] }),
      client.invalidateQueries({ queryKey: ["queue"] }),
    ]);
}

export const today = (zone: string) => dayOf(Date.now(), zone);
