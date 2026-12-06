export const STYLES = [
  ["BLACKWORK", "Blackwork"],
  ["MINIMALIST", "Minimalist"],
  ["DARK_FANTASY", "Dark fantasy"],
  ["GOTHIC", "Gothic"],
  ["TRADITIONAL", "Traditional"],
  ["NEO_TRADITIONAL", "Neo-traditional"],
  ["JAPANESE", "Japanese"],
  ["OTHER", "Other"],
];

export const styleLabel = (code) => (STYLES.find(([c]) => c === code) || [, null])[1];

export const ui = {
  input: { width: "100%", boxSizing: "border-box", padding: "0.55rem 0.7rem", borderRadius: "6px", border: "1px solid #3f3f46", background: "#111", color: "#f5f5f5" },
  label: { display: "block", fontSize: "0.85rem", color: "#a1a1aa", marginBottom: "0.25rem" },
  primary: { padding: "0.55rem 1rem", borderRadius: "6px", border: "none", background: "#e11d48", color: "#fff", cursor: "pointer" },
  ghost: { padding: "0.45rem 0.8rem", borderRadius: "6px", border: "1px solid #555", background: "transparent", color: "#f5f5f5", cursor: "pointer" },
  danger: { padding: "0.45rem 0.8rem", borderRadius: "6px", border: "1px solid #e11d48", background: "transparent", color: "#fda4af", cursor: "pointer" },
  card: { background: "#18181b", border: "1px solid #2e2e32", borderRadius: "8px", padding: "1rem" },
  grid: { display: "grid", gridTemplateColumns: "repeat(auto-fill, minmax(260px, 1fr))", gap: "1rem" },
  error: { color: "#fca5a5", margin: "0.5rem 0" },
  ok: { color: "#86efac", margin: "0.5rem 0" },
  muted: { color: "#a1a1aa", fontSize: "0.9rem" },
  row: { display: "flex", gap: "0.5rem", flexWrap: "wrap", marginTop: "0.75rem" },
  pill: (bg) => ({ background: bg, padding: "0.15rem 0.6rem", borderRadius: "999px", fontSize: "0.75rem", fontWeight: 600 }),
  thumb: { width: "100%", height: "180px", objectFit: "cover", borderRadius: "6px", marginBottom: "0.6rem", background: "#111", display: "block" },
  noThumb: { width: "100%", height: "180px", borderRadius: "6px", marginBottom: "0.6rem", background: "#111", display: "flex", alignItems: "center", justifyContent: "center", color: "#52525b", fontSize: "0.85rem" },
};

export const STATUS = {
  PENDING_PAYMENT: ["Awaiting deposit", "#a16207"],
  CONFIRMED: ["Confirmed", "#166534"],
  COMPLETED: ["Completed", "#1d4ed8"],
  CANCELLED: ["Cancelled", "#52525b"],
  EXPIRED: ["Expired", "#52525b"],
};