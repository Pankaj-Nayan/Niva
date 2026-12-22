"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { useEffect, useState } from "react";

import { api, call } from "@/lib/api/client";
import type { Patient } from "@/lib/api/types";

type Page = { items: Patient[]; totalItems: number; totalPages: number };

/** Search by part of the name or phone. It is sent in a body, so it doesn't end up in access logs. */
export function usePatientSearch(input: string, page: number, size: number) {
  const query = useDebounced(input.trim());
  return useQuery({
    queryKey: ["patients", query, page, size],
    queryFn: () => call<Page>(api.POST("/api/v1/patients/search", { body: { query, page, size } })),
    placeholderData: keepPreviousData,
  });
}

function useDebounced(value: string): string {
  const [settled, setSettled] = useState(value);
  useEffect(() => {
    const timer = setTimeout(() => setSettled(value), 250);
    return () => clearTimeout(timer);
  }, [value]);
  return settled;
}
