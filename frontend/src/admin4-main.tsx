import React from 'react';
import ReactDOM from 'react-dom/client';
import { AdminApp } from './apps/AdminApp';
import './styles.css';
import './styles/admin.css';
import './styles/qa.css';

ReactDOM.createRoot(document.getElementById('root') as HTMLElement).render(
  <React.StrictMode>
    <AdminApp />
  </React.StrictMode>
);
