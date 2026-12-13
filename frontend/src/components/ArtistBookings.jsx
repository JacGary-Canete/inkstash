import { useCallback, useEffect, useState } from "react";
import { api, fmtDateTime, money } from "../api";
import { STATUS, ui } from "./ui";

export default function ArtistBookings() {
  const [bookings, setBookings] = useState([]);
  const [filter, setFilter] = useState("");
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    try {
      setBookings(await api("/artist/bookings"));
      setError("");
    } catch (e) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  async function act(b, action, confirmText) {
    if (confirmText && !window.confirm(confirmText)) return;
    try {
      await api(`/artist/bookings/${b.id}/${action}`, { method: "POST" });
      load();
    } catch (e) {
      setError(e.message);
    }
  }

  const shown = filter ? bookings.filter((b) => b.status === filter) : bookings;

  return (
    <div>
      <h2>Client Bookings &amp; Deposits</h2>
      <div style={{ display: "flex", gap: "0.5rem", marginBottom: "1rem" }}>
        <select style={{ ...ui.input, maxWidth: "220px" }} value={filter} onChange={(e) => setFilter(e.target.value)}>
          <option value="">All statuses</option>
          {Object.entries(STATUS).map(([code, [label]]) => (
            <option key={code} value={code}>{label}</option>
          ))}
        </select>
        <button style={ui.ghost} onClick={load}>Refresh</button>
      </div>
      {error && <p style={ui.error}>{error}</p>}
      {loading ? (
        <p style={ui.muted}>Loading...</p>
      ) : shown.length === 0 ? (
        <p style={ui.muted}>No bookings to show.</p>
      ) : (
        <div style={ui.grid}>
          {shown.map((b) => {
            const [label, color] = STATUS[b.status] || [b.status, "#52525b"];
            return (
              <div key={b.id} style={ui.card}>
                <div style={{ display: "flex", justifyContent: "space-between", gap: "0.5rem" }}>
                  <strong>{b.designTitle}</strong>
                  <span style={ui.pill(color)}>{label}</span>
                </div>
                <p style={{ margin: "0.5rem 0 0.25rem" }}>{fmtDateTime(b.startTime)}</p>
                <p style={ui.muted}>Client: {b.clientName} ({b.clientEmail})</p>
                <p style={ui.muted}>
                  Price {money(b.price)} · Deposit {money(b.depositAmount)} ({Number(b.depositPercent)}%)
                  {b.paidAt ? " · paid" : ""}
                </p>
                {b.status === "PENDING_PAYMENT" && <p style={ui.muted}>Waiting for the client's deposit.</p>}
                {b.status === "CONFIRMED" && (
                  <div style={ui.row}>
                    <button style={ui.primary} onClick={() => act(b, "complete")}>Mark completed</button>
                    <button
                      style={ui.danger}
                      onClick={() => act(b, "cancel", `Cancel this booking? "${b.designTitle}" will be available again.`)}
                    >
                      Cancel
                    </button>
                  </div>
                )}
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}