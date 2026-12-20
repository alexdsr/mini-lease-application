import { Route, Routes } from 'react-router';

export const APP_TITLE = 'Mini Lease Application';

function Placeholder() {
  return (
    <main>
      <h1>{APP_TITLE}</h1>
      <p>Coming soon.</p>
    </main>
  );
}

export default function App() {
  return (
    <Routes>
      <Route path="/" element={<Placeholder />} />
    </Routes>
  );
}
