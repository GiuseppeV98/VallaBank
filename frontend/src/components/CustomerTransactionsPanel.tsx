
import { useEffect, useState } from 'react'

import { ApiError } from '../api/ApiError'
import {
  getCustomerTransactions,
} from '../api/customerApi'

import { formatBalance } from '../utils/formatMoney'
import { maskIban } from '../utils/formatIban'

import type {
  CustomerTransactionResponse,
  CustomerTransactionsResponse,
} from '../types/customer'

import type {
  AccountResponse,
} from '../types/account'

import type {
  AccountsState,
} from '../hooks/useCustomerAccounts'

// =====================================================
// 1. CONFIGURAZIONE DELL'ANTEPRIMA
// =====================================================

const PREVIEW_SIZE = 5

// =====================================================
// 2. PROPRIETÀ DEL COMPONENTE
// =====================================================

interface CustomerTransactionsPanelProps {
  accountsState: AccountsState
}

// =====================================================
// 3. STATI DEI MOVIMENTI
// =====================================================

type TransactionsState =
  | { status: 'loading' }
  | {
      status: 'success'
      data: CustomerTransactionsResponse
    }
  | {
      status: 'error'
      message: string
      httpStatus: number | null
    }

// =====================================================
// 4. ETICHETTE DEI PULSANTI
// =====================================================

const buttonLabels: Record<
  TransactionsState['status'],
  string
> = {
  loading: 'Caricamento...',
  success: 'Aggiorna movimenti',
  error: 'Riprova',
}

// =====================================================
// 5. DESCRIZIONE DELLE TIPOLOGIE
// =====================================================

function getTransactionLabel(
  type: string,
): string {
  switch (type) {
    case 'DEPOSIT':
      return 'Deposito'

    case 'WITHDRAWAL':
      return 'Prelievo'

    case 'TRANSFER_IN':
      return 'Bonifico ricevuto'

    case 'TRANSFER_OUT':
      return 'Bonifico effettuato'

    default:
      return 'Movimento non riconosciuto'
  }
}

// =====================================================
// 6. DIREZIONE DEL MOVIMENTO
// =====================================================

function isIncomingTransaction(
  type: string,
): boolean {
  return (
    type === 'DEPOSIT' ||
    type === 'TRANSFER_IN'
  )
}

// =====================================================
// 7. FORMATTAZIONE DELLA DATA
// =====================================================

const transactionDateFormatter =
  new Intl.DateTimeFormat('it-IT', {
    dateStyle: 'medium',
    timeStyle: 'short',
    timeZone: 'Europe/Rome',
  })

function formatTransactionDate(
  createdAt: string,
): string {
  return transactionDateFormatter.format(
    new Date(createdAt),
  )
}

// =====================================================
// 8. MOVIMENTO ASSOCIATO AL CONTO
// =====================================================

interface LinkedTransaction {
  transaction: CustomerTransactionResponse
  account: AccountResponse
}

// =====================================================
// 9. PROPRIETÀ DELL'ELENCO DEI MOVIMENTI
// =====================================================

interface TransactionListProps {
  data: CustomerTransactionsResponse
  accountsState: AccountsState
}

// =====================================================
// 10. COMPONENTE DI PRESENTAZIONE DEI MOVIMENTI
// =====================================================

