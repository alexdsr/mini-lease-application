import { Route, Routes } from 'react-router';
import ApplyPage from './pages/ApplyPage.jsx';

export const APP_TITLE = 'Mini Lease Application';

export default function App() {
  return (
    <>
      <header className="app-header">
        <h1>{APP_TITLE}</h1>
      </header>
      <main>
        <Routes>
          <Route path="/" element={<ApplyPage />} />
        </Routes>
      </main>
    </>
  );
}
