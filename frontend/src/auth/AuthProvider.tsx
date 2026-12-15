import {
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
} from 'react'

import type { ReactNode } from 'react'

import { ApiError } from '../api/ApiError'

import {
  getCurrentCustomer,
} from '../api/authApi'

import { AuthContext } from './AuthContext'

import type {
  AuthState,
  AuthContextValue,
  SessionResult,
} from './AuthContext'

// =====================================================
// 1. PROPRIETÀ DEL PROVIDER
// =====================================================

interface AuthProviderProps {
  children: ReactNode
}

// =====================================================
// 2. VERIFICA DELLA SESSIONE PRESSO SPRING
// =====================================================

async function resolveSession(
  signal: AbortSignal,
): Promise<SessionResult> {
  try {
    const customer =
      await getCurrentCustomer(signal)

    return {
      status: 'authenticated',
      customer,
    }
  } catch (error) {
    if (signal.aborted) {
      throw error
    }

    if (
      error instanceof ApiError &&
      error.kind === 'HTTP' &&
      error.status === 401
    ) {
      return {
        status: 'anonymous',
      }
    }

    return {
      status: 'error',

      message:
        error instanceof ApiError
          ? error.message
          : 'Impossibile verificare la sessione.',
    }
  }
}

// =====================================================
// 3. COMPONENTE PROVIDER
// =====================================================

export function AuthProvider({
  children,
}: AuthProviderProps) {
  const [state, setState] =
    useState<AuthState>({
      status: 'checking',
    })

  const activeRequest =
    useRef<AbortController | null>(null)

  // ===================================================
  // 4. AGGIORNAMENTO DELLA SESSIONE
  // ===================================================

  const refreshSession = useCallback(
    async (): Promise<SessionResult> => {
      // Annulla eventuali verifiche precedenti.

      activeRequest.current?.abort()

      const controller = new AbortController()

      activeRequest.current = controller

      setState({
        status: 'checking',
      })

      try {
        const result = await resolveSession(
          controller.signal,
        )

        // Una risposta superata da una nuova richiesta
        // non deve modificare lo stato corrente.

        if (
          controller.signal.aborted ||
          activeRequest.current !== controller
        ) {
          throw new DOMException(
            'Verifica della sessione annullata.',
            'AbortError',
          )
        }

        setState(result)

        return result
      } finally {
        if (activeRequest.current === controller) {
          activeRequest.current = null
        }
      }
    },
    [],
  )

  // ===================================================
  // 5. VERIFICA INIZIALE DELLA SESSIONE
  // ===================================================

  useEffect(() => {
    void refreshSession().catch(() => {
      // Le verifiche annullate non devono modificare
      // lo stato dell'applicazione.
    })

    return () => {
      activeRequest.current?.abort()
      activeRequest.current = null
    }
  }, [refreshSession])

  // ===================================================
  // 6. VALORE CONDIVISO DAL CONTESTO
  // ===================================================

  const value = useMemo<AuthContextValue>(
    () => ({
      state,
      refreshSession,
    }),
    [state, refreshSession],
  )

  // ===================================================
  // 7. DISTRIBUZIONE DEL CONTESTO
  // ===================================================

  return (
    <AuthContext.Provider value={value}>
      {children}
    </AuthContext.Provider>
  )
}