import { useCallback, useEffect, useState } from "react";
import { api, money } from "../api";
import { ui } from "./ui";

const EMPTY = { title: "", description: "", price: "", available: true };

export default function FlashCatalogManager() {
  const [designs, setDesigns] = useState([]);
  const [form, setForm] = useState(EMPTY);
  const [editingId, setEditingId] = useState(null);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    try {
      setDesigns(await api("/artist/designs"));
    } catch (e) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  function reset() {
    setForm(EMPTY);
    setEditingId(null);
  }

  function validate() {
    if (!form.title.trim()) return "Title is required";
    if (form.title.length > 120) return "Title must be at most 120 characters";
    if (form.description.length > 1000) return "Description must be at most 1000 characters";
    const price = Number(form.price);
    if (!form.price || Number.isNaN(price) || price <= 0) return "Price must be greater than 0";
    if (!/^\d{1,8}(\.\d{1,2})?$/.test(String(form.price))) return "Price must have at most 2 decimals";
    return "";
  }

  async function submit(e) {
    e.preventDefault();
    setError("");
    setNotice("");
    const problem = validate();
    if (problem) return setError(problem);
    const body = {
      title: form.title.trim(),
      description: form.description.trim(),
      price: Number(form.price),
      available: form.available,
    };
    try {
      if (editingId) {
        await api(`/artist/designs/${editingId}`, { method: "PUT", body });
        setNotice("Design updated");
      } else {
        await api("/artist/designs", { method: "POST", body });
        setNotice("Design created");
      }
      reset();
      load();
    } catch (err) {
      setError(err.message);
    }
  }

  function startEdit(d) {
    setEditingId(d.id);
    setForm({ title: d.title, description: d.description || "", price: String(d.price), available: d.available });
    setError("");
    setNotice("");
  }

  async function toggle(d) {
    setError("");
    try {
      await api(`/artist/designs/${d.id}/availability`, { method: "PUT", body: { available: !d.available } });
      load();
    } catch (err) {
      setError(err.message);
    }
  }

  async function remove(d) {
    if (!window.confirm(`Delete "${d.title}"?`)) return;
    setError("");
    setNotice("");
    try {
      await api(`/artist/designs/${d.id}`, { method: "DELETE" });
      setNotice("Design deleted");
      if (editingId === d.id) reset();
      load();
    } catch (err) {
      setError(err.message);
    }
  }

  return (
    <div>
      <h2>Manage Flash Catalog</h2>

      <form onSubmit={submit} style={{ ...ui.card, marginBottom: "1.5rem" }}>
        <h3 style={{ marginTop: 0 }}>{editingId ? "Edit design" : "New design"}</h3>
        <label style={ui.label}>Title</label>
        <input style={ui.input} value={form.title} maxLength={120} onChange={(e) => setForm({ ...form, title: e.target.value })} />
        <label style={{ ...ui.label, marginTop: "0.6rem" }}>Description</label>
        <textarea style={{ ...ui.input, minHeight: "70px" }} value={form.description} maxLength={1000} onChange={(e) => setForm({ ...form, description: e.target.value })} />
        <label style={{ ...ui.label, marginTop: "0.6rem" }}>Price (USD)</label>
        <input style={ui.input} type="number" step="0.01" min="0.01" value={form.price} onChange={(e) => setForm({ ...form, price: e.target.value })} />
        <label style={{ ...ui.label, marginTop: "0.6rem" }}>
          <input type="checkbox" checked={form.available} onChange={(e) => setForm({ ...form, available: e.target.checked })} /> Available for booking
        </label>
        <div style={ui.row}>
          <button type="submit" style={ui.primary}>{editingId ? "Save changes" : "Create design"}</button>
          {editingId && <button type="button" style={ui.ghost} onClick={reset}>Cancel</button>}
        </div>
        {error && <p style={ui.error}>{error}</p>}
        {notice && <p style={ui.ok}>{notice}</p>}
      </form>

      {loading ? (
        <p style={ui.muted}>Loading...</p>
      ) : designs.length === 0 ? (
        <p style={ui.muted}>No designs yet. Create your first one above.</p>
      ) : (
        <div style={ui.grid}>
          {designs.map((d) => (
            <div key={d.id} style={ui.card}>
              <div style={{ display: "flex", justifyContent: "space-between", gap: "0.5rem" }}>
                <strong>{d.title}</strong>
                <span style={ui.pill(d.available ? "#166534" : "#52525b")}>{d.available ? "Available" : "Unavailable"}</span>
              </div>
              <p style={ui.muted}>{d.description || "No description"}</p>
              <p style={{ margin: 0 }}>{money(d.price)}</p>
              <div style={ui.row}>
                <button style={ui.ghost} onClick={() => startEdit(d)}>Edit</button>
                <button style={ui.ghost} onClick={() => toggle(d)}>{d.available ? "Mark unavailable" : "Mark available"}</button>
                <button style={ui.danger} onClick={() => remove(d)}>Delete</button>
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}