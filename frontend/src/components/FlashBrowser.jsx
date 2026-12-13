import { useEffect, useState } from "react";
import { api, imageSrc, money } from "../api";
import { STYLES, styleLabel, ui } from "./ui";

export default function FlashBrowser({ onSelect }) {
  const [designs, setDesigns] = useState([]);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const [query, setQuery] = useState("");
  const [style, setStyle] = useState("");

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    api(`/client/designs${style ? `?style=${style}` : ""}`)
      .then((data) => {
        if (!cancelled) {
          setDesigns(data);
          setError("");
        }
      })
      .catch((e) => {
        if (!cancelled) setError(e.message);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [style]);

  const q = query.trim().toLowerCase();
  const shown = q
    ? designs.filter((d) => [d.title, d.description, d.artistName, d.studioName].some((v) => v && v.toLowerCase().includes(q)))
    : designs;

  return (
    <div>
      <h2>Browse Flash Designs</h2>
      <div style={{ display: "flex", gap: "0.75rem", flexWrap: "wrap", marginBottom: "1rem" }}>
        <input style={{ ...ui.input, maxWidth: "300px" }} placeholder="Search title, artist or studio" value={query} onChange={(e) => setQuery(e.target.value)} />
        <select style={{ ...ui.input, maxWidth: "200px" }} value={style} onChange={(e) => setStyle(e.target.value)}>
          <option value="">All styles</option>
          {STYLES.map(([code, label]) => (
            <option key={code} value={code}>{label}</option>
          ))}
        </select>
      </div>
      {error && <p style={ui.error}>{error}</p>}
      {loading ? (
        <p style={ui.muted}>Loading...</p>
      ) : shown.length === 0 ? (
        <p style={ui.muted}>No available designs found.</p>
      ) : (
        <div style={ui.grid}>
          {shown.map((d) => (
            <div key={d.id} style={ui.card}>
              {d.imageUrl ? (
                <img src={imageSrc(d.imageUrl)} alt={d.title} style={ui.thumb} />
              ) : (
                <div style={ui.noThumb}>No image</div>
              )}
              <strong>{d.title}</strong>
              <p style={ui.muted}>{styleLabel(d.styleCategory) || "No style set"}</p>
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