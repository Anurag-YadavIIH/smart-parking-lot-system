const BASE = import.meta.env.VITE_API_URL ?? "http://localhost:8083";

async function handle(response) {
  if (!response.ok) {
    let message = `Request failed with status ${response.status}`;
    try {
      const body = await response.json();
      if (body?.message) message = body.message;
    } catch {
      // ignore non-JSON error bodies
    }
    throw new Error(message);
  }
  if (response.status === 204) return null;
  return response.json();
}

export const api = {
  availability: () =>
    fetch(`${BASE}/api/parking/availability`).then(handle),

  checkIn: (licensePlate, vehicleType) =>
    fetch(`${BASE}/api/parking/entry`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ licensePlate, vehicleType }),
    }).then(handle),

  checkOut: (licensePlate) =>
    fetch(`${BASE}/api/parking/exit`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ licensePlate }),
    }).then(handle),

  active: () => fetch(`${BASE}/api/parking/active`).then(handle),

  ticket: (id) => fetch(`${BASE}/api/parking/tickets/${id}`).then(handle),
};
