import { useEffect, useRef, useState, type FormEvent } from 'react';
import { ArrowLeft, ArrowRight, Check, Eye, EyeOff, LockKeyhole, Mail, User, X } from 'lucide-react';
import hero from '../assets/auth-editorial.png';
import { customerAuthApi, CustomerAuthError, type CustomerRegistration } from '../services/customerAuthApi';
import { useCustomerAuth } from './CustomerAuth';
import { navigateCustomer } from './CustomerPortal';
import { roleRoutes } from '../services/authRoutes';

export function validateRegistration(value: CustomerRegistration): Record<string, string> {
  const errors: Record<string, string> = {};
  if (!value.fullName.trim() || value.fullName.length > 120) errors.fullName = 'Bạn nhập họ và tên, tối đa 120 ký tự nhé.';
  if (!/^[a-z0-9][a-z0-9_.-]{2,29}$/i.test(value.username.trim())) errors.username = 'Dùng 3–30 ký tự: chữ, số, dấu chấm, gạch dưới hoặc gạch ngang.';
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value.email.trim())) errors.email = 'Bạn nhập địa chỉ email hợp lệ nhé.';
  if (Array.from(value.password).length < 8 || new TextEncoder().encode(value.password).length > 72) errors.password = 'Mật khẩu cần ít nhất 8 ký tự, tối đa 72 byte UTF-8.';
  if (value.password !== value.confirmPassword) errors.confirmPassword = 'Mật khẩu xác nhận chưa khớp.';
  return errors;
}