function TransactionList({
  data,
  accountsState,
}: TransactionListProps) {
  const { transactions } = data

  // Nessun movimento presente.

  if (transactions.length === 0) {
    return (
      <p className="summary-description">
        {data.totalElements === 0
          ? 'Non hai ancora effettuato movimenti bancari.'
          : 'Nessun movimento restituito in questa pagina.'}
      </p>
    )
  }

  // I movimenti sono disponibili, ma i conti
  // sono ancora in fase di caricamento.

  if (accountsState.status === 'loading') {
    return (
      <p className="summary-description">
        Caricamento dei conti associati ai movimenti...
      </p>
    )
  }

  // Non possiamo determinare la valuta dei
  // movimenti senza i dati dei conti.

  if (accountsState.status === 'error') {
    return (
      <div className="summary-error">
        <strong>
          Conti associati non disponibili
        </strong>

        <p>
          Aggiorna il pannello dei conti per
          visualizzare correttamente i movimenti.
        </p>
      </div>
    )
  }

  // Creazione dell'indice dei conti per UUID.

  const accountsById = new Map(
    accountsState.data.map((account) => [
      account.id.toLowerCase(),
      account,
    ] as const),
  )

  const linkedTransactions: LinkedTransaction[] = []

  for (const transaction of transactions) {
    const account = accountsById.get(
      transaction.accountId.toLowerCase(),
    )

    // Non inventiamo una valuta quando il
    // conto associato non è disponibile.

    if (account === undefined) {
      return (
        <div className="summary-error">
          <strong>
            Movimenti non visualizzabili
          </strong>

          <p>
            Uno o più movimenti non corrispondono
            ai conti attualmente disponibili.
            Aggiorna i conti e i movimenti.
          </p>
        </div>
      )
    }

    linkedTransactions.push({
      transaction,
      account,
    })
  }

  return (
    <>
      <div className="summary-metrics">
        {linkedTransactions.map(
          ({ transaction, account }) => {
            const incoming =
              isIncomingTransaction(
                transaction.type,
              )

            const signedAmount = incoming
              ? transaction.amount
              : -transaction.amount

            return (
              <article
                key={transaction.transactionId}
                className={
                  `summary-metric dashboard-transaction-card ${
                    incoming
                      ? 'transaction-incoming'
                      : 'transaction-outgoing'
                  }`
                }
              >
                <h3>
                  {getTransactionLabel(
                    transaction.type,
                  )}
                </h3>

                <p>
                  Conto {maskIban(account.iban)}
                </p>

                <strong>
                  {formatBalance(
                    signedAmount,
                    account.currency,
                    'always',
                  )}
                </strong>

                <p>
                  {incoming ? 'Entrata' : 'Uscita'}
                </p>

                <p>
                  <time dateTime={transaction.createdAt}>
                    {formatTransactionDate(
                      transaction.createdAt,
                    )}
                  </time>
                </p>
              </article>
            )
          },
        )}
      </div>

      {data.totalElements > transactions.length && (
        <p className="summary-description">
          Mostrati {transactions.length} movimenti su{' '}
          {data.totalElements}.
        </p>
      )}
    </>
  )
}

// =====================================================
// 11. COMPONENTE PRINCIPALE
// =====================================================

function CustomerTransactionsPanel({
  accountsState,
}: CustomerTransactionsPanelProps) {
  const [state, setState] =
    useState<TransactionsState>({
      status: 'loading',
    })

  const [requestId, setRequestId] =
    useState(0)

  // ===================================================
  // 12. AGGIORNAMENTO MANUALE
  // ===================================================

  function loadTransactions(): void {
    setState({
      status: 'loading',
    })

    setRequestId((previous) => previous + 1)
  }

  // ===================================================
  // 13. CARICAMENTO AUTOMATICO
  // ===================================================

  useEffect(() => {
    const controller = new AbortController()

    async function fetchTransactions(): Promise<void> {
      try {
        const result =
          await getCustomerTransactions(
            0,
            PREVIEW_SIZE,
            controller.signal,
          )

        if (controller.signal.aborted) {
          return
        }

        setState({
          status: 'success',
          data: result,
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
            'Impossibile recuperare i movimenti bancari.',
          httpStatus: null,
        })
      }
    }

    void fetchTransactions()

    return () => {
      controller.abort()
    }
  }, [requestId])

  // ===================================================
  // 14. INTERFACCIA GRAFICA
  // ===================================================

  return (
    <section
      className="summary-panel dashboard-transactions-panel"
      aria-labelledby="transactions-preview-title"
      aria-busy={state.status === 'loading'}
    >
      <h2 id="transactions-preview-title">
        Movimenti recenti
      </h2>

      <div
        className="summary-feedback"
        aria-live="polite"
      >
        {state.status === 'loading' && (
          <p className="summary-description">
            Caricamento dei movimenti bancari...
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
          <TransactionList
            data={state.data}
            accountsState={accountsState}
          />
        )}
      </div>

      <button
        type="button"
        className="summary-button"
        onClick={loadTransactions}
        disabled={state.status === 'loading'}
      >
        {buttonLabels[state.status]}
      </button>
    </section>
  )
}

export default CustomerTransactionsPanel
