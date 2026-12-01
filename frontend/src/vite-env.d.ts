/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_API_MODE?: string;
  readonly VITE_API_BASE_URL?: string;
  readonly VITE_WS_ENDPOINT?: string;
  readonly VITE_WS_GUEST_DESTINATION?: string;
  readonly VITE_WS_STAFF_DESTINATION?: string;
  readonly VITE_STAFF_LOGIN_PATH?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}
