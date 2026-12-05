import { useEffect, useState } from "react";
import { api, money } from "../api";
import { ui } from "./ui";

export default function FlashBrowser({ onSelect }) {
  const [designs, setDesigns] = useState([]);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const [query, setQuery] = useState("");

  useEffect(() => {
    api("/client/designs")
      .then(setDesigns)
      .catch((e) => setError(e.message))
      .finally(() => setLoading(false));
  }, []);

  const q = query.trim().toLowerCase();
  const shown = q
    ? designs.filter((d) => [d.title, d.description, d.artistName, d.studioName].some((v) => v && v.toLowerCase().includes(q)))
    : designs;

  return (
    <div>
      <h2>Browse Flash Designs</h2>
      <input style={{ ...ui.input, maxWidth: "340px", marginBottom: "1rem" }} placeholder="Search title, artist or studio" value={query} onChange={(e) => setQuery(e.target.value)} />
      {error && <p style={ui.error}>{error}</p>}
      {loading ? (
        <p style={ui.muted}>Loading...</p>
      ) : shown.length === 0 ? (
        <p style={ui.muted}>No available designs found.</p>
      ) : (
        <div style={ui.grid}>
          {shown.map((d) => (
            <div key={d.id} style={ui.card}>
              <strong>{d.title}</strong>
              <p style={ui.muted}>{d.description || "No description"}</p>
              <p style={{ margin: "0.25rem 0" }}>{money(d.price)}</p>
              <p style={ui.muted}>
                {d.artistName}{d.studioName ? ` · ${d.studioName}` : ""}
                {d.depositPercent != null && ` · ${Number(d.depositPercent)}% deposit`}
              </p>
              {onSelect && <button style={ui.primary} onClick={() => onSelect(d)}>Book this design</button>}
            </div>
          ))}
        </div>
      )}
    </div>
  );
}