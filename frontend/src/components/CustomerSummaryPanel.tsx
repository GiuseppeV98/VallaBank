
import { useEffect, useState } from 'react'

import { ApiError } from '../api/ApiError'
import { getCustomerSummary } from '../api/customerApi'
import { formatBalance } from '../utils/formatMoney'
import type {
  CustomerSummaryResponse,
} from '../types/customer'

// =====================================================
// 1. STATI DEL RIEPILOGO BANCARIO
// =====================================================

type SummaryState =
  | { status: 'loading' }
  | {
      status: 'success'
      data: CustomerSummaryResponse
    }
  | {
      status: 'error'
      message: string
      httpStatus: number | null
    }



// =====================================================
// 3. COMPONENTE RIEPILOGO BANCARIO
// =====================================================

function CustomerSummaryPanel() {
  const [state, setState] = useState<SummaryState>({
    status: 'loading',
  })

  const [requestId, setRequestId] = useState(0)

  // ===================================================
  // 4. AGGIORNAMENTO MANUALE DEL RIEPILOGO
  // ===================================================

  function loadSummary(): void {
    setState({
      status: 'loading',
    })

    setRequestId((previous) => previous + 1)
  }

  // ===================================================
  // 5. CARICAMENTO AUTOMATICO DAL BACKEND
  // ===================================================

  useEffect(() => {
    const controller = new AbortController()

    async function fetchSummary(): Promise<void> {
      try {
        const summary = await getCustomerSummary(
          controller.signal,
        )

        if (controller.signal.aborted) {
          return
        }

        setState({
          status: 'success',
          data: summary,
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
          message: 'Si è verificato un errore inatteso.',
          httpStatus: null,
        })
      }
    }

    void fetchSummary()

    return () => {
      controller.abort()
    }
  }, [requestId])

  // ===================================================
  // 6. TESTO DEL PULSANTE IN BASE ALLO STATO
  // ===================================================

  let buttonLabel: string

  switch (state.status) {
    case 'loading':
      buttonLabel = 'Caricamento...'
      break

    case 'error':
      buttonLabel = 'Riprova'
      break

    case 'success':
      buttonLabel = 'Aggiorna riepilogo'
      break
  }

  // ===================================================
  // 7. INTERFACCIA GRAFICA
  // ===================================================

  return (
    <section
      className="summary-panel dashboard-summary-panel"
      aria-labelledby="summary-title"
      aria-busy={state.status === 'loading'}
    >
      <h2 id="summary-title">
        Riepilogo bancario
      </h2>

      <div
        className="summary-feedback"
        aria-live="polite"
      >
        {state.status === 'loading' && (
          <p className="summary-description">
            Caricamento del riepilogo bancario...
          </p>
        )}

        {state.status === 'error' && (
          <div className="summary-error">
            <strong>
              {state.httpStatus !== null
                ? `Errore HTTP ${state.httpStatus}`
                : 'Richiesta non riuscita'}
            </strong>

            <p>{state.message}</p>
          </div>
        )}

        {state.status === 'success' && (
          <>
            <div className="summary-metrics">
              <article className="summary-metric">
                <p>Conti totali</p>
                <strong>
                  {state.data.accountsCount}
                </strong>
              </article>

              <article className="summary-metric">
                <p>Conti attivi</p>
                <strong>
                  {state.data.activeAccounts}
                </strong>
              </article>

              {state.data.balancesByCurrency.map(
                (balance) => (
                <article
                    key={balance.currency}
                    className="summary-metric dashboard-balance-card"
                  >
                    <p>
                      Saldo complessivo · {balance.currency}
                    </p>

                    <strong>
                      {formatBalance(
                        balance.totalBalance,
                        balance.currency,
                      )}
                    </strong>

                    <p>
                      {balance.accounts}{' '}
                      {balance.accounts === 1
                        ? 'conto'
                        : 'conti'}
                    </p>
                  </article>
                ),
              )}
            </div>

            {state.data.accountsCount === 0 && (
              <p className="summary-description">
                Non hai ancora conti bancari VallaBank.
              </p>
            )}
          </>
        )}
      </div>

      <button
        type="button"
        className="summary-button"
        onClick={loadSummary}
        disabled={state.status === 'loading'}
      >
        {buttonLabel}
      </button>
    </section>
  )
}

export default CustomerSummaryPanel
