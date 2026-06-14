import { useState } from "react";
import AvailabilityGrid from "./components/AvailabilityGrid";
import CheckInForm from "./components/CheckInForm";
import CheckOutForm from "./components/CheckOutForm";
import ActiveVehiclesTable from "./components/ActiveVehiclesTable";

const TABS = [
  { id: "dashboard", label: "Dashboard" },
  { id: "checkin", label: "Check-In" },
  { id: "checkout", label: "Check-Out" },
  { id: "active", label: "Active Vehicles" },
];

function App() {
  const [activeTab, setActiveTab] = useState("dashboard");
  const [refreshSignal, setRefreshSignal] = useState(0);

  const triggerRefresh = () => setRefreshSignal((n) => n + 1);

  return (
    <div className="min-h-screen bg-gray-100">
      <header className="bg-white border-b border-gray-200">
        <div className="max-w-5xl mx-auto px-4 py-4">
          <h1 className="text-2xl font-bold text-gray-900">Smart Parking Lot</h1>
        </div>
      </header>

      <nav className="bg-white border-b border-gray-200">
        <div className="max-w-5xl mx-auto px-4">
          <div className="flex gap-6">
            {TABS.map((tab) => (
              <button
                key={tab.id}
                onClick={() => setActiveTab(tab.id)}
                className={`py-3 text-sm font-medium border-b-2 transition-colors ${
                  activeTab === tab.id
                    ? "border-blue-600 text-blue-600"
                    : "border-transparent text-gray-500 hover:text-gray-700"
                }`}
              >
                {tab.label}
              </button>
            ))}
          </div>
        </div>
      </nav>

      <main className="max-w-5xl mx-auto px-4 py-6">
        {activeTab === "dashboard" && <AvailabilityGrid refreshSignal={refreshSignal} />}
        {activeTab === "checkin" && <CheckInForm onCheckedIn={triggerRefresh} />}
        {activeTab === "checkout" && <CheckOutForm onCheckedOut={triggerRefresh} />}
        {activeTab === "active" && (
          <ActiveVehiclesTable refreshSignal={refreshSignal} onCheckedOut={triggerRefresh} />
        )}
      </main>
    </div>
  );
}

export default App;
