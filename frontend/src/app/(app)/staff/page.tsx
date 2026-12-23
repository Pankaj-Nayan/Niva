"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { Button, Cell, Dialog, ErrorNote, Form, Loading, PageHeader, Row, SelectField, Table, Tag, text, TextField } from "@/components/ui";
import { InviteTable } from "@/features/invites";
import { api, call } from "@/lib/api/client";
import type { Invite, Staff } from "@/lib/api/types";
import { ROLE_NAMES } from "@/lib/auth/roles";
import { useSession } from "@/lib/auth/use-session";
import { useDepartments } from "@/lib/queries";

export default function StaffPage() {
  const [inviting, setInviting] = useState(false);
  const [resetting, setResetting] = useState<Staff>();
  const me = useSession().user?.id;
  const client = useQueryClient();
  const staff = useQuery({ queryKey: ["staff"], queryFn: () => call<Staff[]>(api.GET("/api/v1/staff")) });
  const invites = useQuery({ queryKey: ["invites"], queryFn: () => call<Invite[]>(api.GET("/api/v1/invites")) });
  const change = useMutation({
    mutationFn: ({ id, status }: Staff) => {
      const params = { path: { id } };
      return call(status === "ACTIVE" ? api.POST("/api/v1/staff/{id}/deactivate", { params }) : api.POST("/api/v1/staff/{id}/reactivate", { params }));
    },
    onSettled: () => client.invalidateQueries({ queryKey: ["staff"] }),
  });

  const resetMfa = useMutation({
    mutationFn: ({ id }: Staff) => call(api.POST("/api/v1/staff/{id}/reset-mfa", { params: { path: { id } } })),
    onSuccess: () => {
      setResetting(undefined);
      return client.invalidateQueries({ queryKey: ["staff"] });
    },
  });

  return (
    <>
      <title>Staff | Niva</title>
      <PageHeader title="Staff">
        <Button look="primary" onClick={() => setInviting(true)}>
          Invite staff
        </Button>
      </PageHeader>
      <ErrorNote error={staff.error ?? change.error} />
      {staff.isPending && <Loading what="staff" />}
      {staff.data && (
        <Table label="Staff" columns={["Name", "Email", "Role", "Status", "Access"]}>
          {staff.data.map((member) => (
            <Row key={member.id}>
              <Cell>
                <span className="font-medium">{member.displayName}</span>
              </Cell>
              <Cell>{member.email}</Cell>
              <Cell label="Role">{ROLE_NAMES[member.role]}</Cell>
              <Cell>{member.status === "ACTIVE" ? <Tag tone="good">Active</Tag> : <Tag tone="neutral">Deactivated</Tag>}</Cell>
              <Cell>
                {member.id === me ? (
                  <span className="text-ink-soft">This is you</span>
                ) : member.role === "HOSPITAL_ADMIN" ? (
                  member.mfaEnabled && (
                    <Button look="quiet" aria-label={`Reset second login step of ${member.displayName}`} onClick={() => setResetting(member)}>
                      Reset second step
                    </Button>
                  )
                ) : (
                  <Button look="quiet" busy={change.isPending} aria-label={`${member.status === "ACTIVE" ? "Deactivate" : "Reactivate"} ${member.displayName}`} onClick={() => change.mutate(member)}>
                    {member.status === "ACTIVE" ? "Deactivate" : "Reactivate"}
                  </Button>
                )}
              </Cell>
            </Row>
          ))}
        </Table>
      )}
      <h2 className="mt-10 mb-3">Invitations</h2>
      <ErrorNote error={invites.error} />
      {invites.data && (
        <InviteTable
          invites={invites.data}
          queryKey={["invites"]}
          resend={(id) => call(api.POST("/api/v1/invites/{id}/resend", { params: { path: { id } } }))}
          revoke={(id) => call(api.POST("/api/v1/invites/{id}/revoke", { params: { path: { id } } }))}
        />
      )}
      {resetting && (
        <Dialog title={`Reset the second login step of ${resetting.displayName}?`} onClose={() => setResetting(undefined)}>
          <p className="mb-4">Do this only if they asked you in person or by phone. They are logged out everywhere, and set up a new device at the next login.</p>
          <ErrorNote error={resetMfa.error} />
          <Button look="primary" className="mt-2" busy={resetMfa.isPending} onClick={() => resetMfa.mutate(resetting)}>
            Reset second step
          </Button>
        </Dialog>
      )}
      {inviting && <InviteDialog onClose={() => setInviting(false)} />}
    </>
  );
}

function InviteDialog({ onClose }: { onClose: () => void }) {
  const [role, setRole] = useState<"DOCTOR" | "RECEPTIONIST" | "NURSE">("RECEPTIONIST");
  const departments = useDepartments();
  const client = useQueryClient();
  const invite = useMutation({
    mutationFn: (values: FormData) =>
      call(api.POST("/api/v1/invites", { body: { email: text(values, "email") ?? "", role, departmentId: role === "DOCTOR" ? text(values, "departmentId") : undefined } })),
    onSuccess: async () => {
      await client.invalidateQueries({ queryKey: ["invites"] });
      onClose();
    },
  });
  return (
    <Dialog title="Invite staff" onClose={onClose}>
      <Form submit="Send invitation" busy={invite.isPending} error={invite.error} onSubmit={invite.mutate}>
        <TextField label="Email" name="email" type="email" required maxLength={320} error={invite.error} />
        <SelectField label="Role" name="role" value={role} onChange={(e) => setRole(e.target.value as typeof role)} error={invite.error}>
          <option value="RECEPTIONIST">Receptionist</option>
          <option value="DOCTOR">Doctor</option>
          <option value="NURSE">Nurse</option>
        </SelectField>
        {role === "DOCTOR" && (
          <SelectField label="Department" name="departmentId" error={invite.error} hint="Creates the doctor's profile there. Without one, add the profile under Doctors.">
            <option value="">None for now</option>
            {departments.data
              ?.filter((department) => department.active)
              .map((department) => (
                <option key={department.id} value={department.id}>
                  {department.name}
                </option>
              ))}
          </SelectField>
        )}
      </Form>
    </Dialog>
  );
}
