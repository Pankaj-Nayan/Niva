"use client";

import { useMutation, useQuery } from "@tanstack/react-query";

import { Button, Cell, ErrorNote, Loading, PageHeader, Row, Table, Tag } from "@/components/ui";
import { MessengerSimulator } from "@/features/messaging-admin";
import { ToolLog } from "@/features/tool-log";
import { api, call } from "@/lib/api/client";
import { API_URL } from "@/lib/api/config";
import type { components } from "@/lib/api/schema";
import { accessToken } from "@/lib/auth/session";

type DevTools = components["schemas"]["DevToolsResponse"];
type Service = components["schemas"]["ServiceResponse"];

const MODES: Record<Service["mode"], { label: string; tone: "good" | "active" | "neutral" | "attention" }> = {
  LIVE: { label: "Real", tone: "good" },
  SIMULATED: { label: "Simulated", tone: "active" },
  OFF: { label: "Off", tone: "neutral" },
  UNREACHABLE: { label: "Not working", tone: "attention" },
};

/** For hospital admins: how this installation is set up, what the assistant does, and tools to try it. */
export default function DevToolsPage() {
  const tools = useQuery({ queryKey: ["dev-tools"], queryFn: () => call<DevTools>(api.GET("/api/v1/dev-tools/services")) });
  return (
    <>
      <title>Developer tools | Niva</title>
      <PageHeader title="Developer tools" />
      <section aria-labelledby="services" className="mb-10">
        <h2 id="services" className="mb-2">
          Outside services
        </h2>
        <p className="mb-4 max-w-[65ch] text-ink-soft">Which services are real and which only pretend, so you can try Niva without accounts. The platform&apos;s operator sets the keys; they are never shown here.</p>
        <ErrorNote error={tools.error} retry={() => void tools.refetch()} />
        {tools.isPending && <Loading what="the services" />}
        {tools.data && (
          <Table label="Outside services" columns={["Service", "State", "What it does", "To set"]}>
            {tools.data.services.map((service) => (
              <Row key={service.name}>
                <Cell>
                  <span className="font-medium">{service.name}</span>
                </Cell>
                <Cell label="State">
                  <Tag tone={MODES[service.mode].tone}>{MODES[service.mode].label}</Tag>
                  {service.detail && <span className="block text-sm text-ink-soft">{service.detail}</span>}
                </Cell>
                <Cell label="What it does">{service.purpose}</Cell>
                <Cell label="To set">
                  {service.missingSettings.length === 0 ? (
                    "Nothing"
                  ) : (
                    <span role="note">
                      Key not set:{" "}
                      {service.missingSettings.map((name, i) => (
                        <span key={name}>
                          {i > 0 && ", "}
                          <code>{name}</code>
                        </span>
                      ))}
                    </span>
                  )}
                </Cell>
              </Row>
            ))}
          </Table>
        )}
      </section>
      <ToolLog />
      {tools.data?.simulators && (
        <div className="mb-10">
          <MessengerSimulator />
        </div>
      )}
      {tools.data && <ApiLinks served={tools.data.apiDocs} />}
    </>
  );
}

function ApiLinks({ served }: { served: boolean }) {
  const download = useMutation({
    mutationFn: async () => {
      const response = await fetch(`${API_URL}/v3/api-docs`, { headers: { Authorization: `Bearer ${(await accessToken()) ?? ""}` } });
      if (!response.ok) throw new Error("The API description could not be loaded.");
      const link = document.createElement("a");
      link.href = URL.createObjectURL(await response.blob());
      link.download = "niva-openapi.json";
      link.click();
      URL.revokeObjectURL(link.href);
    },
  });
  return (
    <section aria-labelledby="api" className="mb-10">
      <h2 id="api" className="mb-2">
        API
      </h2>
      <p className="mb-4 max-w-[65ch] text-ink-soft">
        Niva&apos;s REST API is described in OpenAPI. Postman imports the description as a collection; the source also has a ready one in <code>docs/api/niva.postman_collection.json</code>.
      </p>
      {served ? (
        <>
          <ErrorNote error={download.error} />
          <Button busy={download.isPending} onClick={() => download.mutate()}>
            Download the API description
          </Button>
        </>
      ) : (
        <p>
          This server doesn&apos;t serve the description. It is in <code>docs/api/openapi.json</code> of the source.
        </p>
      )}
    </section>
  );
}
