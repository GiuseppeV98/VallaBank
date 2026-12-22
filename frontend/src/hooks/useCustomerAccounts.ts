
import { useEffect, useState } from 'react'

import { ApiError } from '../api/ApiError'
import { getCustomerAccounts } from '../api/customerApi'

import type { AccountResponse } from '../types/account'

// =====================================================
// 1. STATI DEL CARICAMENTO DEI CONTI
// =====================================================

export type AccountsState =
  | { status: 'loading' }
  | {
      status: 'success'
      data: AccountResponse[]
    }
  | {
      status: 'error'
      message: string
      httpStatus: number | null
    }

// =====================================================
// 2. CONTRATTO DEL CUSTOM HOOK
// =====================================================

interface CustomerAccountsResult {
  state: AccountsState
  reload: () => void
}

// =====================================================
// 3. CUSTOM HOOK
// =====================================================

export function useCustomerAccounts(
  customerId: string,
): CustomerAccountsResult {
  const [state, setState] =
    useState<AccountsState>({
      status: 'loading',
    })

  const [requestId, setRequestId] =
    useState(0)

  // ===================================================
  // 4. AGGIORNAMENTO MANUALE
  // ===================================================

  function reload(): void {
    setState({
      status: 'loading',
    })

    setRequestId((previous) => previous + 1)
  }

  // ===================================================
  // 5. CARICAMENTO AUTOMATICO
  // ===================================================

  useEffect(() => {
    const controller = new AbortController()

    async function fetchAccounts(): Promise<void> {
      try {
        const accounts =
          await getCustomerAccounts(
            customerId,
            controller.signal,
          )

        if (controller.signal.aborted) {
          return
        }

        setState({
          status: 'success',
          data: accounts,
        })
      } catch (error) {
        if (controller.signal.aborted) {
          return
        }

        if (error instanceof ApiError) {
          setState({
            status: 'error',
            message: error.message,
            httpStatus: error.status,
          })

          return
        }

        setState({
          status: 'error',
          message:
            'Impossibile recuperare i conti bancari.',
          httpStatus: null,
        })
      }
    }

    void fetchAccounts()

    return () => {
      controller.abort()
    }
  }, [customerId, requestId])

  // ===================================================
  // 6. ESPOSIZIONE DEL RISULTATO
  // ===================================================

  return {
    state,
    reload,
  }
}