export function CustomerAuthPage({ mode }: { mode: 'login' | 'register' }) {
  const register = mode === 'register';
  const auth = useCustomerAuth();
  const [value, setValue] = useState<CustomerRegistration>({ fullName: '', username: '', email: '', password: '', confirmPassword: '' });
  const [identifier, setIdentifier] = useState<string>(() => typeof window.history.state?.registeredIdentifier === 'string' ? window.history.state.registeredIdentifier : '');
  const [visible, setVisible] = useState(false);
  const [confirmVisible, setConfirmVisible] = useState(false);
  const [busy, setBusy] = useState(false);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [notice, setNotice] = useState('');
  const [success, setSuccess] = useState<string | null>(null);
  const inFlight = useRef(false);
  const mounted = useRef(true);
  useEffect(() => { mounted.current = true; return () => { mounted.current = false; }; }, []);
  useEffect(() => {
    document.title = `${register ? 'Đăng ký' : 'Đăng nhập'} — ATELIER 4`;
    return () => { document.title = 'ATELIER 4'; };
  }, [register]);
  useEffect(() => {
    if (!success) return;
    const timer = setTimeout(() => navigateCustomer('/login', success), 10000);
    return () => clearTimeout(timer);
  }, [success]);
  const change = (name: keyof CustomerRegistration, text: string) => {
    setValue(old => ({ ...old, [name]: text })); setErrors(old => ({ ...old, [name]: '' }));
  };
  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (inFlight.current || success) return;
    const invalid = register ? validateRegistration(value) : {
      ...(!identifier.trim() ? { identifier: 'Bạn nhập tên tài khoản hoặc email nhé.' } : {}),
      ...(!value.password ? { password: 'Bạn nhập mật khẩu nhé.' } : {})
    };
    setErrors(invalid); setNotice(''); if (Object.keys(invalid).length) return;
    inFlight.current = true; setBusy(true);
    try {
      if (register) {
        const created = await customerAuthApi.register(value);
        if (mounted.current) { setValue(old => ({ ...old, password: '', confirmPassword: '' })); setSuccess(created.username); }
      } else {
        const role = await auth.login(identifier, value.password);
        if (mounted.current) { setValue(old => ({ ...old, password: '' })); navigateCustomer(roleRoutes[role]); }
      }
    } catch (error) {
      if (mounted.current) {
        setNotice(error instanceof Error ? error.message : 'Chưa thể xử lý yêu cầu. Bạn thử lại nhé.');
        if (error instanceof CustomerAuthError) setErrors(error.fields);
      }
    } finally { inFlight.current = false; if (mounted.current) setBusy(false); }
  };
  function field(name: keyof CustomerRegistration | 'identifier', label: string, placeholder: string, type = 'text') {
    const password = name === 'password' || name === 'confirmPassword';
    const shown = name === 'confirmPassword' ? confirmVisible : visible;
    const Icon = password ? LockKeyhole : name === 'email' ? Mail : User;
    return <div className="ca-field" key={name}>
      <label htmlFor={`ca-${name}`}>{label}</label>
      <div className={`ca-input-wrap ${errors[name] ? 'ca-invalid' : ''}`}>
        <Icon size={17} aria-hidden="true" />
        <input id={`ca-${name}`} name={name} type={password ? shown ? 'text' : 'password' : type}
          value={name === 'identifier' ? identifier : value[name]} placeholder={placeholder}
          autoComplete={name === 'password' ? register ? 'new-password' : 'current-password'
            : name === 'confirmPassword' ? 'new-password' : name === 'fullName' ? 'name' : name === 'identifier' ? 'username' : name}
          maxLength={password ? 72 : name === 'fullName' ? 120 : name === 'username' ? 30 : 255}
          disabled={busy || !!success} aria-invalid={!!errors[name]} aria-describedby={errors[name] ? `ca-error-${name}` : name === 'password' && register ? 'ca-password-hint' : undefined}
          onChange={event => name === 'identifier' ? (setIdentifier(event.target.value), setErrors(old => ({ ...old, identifier: '' }))) : change(name, event.target.value)} />
        {password && <button className="ca-reveal" type="button" aria-label={`${shown ? 'Ẩn' : 'Hiện'} ${name === 'confirmPassword' ? 'mật khẩu xác nhận' : 'mật khẩu'}`}
          onClick={() => name === 'confirmPassword' ? setConfirmVisible(!shown) : setVisible(!shown)}>{shown ? <Eye size={17} /> : <EyeOff size={17} />}</button>}
      </div>
      {errors[name] && <small id={`ca-error-${name}`} role="alert">{errors[name]}</small>}
    </div>;
  }
  return <div className="customer-auth">
    <header className="ca-header"><a className="ca-wordmark" href="/client4">ATELIER <span>4</span></a>
      <a className="ca-home" href="/client4"><ArrowLeft size={15} /> Trang chủ</a></header>
    <main className={`ca-layout ${register ? 'ca-register' : ''}`}>
      <section className="ca-form-column" aria-labelledby="ca-title">
        <div className="ca-form-content">
          <span className="ca-eyebrow">{register ? 'KHỞI ĐẦU MỘT PHONG CÁCH' : 'DẤU ẤN RIÊNG CỦA BẠN'}</span>
          <h1 id="ca-title">{register ? <>Trở thành<br /><em>thành viên.</em></> : <>Chào mừng<br /><em>trở lại.</em></>}</h1>
          <p className="ca-intro">{register ? 'Một tài khoản. Những lựa chọn mang dấu ấn của bạn.' : 'Khám phá phong cách dành riêng cho bạn.'}</p>
          <form onSubmit={event => { void submit(event); }} noValidate aria-label={register ? 'Đăng ký tài khoản' : 'Đăng nhập tài khoản'}>
            {register ? <>
              {field('fullName', 'Họ và tên', 'Nhập họ và tên của bạn')}
              {field('username', 'Tên tài khoản', 'Chọn tên tài khoản')}
              {field('email', 'Email', 'ban@email.com', 'email')}
            </> : field('identifier', 'Tên tài khoản hoặc email', 'Nhập tên tài khoản hoặc email')}
            {field('password', 'Mật khẩu', register ? 'Tạo mật khẩu của bạn' : 'Nhập mật khẩu')}
            {register && <><p className="ca-hint" id="ca-password-hint">Tối thiểu 8 ký tự. Mật khẩu phân biệt chữ hoa, chữ thường.</p>
              {field('confirmPassword', 'Xác nhận mật khẩu', 'Nhập lại mật khẩu')}</>}
            {notice && <div className="ca-error-notice" role="alert">{notice}</div>}
            <button type="submit" className="ca-primary" disabled={busy || !!success}>
              {busy ? 'Đang xử lý…' : register ? 'Tạo tài khoản' : 'Đăng nhập'}<ArrowRight size={17} aria-hidden="true" />
            </button>
          </form>
          <div className="ca-divider"><span>HOẶC</span></div>
          <button className="ca-google" type="button" disabled aria-describedby="ca-google-coming"><span aria-hidden="true">G</span>Tiếp tục với Google</button>
          <p className="ca-coming" id="ca-google-coming">Google — Sắp ra mắt</p>
          <p className="ca-switch">{register ? 'Bạn đã có tài khoản?' : 'Bạn chưa có tài khoản?'}{' '}
            <a href={register ? '/login' : '/register'} onClick={event => { event.preventDefault(); navigateCustomer(register ? '/login' : '/register'); }}>{register ? 'Đăng nhập' : 'Đăng ký ngay'}</a></p>
        </div>
        <p className="ca-form-footer">ATELIER 4 <span>•</span> Phong cách vượt thời gian</p>
      </section>
      <aside className="ca-visual" aria-label="Phong cách ATELIER 4">
        <img src={hero} alt="Thời trang đen thanh lịch trong ánh sáng vàng ấm" />
        <div className="ca-visual-shade" />
        <div className="ca-visual-copy"><span>BỘ SƯU TẬP ATELIER 4</span><h2>Phong cách bắt đầu<br />từ chính bạn.</h2><p>Thanh lịch trong từng lựa chọn.</p></div>
        <span className="ca-photo-index" aria-hidden="true">01 — 04</span>
      </aside>
    </main>
    {success && <div className="ca-success-backdrop"><section className="ca-success" role="dialog" aria-modal="true" aria-labelledby="ca-success-title" aria-describedby="ca-success-body"
      onKeyDown={event => {
        if (event.key === 'Escape') { navigateCustomer('/login', success); return; }
        if (event.key !== 'Tab') return;
        const buttons = event.currentTarget.querySelectorAll<HTMLButtonElement>('button');
        const first = buttons[0], last = buttons[buttons.length - 1];
        if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last.focus(); }
        else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first.focus(); }
      }}>
      <button type="button" className="ca-close" aria-label="Đóng thông báo và đến đăng nhập" autoFocus onClick={() => navigateCustomer('/login', success)}><X size={19} /></button>
      <span className="ca-success-icon"><Check size={28} /></span>
      <span className="ca-eyebrow">CHÀO MỪNG ĐẾN ATELIER 4</span><h2 id="ca-success-title">Đăng ký thành công!</h2>
      <p id="ca-success-body">Tài khoản của bạn đã được tạo. Hãy đăng nhập để bắt đầu mua sắm cùng ATELIER 4.</p>
      <button type="button" className="ca-primary" onClick={() => navigateCustomer('/login', success)}>Đăng nhập ngay<ArrowRight size={17} /></button>
      <p className="ca-coming">Tự động chuyển đến đăng nhập sau 10 giây.</p><div className="ca-countdown" aria-hidden="true"><span /></div>
    </section></div>}
  </div>;
}
