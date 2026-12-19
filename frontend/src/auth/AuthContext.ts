import {
  createContext,
  useContext,
} from 'react'

import type {
  CustomerProfileResponse,
} from '../types/customer'

// =====================================================
// 1. STATO DELL'AUTENTICAZIONE
// =====================================================

export type AuthState =
  | {
      status: 'checking'
    }
  | {
      status: 'anonymous'
    }
  | {
      status: 'authenticated'
      customer: CustomerProfileResponse
    }
  | {
      status: 'error'
      message: string
    }

// =====================================================
// 2. RISULTATO DELLA VERIFICA DELLA SESSIONE
// =====================================================

export type SessionResult = Exclude<
  AuthState,
  { status: 'checking' }
>

// =====================================================
// 3. CONTRATTO DEL CONTESTO
// =====================================================

export interface AuthContextValue {
  state: AuthState

  refreshSession: () => Promise<SessionResult>

  signOut: () => Promise<void>
}

// =====================================================
// 4. CREAZIONE DEL CONTESTO
// =====================================================

export const AuthContext =
  createContext<AuthContextValue | null>(null)

// =====================================================
// 5. HOOK PERSONALIZZATO
// =====================================================

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext)

  if (context === null) {
    throw new Error(
      'useAuth deve essere utilizzato dentro AuthProvider.',
    )
  }

  return context
}