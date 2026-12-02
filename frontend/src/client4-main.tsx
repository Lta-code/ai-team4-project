import React from 'react';
import ReactDOM from 'react-dom/client';
import { CustomerPortal } from './customer/CustomerPortal';
import './styles.css';
import './styles/storefront.css';

ReactDOM.createRoot(document.getElementById('root') as HTMLElement).render(
  <React.StrictMode>
    <CustomerPortal />
  </React.StrictMode>
);
