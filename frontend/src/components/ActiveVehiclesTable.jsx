import { useCallback, useEffect, useState } from "react";
import { api } from "../api/client";

const REFRESH_MS = 5000;

function formatDuration(entryTime, now) {
  const minutes = Math.max(0, Math.floor((now - new Date(entryTime).getTime()) / 60000));
  const hours = Math.floor(minutes / 60);
  const mins = minutes % 60;
  return hours > 0 ? `${hours}h ${mins}m` : `${mins}m`;
}

export default function ActiveVehiclesTable({ refreshSignal, onCheckedOut }) {
  const [tickets, setTickets] = useState([]);
  const [error, setError] = useState(null);
  const [now, setNow] = useState(Date.now());
  const [checkingOut, setCheckingOut] = useState(null);

  const load = useCallback(() => {
    api
      .active()
      .then((data) => {
        setTickets(data);
        setError(null);
      })
      .catch((err) => setError(err.message));
  }, []);

  useEffect(() => {
    load();
    const interval = setInterval(load, REFRESH_MS);
    return () => clearInterval(interval);
  }, [load, refreshSignal]);

  useEffect(() => {
    const tick = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(tick);
  }, []);

  const handleCheckOut = async (licensePlate) => {
    setCheckingOut(licensePlate);
    setError(null);
    try {
      await api.checkOut(licensePlate);
      load();
      onCheckedOut?.();
    } catch (err) {
      setError(err.message);
    } finally {
      setCheckingOut(null);
    }
  };

  return (
    <div>
      <h2 className="text-xl font-semibold text-gray-800 mb-4">Active Vehicles</h2>

      {error && <p className="text-red-600 mb-4">{error}</p>}

      {tickets.length === 0 ? (
        <p className="text-gray-500">No vehicles currently parked.</p>
      ) : (
        <div className="overflow-x-auto rounded-lg border border-gray-200 bg-white shadow-sm">
          <table className="min-w-full text-left text-sm">
            <thead className="bg-gray-50 text-gray-600">
              <tr>
                <th className="px-4 py-2">License Plate</th>
                <th className="px-4 py-2">Type</th>
                <th className="px-4 py-2">Spot</th>
                <th className="px-4 py-2">Time in Lot</th>
                <th className="px-4 py-2"></th>
              </tr>
            </thead>
            <tbody className="divide-y divide-gray-100">
              {tickets.map((ticket) => (
                <tr key={ticket.ticketId}>
                  <td className="px-4 py-2 font-mono">{ticket.licensePlate}</td>
                  <td className="px-4 py-2">{ticket.vehicleType}</td>
                  <td className="px-4 py-2">
                    {ticket.spot.spotNumber} (Floor {ticket.spot.floor})
                  </td>
                  <td className="px-4 py-2">{formatDuration(ticket.entryTime, now)}</td>
                  <td className="px-4 py-2">
                    <button
                      onClick={() => handleCheckOut(ticket.licensePlate)}
                      disabled={checkingOut === ticket.licensePlate}
                      className="rounded bg-gray-800 px-3 py-1 text-white text-xs font-medium hover:bg-gray-700 disabled:opacity-50"
                    >
                      {checkingOut === ticket.licensePlate ? "..." : "Check Out"}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
