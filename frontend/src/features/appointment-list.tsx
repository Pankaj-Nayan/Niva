import { Button, Cell, Empty, Row, Table, Tag } from "@/components/ui";
import type { Appointment } from "@/lib/api/types";
import { formatTime } from "@/lib/time";

import { STATUS } from "./appointment-dialog";

type Props = { label: string; appointments: Appointment[]; zone: string; showDoctor: boolean; onOpen: (appointment: Appointment) => void };

export function AppointmentList({ label, appointments, zone, showDoctor, onOpen }: Props) {
  if (appointments.length === 0) {
    return <Empty>No appointments on this day.</Empty>;
  }
  const columns = ["Time", "Patient", ...(showDoctor ? ["Doctor"] : []), "Reason", "Status", "Details"];
  return (
    <Table label={label} columns={columns}>
      {appointments.map((appointment) => (
        <Row key={appointment.id}>
          <Cell>
            <span className="font-medium">{formatTime(appointment.startAt, zone)}</span>
          </Cell>
          <Cell>{appointment.patientName}</Cell>
          {showDoctor && <Cell label="Doctor">{appointment.doctorName}</Cell>}
          <Cell label="Reason">{appointment.reason ?? "Not given"}</Cell>
          <Cell>
            <Tag tone={STATUS[appointment.status].tone}>{STATUS[appointment.status].label}</Tag>
          </Cell>
          <Cell>
            <Button look="quiet" aria-label={`Open appointment of ${appointment.patientName}`} onClick={() => onOpen(appointment)}>
              Open
            </Button>
          </Cell>
        </Row>
      ))}
    </Table>
  );
}
