import { useCallback, useEffect, useState } from "react";
import { api } from "../api";
import { ui } from "./ui";

const DAY_LABELS = {
  MONDAY: "Monday",
  TUESDAY: "Tuesday",
  WEDNESDAY: "Wednesday",
  THURSDAY: "Thursday",
  FRIDAY: "Friday",
  SATURDAY: "Saturday",
  SUNDAY: "Sunday",
};

// backend sends "09:00:00", <input type="time"> wants "09:00"
const hhmm = (v) => (v ? v.slice(0, 5) : "");

function todayLocal() {
  const d = new Date();
  const pad = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

function prettyDate(iso) {
  return new Date(`${iso}T00:00:00`).toLocaleDateString(undefined, {
    weekday: "short",
    year: "numeric",
    month: "short",
    day: "numeric",
  });
}

export default function ScheduleManager() {
  const [days, setDays] = useState([]);
  const [daysOff, setDaysOff] = useState([]);
  const [slotMinutes, setSlotMinutes] = useState(120);
  const [offForm, setOffForm] = useState({ date: "", reason: "" });
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [offError, setOffError] = useState("");
  const [loading, setLoading] = useState(true);

  const applySchedule = useCallback((data) => {
    setDays(
      data.days.map((d) => ({
        ...d,
        startTime: hhmm(d.startTime),
        endTime: hhmm(d.endTime),
        breakStart: hhmm(d.breakStart),
        breakEnd: hhmm(d.breakEnd),
      }))
    );
    setDaysOff(data.daysOff);
    setSlotMinutes(data.slotMinutes);
  }, []);

  useEffect(() => {
    api("/artist/schedule")
      .then(applySchedule)
      .catch((e) => setError(e.message))
      .finally(() => setLoading(false));
  }, [applySchedule]);

  function updateDay(dayOfWeek, patch) {
    setDays((prev) => prev.map((d) => (d.dayOfWeek === dayOfWeek ? { ...d, ...patch } : d)));
    setNotice("");
  }

  function applyPreset() {
    setDays((prev) =>
      prev.map((d) =>
        d.dayOfWeek === "SATURDAY" || d.dayOfWeek === "SUNDAY"
          ? { ...d, working: false }
          : { ...d, working: true, startTime: "09:00", endTime: "17:00", breakStart: "12:00", breakEnd: "13:00" }
      )
    );
    setNotice("");
  }

  function validate() {
    for (const d of days) {
      if (!d.working) continue;
      const name = DAY_LABELS[d.dayOfWeek];
      if (!d.startTime || !d.endTime) return `${name}: start and end time are required`;
      if (d.startTime >= d.endTime) return `${name}: start time must be before end time`;
      const minutes = (h) => Number(h.slice(0, 2)) * 60 + Number(h.slice(3, 5));
      if (minutes(d.endTime) - minutes(d.startTime) < slotMinutes) {
        return `${name}: working hours must fit at least one ${slotMinutes}-minute slot`;
      }
      if (d.breakStart || d.breakEnd) {
        if (!d.breakStart || !d.breakEnd) return `${name}: both break start and break end are required`;
        if (d.breakStart >= d.breakEnd) return `${name}: break start must be before break end`;
        if (d.breakStart < d.startTime || d.breakEnd > d.endTime) return `${name}: break must be within working hours`;
      }
    }
    return "";
  }

  async function save() {
    setError("");
    setNotice("");
    const problem = validate();
    if (problem) return setError(problem);
    const body = {
      days: days.map((d) => ({
        dayOfWeek: d.dayOfWeek,
        working: d.working,
        startTime: d.working && d.startTime ? d.startTime : null,
        endTime: d.working && d.endTime ? d.endTime : null,
        breakStart: d.working && d.breakStart ? d.breakStart : null,
        breakEnd: d.working && d.breakEnd ? d.breakEnd : null,
      })),
    };
    try {
      applySchedule(await api("/artist/schedule", { method: "PUT", body }));
      setNotice("Schedule saved");
    } catch (e) {
      setError(e.message);
    }
  }

  async function reloadDaysOff() {
    const data = await api("/artist/schedule");
    setDaysOff(data.daysOff);
  }

  async function addDayOff(e) {
    e.preventDefault();
    setOffError("");
    if (!offForm.date) return setOffError("Please choose a date");
    if (offForm.date < todayLocal()) return setOffError("Day off cannot be in the past");
    try {
      await api("/artist/days-off", { method: "POST", body: { date: offForm.date, reason: offForm.reason.trim() } });
      setOffForm({ date: "", reason: "" });
      await reloadDaysOff();
    } catch (err) {
      setOffError(err.message);
    }
  }

  async function removeDayOff(id) {
    setOffError("");
    try {
      await api(`/artist/days-off/${id}`, { method: "DELETE" });
      await reloadDaysOff();
    } catch (err) {
      setOffError(err.message);
    }
  }

  if (loading) return <p style={ui.muted}>Loading...</p>;

  const cell = { padding: "0.4rem 0.5rem", verticalAlign: "middle" };

  return (
    <div>
      <h2>Availability Calendar</h2>
      <p style={ui.muted}>
        Set your weekly working hours. Clients can book {slotMinutes}-minute appointments inside these hours, outside your break.
      </p>

      <div style={{ ...ui.card, marginBottom: "1.5rem", overflowX: "auto" }}>
        <table style={{ width: "100%", borderCollapse: "collapse" }}>
          <thead>
            <tr style={{ textAlign: "left", color: "#a1a1aa", fontSize: "0.85rem" }}>
              <th style={cell}>Day</th>
              <th style={cell}>Working</th>
              <th style={cell}>Start</th>
              <th style={cell}>End</th>
              <th style={cell}>Break start</th>
              <th style={cell}>Break end</th>
            </tr>
          </thead>
          <tbody>
            {days.map((d) => (
              <tr key={d.dayOfWeek} style={{ borderTop: "1px solid #2e2e32" }}>
                <td style={cell}>{DAY_LABELS[d.dayOfWeek]}</td>
                <td style={cell}>
                  <input type="checkbox" checked={d.working} onChange={(e) => updateDay(d.dayOfWeek, { working: e.target.checked })} />
                </td>
                {["startTime", "endTime", "breakStart", "breakEnd"].map((field) => (
                  <td key={field} style={cell}>
                    <input
                      type="time"
                      style={{ ...ui.input, opacity: d.working ? 1 : 0.4 }}
                      disabled={!d.working}
                      value={d[field] || ""}
                      onChange={(e) => updateDay(d.dayOfWeek, { [field]: e.target.value })}
                    />
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
        <div style={ui.row}>
          <button style={ui.primary} onClick={save}>Save schedule</button>
          <button style={ui.ghost} onClick={applyPreset}>Fill Mon-Fri 9:00-17:00, lunch 12:00-13:00</button>
        </div>
        {error && <p style={ui.error}>{error}</p>}
        {notice && <p style={ui.ok}>{notice}</p>}
      </div>

      <div style={ui.card}>
        <h3 style={{ marginTop: 0 }}>Days off</h3>
        <form onSubmit={addDayOff} style={{ display: "flex", gap: "0.5rem", flexWrap: "wrap", alignItems: "flex-end" }}>
          <div>
            <label style={ui.label}>Date</label>
            <input type="date" style={ui.input} min={todayLocal()} value={offForm.date} onChange={(e) => setOffForm({ ...offForm, date: e.target.value })} />
          </div>
          <div style={{ flex: 1, minWidth: "180px" }}>
            <label style={ui.label}>Reason (optional)</label>
            <input style={ui.input} maxLength={120} value={offForm.reason} onChange={(e) => setOffForm({ ...offForm, reason: e.target.value })} />
          </div>
          <button type="submit" style={ui.primary}>Add day off</button>
        </form>
        {offError && <p style={ui.error}>{offError}</p>}
        {daysOff.length === 0 ? (
          <p style={ui.muted}>No upcoming days off.</p>
        ) : (
          <ul style={{ listStyle: "none", padding: 0, margin: "1rem 0 0" }}>
            {daysOff.map((o) => (
              <li key={o.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "0.5rem 0", borderTop: "1px solid #2e2e32" }}>
                <span>
                  {prettyDate(o.date)}
                  {o.reason ? <span style={ui.muted}> · {o.reason}</span> : null}
                </span>
                <button style={ui.danger} onClick={() => removeDayOff(o.id)}>Remove</button>
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  );
}