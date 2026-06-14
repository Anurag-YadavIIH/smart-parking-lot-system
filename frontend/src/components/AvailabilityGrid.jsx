import { useEffect, useState } from "react";
import { api } from "../api/client";

const SPOT_TYPES = ["MOTORCYCLE", "COMPACT", "LARGE"];
const REFRESH_MS = 5000;

function groupByFloor(rows) {
  const floors = new Map();
  for (const row of rows) {
    if (!floors.has(row.floor)) floors.set(row.floor, new Map());
    const spotTypes = floors.get(row.floor);
    if (!spotTypes.has(row.spotType)) {
      spotTypes.set(row.spotType, { available: 0, occupied: 0, outOfService: 0 });
    }
    const counts = spotTypes.get(row.spotType);
    if (row.status === "AVAILABLE") counts.available += row.count;
    else if (row.status === "OCCUPIED") counts.occupied += row.count;
    else counts.outOfService += row.count;
  }
  return [...floors.entries()].sort((a, b) => a[0] - b[0]);
}

export default function AvailabilityGrid({ refreshSignal }) {
  const [rows, setRows] = useState([]);
  const [error, setError] = useState(null);

  useEffect(() => {
    let cancelled = false;

    const load = () => {
      api
        .availability()
        .then((data) => {
          if (!cancelled) {
            setRows(data);
            setError(null);
          }
        })
        .catch((err) => {
          if (!cancelled) setError(err.message);
        });
    };

    load();
    const interval = setInterval(load, REFRESH_MS);
    return () => {
      cancelled = true;
      clearInterval(interval);
    };
  }, [refreshSignal]);

  const floors = groupByFloor(rows);

  return (
    <div>
      <h2 className="text-xl font-semibold text-gray-800 mb-4">
        Live Availability
      </h2>

      {error && (
        <p className="text-red-600 mb-4">Failed to load availability: {error}</p>
      )}

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {floors.map(([floorNumber, spotTypes]) => (
          <div
            key={floorNumber}
            className="rounded-lg border border-gray-200 bg-white p-4 shadow-sm"
          >
            <h3 className="text-lg font-medium text-gray-900 mb-3">
              Floor {floorNumber}
            </h3>
            <div className="space-y-3">
              {SPOT_TYPES.map((type) => {
                const counts = spotTypes.get(type) ?? {
                  available: 0,
                  occupied: 0,
                  outOfService: 0,
                };
                const total = counts.available + counts.occupied + counts.outOfService;
                const occupiedPct = total === 0 ? 0 : (counts.occupied / total) * 100;
                const availablePct = total === 0 ? 0 : (counts.available / total) * 100;

                return (
                  <div key={type}>
                    <div className="flex justify-between text-sm text-gray-600 mb-1">
                      <span>{type}</span>
                      <span>
                        {counts.available} / {total} available
                      </span>
                    </div>
                    <div className="h-2 w-full rounded bg-red-200 overflow-hidden flex">
                      <div
                        className="h-full bg-green-500"
                        style={{ width: `${availablePct}%` }}
                      />
                      <div
                        className="h-full bg-red-500"
                        style={{ width: `${occupiedPct}%` }}
                      />
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        ))}
      </div>

      {floors.length === 0 && !error && (
        <p className="text-gray-500">Loading availability...</p>
      )}
    </div>
  );
}
