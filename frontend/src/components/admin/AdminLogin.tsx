import React, { useState } from 'react';
import { Lock, LogIn, ShieldAlert } from 'lucide-react';
import type { ApiErrorResponse } from '../../types/contracts';
import type { ApiMode } from '../../services/chatApiClient';
import { getDemoStaffAccounts } from '../../services/staffApiClient';

export interface AdminLoginProps {
  mode: ApiMode;
  onLogin: (email: string, password: string) => Promise<void>;
  isSubmitting: boolean;
  error: ApiErrorResponse | null;
}

export const AdminLogin: React.FC<AdminLoginProps> = ({
  mode,
  onLogin,
  isSubmitting,
  error
}) => {
  const [email, setEmail] = useState<string>('');
  const [password, setPassword] = useState<string>('');
  const demoAccounts = mode === 'mock' ? getDemoStaffAccounts() : [];

  const handleSubmit = (e: React.FormEvent<HTMLFormElement>): void => {
    e.preventDefault();
    void onLogin(email, password);
  };

  return (
    <section className="panel admin-panel admin-login-panel">
      <header className="panel-header admin-header">
        <div className="header-icon-title">
          <Lock size={18} />
          <div>
            <h2>Đăng nhập Staff / Admin Console</h2>
            <div className="sub-meta">
              Xác thực tách biệt với Guest session (<code>Authorization: Bearer</code>) |
              Mode: <code>{mode.toUpperCase()}</code>
            </div>
          </div>
        </div>
      </header>

      <div className="admin-login-body">
        {error && (
          <div
            className="alert-banner alert-error"
            role="alert"
            data-testid="admin-login-error"
          >
            <ShieldAlert size={16} />
            <div>
              <strong>[{error.code}]</strong> {error.message}
            </div>
          </div>
        )}

        <form
          className="admin-login-form"
          data-testid="admin-login-form"
          onSubmit={handleSubmit}
        >
          <label>
            Email nhân viên / quản trị:
            <input
              type="text"
              data-testid="admin-login-email"
              placeholder="VD: khoa.staff@team4shop.vn"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              disabled={isSubmitting}
            />
          </label>

          <label>
            Mật khẩu:
            <input
              type="password"
              data-testid="admin-login-password"
              placeholder="Nhập mật khẩu..."
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              disabled={isSubmitting}
            />
          </label>

          <button
            type="submit"
            className="btn-primary"
            data-testid="admin-login-submit"
            disabled={isSubmitting}
          >
            <LogIn size={15} /> {isSubmitting ? 'Đang đăng nhập...' : 'Đăng nhập'}
          </button>
        </form>

        {mode === 'mock' && demoAccounts.length > 0 && (
          <div className="demo-accounts-box">
            <div className="demo-accounts-title">
              Đăng nhập nhanh tài khoản Demo (chỉ bật khi <code>VITE_API_MODE=mock</code>):
            </div>
            <div className="demo-accounts-actions">
              {demoAccounts.map((acc) => (
                <button
                  key={acc.id}
                  type="button"
                  className="btn-secondary-xs"
                  data-testid={
                    acc.role === 'ADMIN' ? 'quick-login-admin' : 'quick-login-staff'
                  }
                  disabled={isSubmitting}
                  onClick={() => {
                    void onLogin(acc.email, 'demo123');
                  }}
                >
                  {acc.id} — {acc.fullName} ({acc.role})
                </button>
              ))}
            </div>
          </div>
        )}
      </div>
    </section>
  );
};
