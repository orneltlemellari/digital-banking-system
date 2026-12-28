const el = (selector) => document.querySelector(selector);
const move = el("#move");
const message = (text) => (el("[role=status]").textContent = text);
const euro = (cents) =>
  (cents / 100).toLocaleString("en-IE", { style: "currency", currency: "EUR" });
const errors = {
  400: "Check your fields. Choose different accounts and a valid amount.",
  401: "Please sign in. Check your username and password.",
  409: "Username or request ID already used.",
  422: "Insufficient funds. Try a smaller amount.",
};

async function api(route, body) {
  const response = await fetch("/api/" + route, {
    method: body ? "POST" : "GET",
    cache: "no-store",
    headers: { "Content-Type": "application/json", "X-Ledger": "1" },
    body: JSON.stringify(body),
  });
  if (!response.ok) {
    if (response.status === 401) showDesk(false);
    throw new Error(
      errors[response.status] || "Request failed. Retry with the same details.",
    );
  }
  if (response.headers.get("Content-Type")?.includes("json"))
    return response.json();
}
function showDesk(active) {
  el("#desk").hidden = el("#exit").hidden = !active;
  el("#welcome").hidden = active;
}
function node(tag, value) {
  const item = document.createElement(tag);
  item.textContent = value;
  return item;
}
async function refresh() {
  const { pockets, history } = await api("statement");
  el("#balances").replaceChildren(
    ...pockets.map((p) => {
      const card = node("section", "");
      card.append(
        node("small", p.name.toUpperCase()),
        node("h2", euro(p.cents)),
        node("span", Math.round(p.cents / 1600) + "% of total"),
      );
      return card;
    }),
  );
  for (const select of move.querySelectorAll("select")) {
    const previous = select.value;
    select.replaceChildren(...pockets.map((p) => new Option(p.name, p.name)));
    select.value = previous || (select.name === "debit" ? "Daily" : "Travel");
  }
  el("#empty").hidden = history.length > 0;
  el("#history").replaceChildren(
    ...history.map((t) => {
      const row = node("div", "");
      row.className = "line entry";
      const detail = node("div", t.debit + " → " + t.credit);
      detail.append(
        node("small", new Date(t.created).toLocaleString("en-GB")),
        node("code", t.request_id),
      );
      row.append(detail, node("strong", euro(t.cents)));
      return row;
    }),
  );
  showDesk(true);
}
el("#access").onsubmit = async (e) => {
  e.preventDefault();
  try {
    await api(e.submitter.value, Object.fromEntries(new FormData(e.target)));
    e.target.reset();
    message("");
    await refresh();
  } catch (error) {
    message(error.message);
  }
};
// Keep the same request ID on ambiguous failures until the user edits the order.
let pending;
move.oninput = () => {
  pending = undefined;
};
move.onsubmit = async (e) => {
  e.preventDefault();
  const { debit, credit, amount } = Object.fromEntries(new FormData(move));
  const cents = Math.round(Number(amount) * 100);
  if (debit === credit || !Number.isSafeInteger(cents))
    return message(errors[400]);
  pending ??= { requestId: crypto.randomUUID(), debit, credit, cents };
  const fields = Array.from(move.elements);
  fields.forEach((f) => (f.disabled = true));
  try {
    const receipt = await api("transfer", pending);
    await refresh();
    message(
      receipt.posted
        ? "Transfer complete."
        : "Already posted. No duplicate charge.",
    );
    move.elements.amount.value = "";
    pending = undefined;
  } catch (error) {
    message(error.message);
  } finally {
    fields.forEach((f) => (f.disabled = false));
  }
};
el("#exit").onclick = async () => {
  try {
    await api("logout", {});
    location.reload();
  } catch (error) {
    message(error.message);
  }
};
el("#print").onclick = () => window.print();
refresh().catch(() => {
  showDesk(false);
});
