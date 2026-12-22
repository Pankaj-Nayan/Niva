"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";

import { Button, Cell, Empty, ErrorNote, Row, Table, Tag } from "@/components/ui";
import type { Invite } from "@/lib/api/types";
import { ROLE_NAMES } from "@/lib/auth/roles";

const STATUS = {
  PENDING: { label: "Waiting", tone: "active" },
  EXPIRED: { label: "Expired", tone: "attention" },
  ACCEPTED: { label: "Accepted", tone: "good" },
  REVOKED: { label: "Withdrawn", tone: "neutral" },
} as const;

type Props = {
  invites: Invite[];
  queryKey: readonly unknown[];
  resend: (id: string) => Promise<unknown>;
  revoke: (id: string) => Promise<unknown>;
};

export function InviteTable({ invites, queryKey, resend, revoke }: Props) {
  const client = useQueryClient();
  const act = useMutation({
    mutationFn: (action: () => Promise<unknown>) => action(),
    onSettled: () => client.invalidateQueries({ queryKey }),
  });
  if (invites.length === 0) {
    return <Empty>No invitations yet.</Empty>;
  }
  return (
    <div className="grid gap-3">
      <ErrorNote error={act.error} />
      <Table label="Invitations" columns={["Email", "Role", "Status", "Valid until", "Actions"]}>
        {invites.map(({ id, email, role, status, expiresAt }) => {
          const open = status === "PENDING" || status === "EXPIRED";
          return (
            <Row key={id}>
              <Cell>{email}</Cell>
              <Cell label="Role">{ROLE_NAMES[role]}</Cell>
              <Cell>
                <Tag tone={STATUS[status].tone}>{STATUS[status].label}</Tag>
              </Cell>
              <Cell label="Valid until">{open ? new Date(expiresAt).toLocaleString("en-GB", { dateStyle: "medium", timeStyle: "short" }) : "Closed"}</Cell>
              <Cell>
                {open && (
                  <span className="flex gap-4">
                    <Button look="quiet" busy={act.isPending} onClick={() => act.mutate(() => resend(id))}>
                      Send again
                    </Button>
                    <Button look="quiet" busy={act.isPending} onClick={() => act.mutate(() => revoke(id))}>
                      Withdraw
                    </Button>
                  </span>
                )}
              </Cell>
            </Row>
          );
        })}
      </Table>
    </div>
  );
}
