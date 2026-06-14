import { useState } from "react";
import { api } from "../api/client";

export default function CheckOutForm({ onCheckedOut }) {
  const [licensePlate, setLicensePlate] = useState("");
  const [result, setResult] = useState(null);
  const [error, setError] = useState(null);
  const [submitting, setSubmitting] = useState(false);

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError(null);
    setResult(null);
    setSubmitting(true);
    try {
      const receipt = await api.checkOut(licensePlate.trim());
      setResult(receipt);
      setLicensePlate("");
      onCheckedOut?.();
    } catch (err) {
      setError(err.message);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="max-w-md">
      <h2 className="text-xl font-semibold text-gray-800 mb-4">Check Out</h2>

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

        <button
          type="submit"
          disabled={submitting}
          className="rounded bg-blue-600 px-4 py-2 text-white font-medium hover:bg-blue-700 disabled:opacity-50"
        >
          {submitting ? "Checking out..." : "Check Out"}
        </button>
      </form>

      {error && (
        <div className="mt-4 rounded border border-red-300 bg-red-50 px-4 py-3 text-red-700">
          {error}
        </div>
      )}

      {result && (
        <div className="mt-4 rounded border border-green-300 bg-green-50 px-4 py-3 text-green-800">
          <p className="font-medium">
            {result.licensePlate} checked out (Ticket #{result.ticketId})
          </p>
          <p>Duration: {result.durationMinutes} min</p>
          <p className="text-lg font-semibold">Fee: ₹{Number(result.fee).toFixed(2)}</p>
        </div>
      )}
    </div>
  );
}
