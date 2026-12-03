import React from 'react';
import ReactDOM from 'react-dom/client';
import { InternalPortal } from './apps/InternalPortal';
import './styles.css';
import './styles/admin.css';
import './styles/qa.css';

ReactDOM.createRoot(document.getElementById('root') as HTMLElement).render(
  <React.StrictMode>
    <InternalPortal role={/^\/staff4\/?$/.test(window.location.pathname) ? 'STAFF' : 'ADMIN'} />
  </React.StrictMode>
);
