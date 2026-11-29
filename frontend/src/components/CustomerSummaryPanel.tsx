import { useEffect, useState } from 'react'

import { ApiError } from '../api/ApiError'
import { getCustomerSummary } from '../api/customerApi'

import type { CustomerSummaryResponse } from '../types/customer'

type SummaryState =
  | { status: 'idle' }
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

function CustomerSummaryPanel() {
  const [state, setState] = useState<SummaryState>({
    status: 'idle',
  })

  const [requestId, setRequestId] = useState(0)

  function loadSummary() {
    setState({ status: 'loading' })
    setRequestId((previous) => previous + 1)
  }

  useEffect(() => {
    if (requestId === 0) {
      return
    }

    const controller = new AbortController()

    async function fetchSummary() {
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

  return (
    <section
      className="summary-panel"
      aria-labelledby="summary-title"
      aria-busy={state.status === 'loading'}
    >
      <h2 id="summary-title">
        Riepilogo bancario
      </h2>

      <div className="summary-feedback" aria-live="polite">
        {state.status === 'idle' && (
          <p className="summary-description">
            Carica il riepilogo dal backend VallaBank.
          </p>
        )}

        {state.status === 'loading' && (
          <p className="summary-description">
            Caricamento in corso...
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
          <div className="summary-metrics">
            <article className="summary-metric">
              <p>Conti totali</p>
              <strong>{state.data.accountsCount}</strong>
            </article>

            <article className="summary-metric">
              <p>Conti attivi</p>
              <strong>{state.data.activeAccounts}</strong>
            </article>
          </div>
        )}
      </div>

      <button
        type="button"
        className="summary-button"
        onClick={loadSummary}
        disabled={state.status === 'loading'}
      >
        {state.status === 'loading'
          ? 'Caricamento...'
          : state.status === 'error'
            ? 'Riprova'
            : state.status === 'success'
              ? 'Aggiorna riepilogo'
              : 'Carica riepilogo'}
      </button>
    </section>
  )
}

export default CustomerSummaryPanel
