import React, { useEffect, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { Dashboard } from './App.jsx';
import { loadConfig } from './config.js';
import { completeSignIn } from './auth.js';
import './styles.css';

function Bootstrap() {
  const [config, setConfig] = useState(null), [error, setError] = useState('');
  useEffect(() => {
    let active = true;
    (async () => {
      try { const value = await loadConfig(); await completeSignIn(value); if (active) setConfig(value); }
      catch (e) { if (active) setError(e.message); }
    })();
    return () => { active = false; };
  }, []);
  if (error) return <main className="setup panel"><span className="eyebrow">ORDER PLATFORM</span><h1>One step before live.</h1><p role="alert">{error}</p><p>Use the dashboard configuration instructions in README.md, then reload this page.</p></main>;
  if (!config) return <main className="setup panel"><h1>Opening Order Platform…</h1></main>;
  return <Dashboard config={config} />;
}
createRoot(document.getElementById('root')).render(<React.StrictMode><Bootstrap /></React.StrictMode>);
