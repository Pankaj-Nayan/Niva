"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { LANGUAGE_OPTIONS } from "@/components/languages";
import { Pager } from "@/components/pager";
import { Button, Cell, Dialog, Empty, ErrorNote, Form, Loading, PageHeader, Row, SelectField, Table, Tag, text, TextField } from "@/components/ui";
import { InviteTable } from "@/features/invites";
import { api, call } from "@/lib/api/client";
import type { Hospital, Invite, Language } from "@/lib/api/types";

export default function HospitalsPage() {
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const [admins, setAdmins] = useState<Hospital>();
  const client = useQueryClient();
  const hospitals = useQuery({
    queryKey: ["hospitals", page],
    queryFn: () => call<{ items: Hospital[]; totalPages: number }>(api.GET("/api/v1/platform/hospitals", { params: { query: { page, size: 20 } } })),
  });
  const change = useMutation({
    mutationFn: ({ id, status }: Hospital) =>
      call(api.PATCH("/api/v1/platform/hospitals/{id}/status", { params: { path: { id } }, body: { status: status === "ACTIVE" ? "SUSPENDED" : "ACTIVE" } })),
    onSettled: () => client.invalidateQueries({ queryKey: ["hospitals"] }),
  });
  return (
    <>
      <title>Hospitals | Niva</title>
      <PageHeader title="Hospitals">
        <Button look="primary" onClick={() => setCreating(true)}>
          Add hospital
        </Button>
      </PageHeader>
      <ErrorNote error={hospitals.error ?? change.error} />
      {hospitals.isPending && <Loading what="hospitals" />}
      {hospitals.data?.items.length === 0 && <Empty>No hospitals yet. Adding one also invites its first admin.</Empty>}
      {hospitals.data && hospitals.data.items.length > 0 && (
        <>
          <Table label="Hospitals" columns={["Name", "Identifier", "Contact", "Time zone", "Status", "Actions"]}>
            {hospitals.data.items.map((hospital) => (
              <Row key={hospital.id}>
                <Cell>
                  <span className="font-medium">{hospital.name}</span>
                </Cell>
                <Cell label="Identifier">{hospital.slug}</Cell>
                <Cell label="Contact">{hospital.contactEmail}</Cell>
                <Cell label="Time zone">{hospital.timeZone}</Cell>
                <Cell>{hospital.status === "ACTIVE" ? <Tag tone="good">Active</Tag> : <Tag tone="attention">Suspended</Tag>}</Cell>
                <Cell>
                  <span className="flex gap-4">
                    <Button look="quiet" onClick={() => setAdmins(hospital)}>
                      Admins
                    </Button>
                    <Button look="quiet" busy={change.isPending} onClick={() => change.mutate(hospital)}>
                      {hospital.status === "ACTIVE" ? "Suspend" : "Activate"}
                    </Button>
                  </span>
                </Cell>
              </Row>
            ))}
          </Table>
          <Pager page={page} pages={hospitals.data.totalPages} onChange={setPage} />
        </>
      )}
      {creating && <CreateDialog onClose={() => setCreating(false)} />}
      {admins && <AdminsDialog hospital={admins} onClose={() => setAdmins(undefined)} />}
    </>
  );
}

function CreateDialog({ onClose }: { onClose: () => void }) {
  const client = useQueryClient();
  const create = useMutation({
    mutationFn: (values: FormData) =>
      call(
        api.POST("/api/v1/platform/hospitals", {
          body: {
            name: text(values, "name") ?? "",
            slug: text(values, "slug") ?? "",
            contactEmail: text(values, "contactEmail") ?? "",
            adminEmail: text(values, "adminEmail") ?? "",
            timeZone: text(values, "timeZone"),
            language: values.get("language") as Language,
          },
        }),
      ),
    onSuccess: async () => {
      await client.invalidateQueries({ queryKey: ["hospitals"] });
      onClose();
    },
  });
  const { error } = create;
  return (
    <Dialog title="Add hospital" onClose={onClose}>
      <Form submit="Add hospital" busy={create.isPending} error={error} onSubmit={create.mutate}>
        <TextField label="Name" name="name" required maxLength={200} error={error} />
        <TextField label="Identifier" name="slug" required minLength={3} maxLength={50} pattern="[a-z0-9]+(-[a-z0-9]+)*" error={error} hint="Lowercase letters, digits and hyphens, such as city-general" />
        <TextField label="Contact email" name="contactEmail" type="email" required error={error} />
        <TextField label="First admin's email" name="adminEmail" type="email" required error={error} hint="Receives an invitation" />
        <TextField label="Time zone" name="timeZone" defaultValue="Asia/Kolkata" required error={error} />
        <SelectField label="Language of messages" name="language" defaultValue="ENGLISH" error={error}>
          {LANGUAGE_OPTIONS}
        </SelectField>
      </Form>
    </Dialog>
  );
}

function AdminsDialog({ hospital, onClose }: { hospital: Hospital; onClose: () => void }) {
  const client = useQueryClient();
  const queryKey = ["admin-invites", hospital.id];
  const path = { hospitalId: hospital.id };
  const invites = useQuery({
    queryKey,
    queryFn: () => call<Invite[]>(api.GET("/api/v1/platform/hospitals/{hospitalId}/admin-invites", { params: { path } })),
  });
  const invite = useMutation({
    mutationFn: (values: FormData) => call(api.POST("/api/v1/platform/hospitals/{hospitalId}/admin-invites", { params: { path }, body: { email: text(values, "email") ?? "" } })),
    onSuccess: () => client.invalidateQueries({ queryKey }),
  });
  return (
    <Dialog title={`Admins of ${hospital.name}`} onClose={onClose}>
      <div className="grid gap-6">
        <ErrorNote error={invites.error} />
        {invites.isPending && <Loading what="invitations" />}
        {invites.data && (
          <InviteTable
            invites={invites.data}
            queryKey={queryKey}
            resend={(id) => call(api.POST("/api/v1/platform/hospitals/{hospitalId}/admin-invites/{id}/resend", { params: { path: { ...path, id } } }))}
            revoke={(id) => call(api.POST("/api/v1/platform/hospitals/{hospitalId}/admin-invites/{id}/revoke", { params: { path: { ...path, id } } }))}
          />
        )}
        <Form submit="Invite admin" busy={invite.isPending} error={invite.error} onSubmit={invite.mutate}>
          <TextField label="Email of another admin" name="email" type="email" required error={invite.error} />
        </Form>
      </div>
    </Dialog>
  );
}
