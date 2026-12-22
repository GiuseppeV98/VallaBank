import {
  useCallback,
  useEffect,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
} from 'react'
import type { ReactNode } from 'react'

import { ApiError } from '../api/ApiError'

import {
  getCurrentCustomer,
  logout,
} from '../api/authApi'

import { AuthContext } from './AuthContext'

import {
  subscribeToSessionUnauthorized,
} from './sessionEvents'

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
// 2. OPERAZIONE DI AUTENTICAZIONE IN CORSO
// =====================================================

interface AuthOperation {
  kind: 'refresh' | 'logout'
  controller: AbortController
}

// =====================================================
// 3. VERIFICA DELLA SESSIONE PRESSO SPRING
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
// 4. COMPONENTE PROVIDER
// =====================================================

export function AuthProvider({
  children,
}: AuthProviderProps) {
  const [state, setState] =
    useState<AuthState>({
      status: 'checking',
    })

  const activeOperation =
    useRef<AuthOperation | null>(null)

  // ===================================================
  // 5. AGGIORNAMENTO ESPLICITO DELLA SESSIONE
  // ===================================================

  const refreshSession = useCallback(
  async (
    reason: 'manual' | 'unauthorized' = 'manual',
  ): Promise<SessionResult> => {    // Una verifica non deve interrompere un logout.

      if (
        activeOperation.current?.kind === 'logout'
      ) {
        throw new DOMException(
          'Logout in corso.',
          'AbortError',
        )
      }

      // Annullamento delle verifiche precedenti.

      activeOperation.current?.controller.abort()

      const operation: AuthOperation = {
        kind: 'refresh',
        controller: new AbortController(),
      }

      activeOperation.current = operation

      const signal = operation.controller.signal

      setState({
        status: 'checking',
      })

      try {
        const result = await resolveSession(signal)

        // Impedisce alle risposte superate o annullate
        // di modificare lo stato corrente.

        if (
          signal.aborted ||
          activeOperation.current !== operation
        ) {
          throw new DOMException(
            'Verifica della sessione annullata.',
            'AbortError',
          )
        }

        if (
  reason === 'unauthorized' &&
  result.status === 'authenticated'
) {
  const inconsistentSession: SessionResult = {
    status: 'error',
    message:
      'Una richiesta bancaria non è stata autorizzata. ' +
      'Verifica nuovamente lo stato della sessione.',
  }

  setState(inconsistentSession)

  return inconsistentSession
}

setState(result)

return result
      } finally {
        if (activeOperation.current === operation) {
          activeOperation.current = null
        }
      }
    },
    [],
  )

  // ===================================================
  // 6. LOGOUT DEL CLIENTE
  // ===================================================

  const signOut = useCallback(
    async (): Promise<void> => {
      if (
        activeOperation.current?.kind === 'logout'
      ) {
        return
      }

      activeOperation.current?.controller.abort()

      const operation: AuthOperation = {
        kind: 'logout',
        controller: new AbortController(),
      }

      activeOperation.current = operation

      const signal = operation.controller.signal

      setState({
        status: 'checking',
      })

      try {
        await logout(signal)

        if (
          signal.aborted ||
          activeOperation.current !== operation
        ) {
          return
        }

        setState({
          status: 'anonymous',
        })
      } catch {
        if (
          signal.aborted ||
          activeOperation.current !== operation
        ) {
          return
        }

        setState({
          status: 'error',

          message:
            'Non è stato possibile confermare il logout. ' +
            'Verifica nuovamente lo stato della sessione.',
        })
      } finally {
        if (activeOperation.current === operation) {
          activeOperation.current = null
        }
      }
    },
    [],
  )

  // ===================================================
  // 7. VERIFICA INIZIALE DELLA SESSIONE
  // ===================================================

  useEffect(() => {
    const operation: AuthOperation = {
      kind: 'refresh',
      controller: new AbortController(),
    }

    activeOperation.current = operation

    const signal = operation.controller.signal

    // Lo stato iniziale è già checking.
    // Aggiorniamo React soltanto dopo la risposta HTTP.

    void resolveSession(signal)
      .then((result) => {
        if (
          !signal.aborted &&
          activeOperation.current === operation
        ) {
          setState(result)
        }
      })
      .catch(() => {
        // Le verifiche annullate non devono modificare
        // lo stato dell'applicazione.
      })
      .finally(() => {
        if (activeOperation.current === operation) {
          activeOperation.current = null
        }
      })

    return () => {
      activeOperation.current?.controller.abort()
      activeOperation.current = null
    }
  }, [])

    // ===================================================
  // 8. RILEVAMENTO DELLE SESSIONI NON PIÙ VALIDE
  // ===================================================

  useLayoutEffect(() => {
    if (state.status !== 'authenticated') {
      return
    }

    // Il listener deve essere disponibile prima degli
    // useEffect dei componenti bancari che avviano
    // automaticamente richieste HTTP.

    const unsubscribe =
      subscribeToSessionUnauthorized(() => {
        if (activeOperation.current !== null) {
          return
        }

        void refreshSession('unauthorized').catch(() => {
          // Una verifica annullata non deve modificare
          // lo stato dell'applicazione.
        })
      })

    return unsubscribe
  }, [state, refreshSession])
  
  // ===================================================
  // 9. VALORE CONDIVISO DAL CONTESTO
  // ===================================================

  const value = useMemo<AuthContextValue>(
    () => ({
      state,
      refreshSession,
      signOut,
    }),
    [state, refreshSession, signOut],
  )

  // ===================================================
  // 10. DISTRIBUZIONE DEL CONTESTO
  // ===================================================

  return (
    <AuthContext.Provider value={value}>
      {children}
    </AuthContext.Provider>
  )
}