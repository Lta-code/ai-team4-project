import React from 'react';
import ReactDOM from 'react-dom/client';
import { CustomerPortal as App } from './customer/CustomerPortal';
import './styles.css';
import './styles/storefront.css';
import './styles/admin.css';
import './styles/qa.css';

ReactDOM.createRoot(document.getElementById('root') as HTMLElement).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>
);
