import { useState } from "react";
import { api } from "../api/client";

const VEHICLE_TYPES = ["MOTORCYCLE", "CAR", "BUS"];

export default function CheckInForm({ onCheckedIn }) {
  const [licensePlate, setLicensePlate] = useState("");
  const [vehicleType, setVehicleType] = useState("CAR");
  const [result, setResult] = useState(null);
  const [error, setError] = useState(null);
  const [submitting, setSubmitting] = useState(false);

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError(null);
    setResult(null);
    setSubmitting(true);
    try {
      const ticket = await api.checkIn(licensePlate.trim(), vehicleType);
      setResult(ticket);
      setLicensePlate("");
      onCheckedIn?.();
    } catch (err) {
      setError(err.message);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="max-w-md">
      <h2 className="text-xl font-semibold text-gray-800 mb-4">Check In</h2>

      <form onSubmit={handleSubmit} className="space-y-4">
        <div>
          <label className="block text-sm font-medium text-gray-700 mb-1">
            License Plate
          </label>
          <input
            type="text"
            required
            value={licensePlate}
            onChange={(e) => setLicensePlate(e.target.value)}
            placeholder="KA01AB1234"
            className="w-full rounded border border-gray-300 px-3 py-2 focus:outline-none focus:ring-2 focus:ring-blue-500"
          />
        </div>

        <div>
          <label className="block text-sm font-medium text-gray-700 mb-1">
            Vehicle Type
          </label>
          <select
            value={vehicleType}
            onChange={(e) => setVehicleType(e.target.value)}
            className="w-full rounded border border-gray-300 px-3 py-2 focus:outline-none focus:ring-2 focus:ring-blue-500"
          >
            {VEHICLE_TYPES.map((type) => (
              <option key={type} value={type}>
                {type}
              </option>
            ))}
          </select>
        </div>

        <button
          type="submit"
          disabled={submitting}
          className="rounded bg-blue-600 px-4 py-2 text-white font-medium hover:bg-blue-700 disabled:opacity-50"
        >
          {submitting ? "Checking in..." : "Check In"}
        </button>
      </form>

      {error && (
        <div className="mt-4 rounded border border-red-300 bg-red-50 px-4 py-3 text-red-700">
          {error}
        </div>
      )}

      {result && (
        <div className="mt-4 rounded border border-green-300 bg-green-50 px-4 py-3 text-green-800">
          <p className="font-medium">Ticket #{result.ticketId} created</p>
          <p>
            {result.licensePlate} ({result.vehicleType}) assigned to spot{" "}
            <span className="font-mono">{result.spot.spotNumber}</span> (
            {result.spot.spotType}, Floor {result.spot.floor})
          </p>
        </div>
      )}
    </div>
  );
}
