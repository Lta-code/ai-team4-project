import { useEffect, useState } from 'react';
import { StorefrontApp } from '../apps/StorefrontApp';
import { CustomerAuthProvider } from './CustomerAuth';
import { CustomerAuthPage } from './CustomerAuthPage';
import './customer-auth.css';

export function navigateCustomer(path: '/login' | '/register' | '/client4' | '/staff4' | '/admin4', identifier?: string): void {
  if (path === '/staff4' || path === '/admin4') {
    window.location.replace(path);
    return;
  }
  window.history.pushState(identifier ? { registeredIdentifier: identifier } : null, '', path);
  window.dispatchEvent(new PopStateEvent('popstate'));
  window.scrollTo?.(0, 0);
}

function afterCustomerLogout(): void {
  window.history.replaceState(null, '', '/login');
  window.dispatchEvent(new PopStateEvent('popstate'));
}

export function CustomerPortal() {
  const [path, setPath] = useState(window.location.pathname);
  useEffect(() => {
    const change = () => setPath(window.location.pathname);
    window.addEventListener('popstate', change); return () => window.removeEventListener('popstate', change);
  }, []);
  return <CustomerAuthProvider onLoggedOut={afterCustomerLogout}>
    {path === '/login' || path === '/register' ? <CustomerAuthPage key={path} mode={path === '/register' ? 'register' : 'login'} /> : <StorefrontApp />}
  </CustomerAuthProvider>;
}
