"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useState } from "react";

import { Button, Dialog, ErrorNote } from "@/components/ui";
import { api, call } from "@/lib/api/client";
import type { Patient } from "@/lib/api/types";

/** For patients who ask what is stored about them, or want it deleted. Hospital admins only. */
export function PatientData({ patient, onClose }: { patient: Patient; onClose: () => void }) {
  const client = useQueryClient();
  const [deleting, setDeleting] = useState(false);
  const params = { path: { id: patient.id } };
  const download = useMutation({
    mutationFn: () => call<object>(api.GET("/api/v1/patients/{id}/export", { params })),
    onSuccess: (data) => save(data, `patient-${patient.id}.json`),
  });
  const remove = useMutation({
    mutationFn: () => call(api.POST("/api/v1/patients/{id}/anonymize", { params })),
    onSuccess: async () => {
      await Promise.all(["patients", "appointments"].map((key) => client.invalidateQueries({ queryKey: [key] })));
      onClose();
    },
  });
  return (
    <Dialog title={`Data of ${patient.fullName}`} onClose={onClose}>
      <div className="grid gap-6">
        <section>
          <h3>Get a copy</h3>
          <p className="mb-3">The record, appointments, messages and conversations with the AI receptionist. Give the file only to the patient.</p>
          <Button busy={download.isPending} onClick={() => download.mutate()}>
            Download data
          </Button>
          <ErrorNote error={download.error} />
        </section>
        <section>
          <h3>See who had access</h3>
          <Link href={`/access-log?patient=${patient.id}`} className="font-medium text-gentian underline">
            Open the access log
          </Link>
        </section>
        <section>
          <h3>Delete personal data</h3>
          <p className="mb-3">Removes the name, contact details, reasons for visits, messages and conversations. Past appointments stay without them. This can&apos;t be undone.</p>
          {deleting ? (
            <div className="flex flex-wrap gap-3">
              <Button look="danger" busy={remove.isPending} onClick={() => remove.mutate()}>
                Delete for good
              </Button>
              <Button onClick={() => setDeleting(false)}>Keep the data</Button>
            </div>
          ) : (
            <Button look="danger" onClick={() => setDeleting(true)}>
              Delete personal data
            </Button>
          )}
          <ErrorNote error={remove.error} />
        </section>
      </div>
    </Dialog>
  );
}

function save(data: object, name: string) {
  const url = URL.createObjectURL(new Blob([JSON.stringify(data, null, 2)], { type: "application/json" }));
  const link = document.createElement("a");
  link.href = url;
  link.download = name;
  link.click();
  URL.revokeObjectURL(url);
}
