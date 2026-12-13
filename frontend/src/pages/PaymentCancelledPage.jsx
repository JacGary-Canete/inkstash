import { useNavigate } from "react-router-dom";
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

export default function PaymentCancelledPage() {
  const navigate = useNavigate();
  return (
    <div style={pageShell}>
      <div style={{ ...ui.card, maxWidth: "460px", width: "100%" }}>
        <h2 style={{ marginTop: 0 }}>Payment cancelled</h2>
        <p>No deposit was taken.</p>
        <p style={ui.muted}>
          Your slot stays on hold until its timer runs out. You can still pay from My Bookings before then.
        </p>
        <div style={ui.row}>
          <button style={ui.primary} onClick={() => navigate("/client/dashboard")}>Back to dashboard</button>
        </div>
      </div>
    </div>
  );
}
