import { useCallback, useEffect, useState } from "react";
import { api, fmtDateTime, imageSrc, money } from "../api";
import { STATUS, ui } from "./ui";

function Countdown({ until, onExpire }) {
  const secondsLeft = () => Math.max(0, Math.floor((new Date(until) - Date.now()) / 1000));
  const [left, setLeft] = useState(secondsLeft);

  useEffect(() => {
    const timer = setInterval(() => {
      const s = Math.max(0, Math.floor((new Date(until) - Date.now()) / 1000));
      setLeft(s);
      if (s === 0) {
        clearInterval(timer);
        onExpire();
      }
    }, 1000);
    return () => clearInterval(timer);
  }, [until, onExpire]);

  const mm = String(Math.floor(left / 60)).padStart(2, "0");
  const ss = String(left % 60).padStart(2, "0");
  return <strong>{mm}:{ss}</strong>;
}

export default function MyBookings() {
  const [bookings, setBookings] = useState([]);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const [payingId, setPayingId] = useState(null);

  const load = useCallback(async () => {
    try {
      setBookings(await api("/client/bookings"));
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

  async function cancel(b) {
    if (!window.confirm(`Cancel your booking for "${b.designTitle}"?`)) return;
    try {
      await api(`/client/bookings/${b.id}/cancel`, { method: "POST" });
      load();
    } catch (e) {
      setError(e.message);
    }
  }

  async function pay(b) {
    setPayingId(b.id);
    try {
      const { checkoutUrl } = await api(`/client/bookings/${b.id}/checkout`, { method: "POST" });
      window.location.assign(checkoutUrl);
    } catch (e) {
      setError(e.message);
      setPayingId(null);
      load();
    }
  }

  return (
    <div>
      <h2>My Bookings</h2>
      {error && <p style={ui.error}>{error}</p>}
      {loading ? (
        <p style={ui.muted}>Loading...</p>
      ) : bookings.length === 0 ? (
        <p style={ui.muted}>You have no bookings yet. Browse flash designs to book one.</p>
      ) : (
        <div style={ui.grid}>
          {bookings.map((b) => {
            const [label, color] = STATUS[b.status] || [b.status, "#52525b"];
            return (
              <div key={b.id} style={ui.card}>
                {b.designImageUrl ? (
                  <img src={imageSrc(b.designImageUrl)} alt={b.designTitle} style={ui.thumb} />
                ) : (
                  <div style={ui.noThumb}>No image</div>
                )}
                <div style={{ display: "flex", justifyContent: "space-between", gap: "0.5rem" }}>
                  <strong>{b.designTitle}</strong>
                  <span style={ui.pill(color)}>{label}</span>
                </div>
                <p style={ui.muted}>{b.artistName}{b.studioName ? ` · ${b.studioName}` : ""}</p>
                <p style={{ margin: "0.25rem 0" }}>{fmtDateTime(b.startTime)}</p>
                <p style={ui.muted}>
                  Price {money(b.price)} · Deposit {money(b.depositAmount)} ({Number(b.depositPercent)}%)
                </p>
                {b.status === "PENDING_PAYMENT" && (
                  <>
                    <p style={{ color: "#fbbf24", margin: "0.5rem 0" }}>
                      Slot held for <Countdown until={b.lockExpiresAt} onExpire={load} />
                    </p>
                    <div style={ui.row}>
                      <button style={ui.primary} disabled={payingId !== null} onClick={() => pay(b)}>
                        {payingId === b.id ? "Opening checkout..." : "Pay deposit"}
                      </button>
                      <button style={ui.danger} onClick={() => cancel(b)}>Cancel booking</button>
                    </div>
                  </>
                )}
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}