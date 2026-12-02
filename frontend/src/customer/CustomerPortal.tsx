import { useEffect, useState } from 'react';
import { StorefrontApp } from '../apps/StorefrontApp';
import { CustomerAuthProvider } from './CustomerAuth';
import { CustomerAuthPage } from './CustomerAuthPage';
import './customer-auth.css';

export function navigateCustomer(path: '/login' | '/register' | '/client4', identifier?: string): void {
  window.history.pushState(identifier ? { registeredIdentifier: identifier } : null, '', path);
  window.dispatchEvent(new PopStateEvent('popstate'));
  window.scrollTo?.(0, 0);
}
export function CustomerPortal() {
  const [path, setPath] = useState(window.location.pathname);
  useEffect(() => {
    const change = () => setPath(window.location.pathname);
    window.addEventListener('popstate', change); return () => window.removeEventListener('popstate', change);
  }, []);
  return <CustomerAuthProvider>
    {path === '/login' || path === '/register' ? <CustomerAuthPage key={path} mode={path === '/register' ? 'register' : 'login'} /> : <StorefrontApp />}
  </CustomerAuthProvider>;
}
