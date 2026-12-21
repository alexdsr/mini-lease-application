import { useCallback, useState } from 'react';
import { NavLink, Route, Routes } from 'react-router';
import CostMeter from './CostMeter.jsx';
import ApplicationsPage from './pages/ApplicationsPage.jsx';
import ApplyPage from './pages/ApplyPage.jsx';
import DetailPage from './pages/DetailPage.jsx';

export const APP_TITLE = 'Mini Lease Application';

export default function App() {
  // Bumped after anything that may have called the bureau, so the cost meter reloads.
  const [statsVersion, setStatsVersion] = useState(0);
  const onBureauCall = useCallback(() => setStatsVersion((v) => v + 1), []);

  return (
    <>
      <header className="app-header">
        <h1>{APP_TITLE}</h1>
        <nav>
          <NavLink to="/" end>
            Apply
          </NavLink>
          <NavLink to="/applications">Applications</NavLink>
        </nav>
        <CostMeter version={statsVersion} />
      </header>
      <main>
        <Routes>
          <Route path="/" element={<ApplyPage onBureauCall={onBureauCall} />} />
          <Route path="/applications" element={<ApplicationsPage />} />
          <Route path="/applications/:id" element={<DetailPage onBureauCall={onBureauCall} />} />
        </Routes>
      </main>
    </>
  );
}
