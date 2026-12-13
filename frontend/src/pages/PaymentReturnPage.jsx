import { useEffect, useState } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import { api, fmtDateTime, money } from "../api";
import { ui } from "../components/ui";

const pageShell = {
  minHeight: "100vh",
  background: "#111",
  color: "#f5f5f5",
  fontFamily: "system-ui, sans-serif",
  display: "flex",
  justifyContent: "center",
  alignItems: "flex-start",
  padding: "3rem 1rem",
};

export default function PaymentReturnPage() {
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const bookingId = params.get("booking");
  const validId = /^\d+$/.test(bookingId || "");
  const [booking, setBooking] = useState(null);
  const [error, setError] = useState(validId ? "" : "This payment link is missing a valid booking reference.");

  useEffect(() => {
    if (!validId) return;
    // The server asks the payment provider itself; this call is safe to repeat.
    api(`/client/bookings/${bookingId}/confirm-payment`, { method: "POST" })
      .then(setBooking)
      .catch((e) => setError(e.message));
  }, [bookingId, validId]);

  return (
    <div style={pageShell}>
      <div style={{ ...ui.card, maxWidth: "460px", width: "100%" }}>
        <h2 style={{ marginTop: 0 }}>Deposit payment</h2>
        {error ? (
          <p style={ui.error}>{error}</p>
        ) : !booking ? (
          <p style={ui.muted}>Confirming your payment...</p>
        ) : (
          <>
            <p style={ui.ok}>Payment received. Your booking is confirmed.</p>
            <p><strong>{booking.designTitle}</strong></p>
            <p style={ui.muted}>
              {booking.artistName}{booking.studioName ? ` · ${booking.studioName}` : ""}
            </p>
            <p>{fmtDateTime(booking.startTime)}</p>
            <p style={ui.muted}>Deposit paid: {money(booking.depositAmount)}</p>
          </>
        )}
        <div style={ui.row}>
          <button style={ui.primary} onClick={() => navigate("/client/dashboard")}>Back to dashboard</button>
        </div>
      </div>
    </div>
  );
}
