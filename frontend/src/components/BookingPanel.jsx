import { useState } from "react";
import { api, fmtTime, money, todayLocal } from "../api";
import { ui } from "./ui";

export default function BookingPanel({ design, onClose, onBooked }) {
  const [date, setDate] = useState("");
  const [slots, setSlots] = useState([]);
  const [slotsLoading, setSlotsLoading] = useState(false);
  const [selected, setSelected] = useState(null);
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);

  const hasDeposit = design.depositPercent != null && Number(design.depositPercent) > 0;
  const depositPreview = hasDeposit ? (Number(design.price) * Number(design.depositPercent)) / 100 : 0;

  async function loadSlots(forDate, { keepError = false } = {}) {
    setSelected(null);
    setSlots([]);
    if (!forDate) return;
    setSlotsLoading(true);
    try {
      setSlots(await api(`/artists/${design.artistId}/slots?date=${forDate}`));
      if (!keepError) setError("");
    } catch (e) {
      setError(e.message);
    } finally {
      setSlotsLoading(false);
    }
  }

  function onDateChange(value) {
    setDate(value);
    loadSlots(value);
  }

  async function reserve() {
    if (!selected) return setError("Please choose a time slot");
    setSaving(true);
    setError("");
    try {
      const booking = await api("/client/bookings", {
        method: "POST",
        body: { designId: design.id, startTime: selected.start },
      });
      onBooked(booking);
    } catch (e) {
      setError(e.message);
      loadSlots(date, { keepError: true });
    } finally {
      setSaving(false);
    }
  }

  return (
    <div>
      <button style={ui.ghost} onClick={onClose}>&larr; Back to designs</button>
      <h2>Book: {design.title}</h2>
      <p style={ui.muted}>
        {design.artistName}{design.studioName ? ` · ${design.studioName}` : ""}
      </p>
      <p>
        Price {money(design.price)}
        {hasDeposit ? (
          <> · Deposit ({Number(design.depositPercent)}%): <strong>{money(depositPreview)}</strong></>
        ) : null}
      </p>
      {!hasDeposit && (
        <p style={ui.error}>This artist has not set a deposit percentage yet, so this design can't be booked.</p>
      )}

      <label style={ui.label}>Choose a date</label>
      <input type="date" style={{ ...ui.input, maxWidth: "220px" }} min={todayLocal()} value={date} onChange={(e) => onDateChange(e.target.value)} />

      {date && (
        <div style={{ marginTop: "1rem" }}>
          <label style={ui.label}>Open time slots</label>
          {slotsLoading ? (
            <p style={ui.muted}>Loading...</p>
          ) : slots.length === 0 ? (
            <p style={ui.muted}>No open slots on this date. Try another day.</p>
          ) : (
            <div style={{ display: "flex", gap: "0.5rem", flexWrap: "wrap" }}>
              {slots.map((s) => {
                const active = selected && selected.start === s.start;
                return (
                  <button
                    key={s.start}
                    style={{ ...ui.ghost, background: active ? "#e11d48" : "transparent", borderColor: active ? "#e11d48" : "#555" }}
                    onClick={() => setSelected(s)}
                  >
                    {fmtTime(s.start)} - {fmtTime(s.end)}
                  </button>
                );
              })}
            </div>
          )}
        </div>
      )}

      <div style={ui.row}>
        <button style={ui.primary} disabled={!selected || !hasDeposit || saving} onClick={reserve}>
          {saving ? "Reserving..." : "Reserve this slot"}
        </button>
      </div>
      <p style={ui.muted}>Your slot is held for 10 minutes while you complete the deposit.</p>
      {error && <p style={ui.error}>{error}</p>}
    </div>
  );
}