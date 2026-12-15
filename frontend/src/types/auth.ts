// =====================================================
// 1. CREDENZIALI DI AUTENTICAZIONE
// =====================================================

export interface LoginRequest {
  email: string
  password: string
}

// =====================================================
// 2. RISPOSTA DEL SERVER RELATIVA AL TOKEN CSRF
// =====================================================

export interface CsrfResponse {
  headerName: string
  parameterName: string
  token: string
}