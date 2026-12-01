import React from 'react';
import ReactDOM from 'react-dom/client';
import { StorefrontApp } from './apps/StorefrontApp';
import './styles.css';
import './styles/storefront.css';

ReactDOM.createRoot(document.getElementById('root') as HTMLElement).render(
  <React.StrictMode>
    <StorefrontApp />
  </React.StrictMode>
);
