
import type {
  AccountsState,
} from '../hooks/useCustomerAccounts'

import { formatBalance } from '../utils/formatMoney'
import { maskIban } from '../utils/formatIban'

// =====================================================
// 1. PROPRIETÀ DEL COMPONENTE
// =====================================================

interface CustomerAccountsPanelProps {
  state: AccountsState
  onReload: () => void
}

// =====================================================
// 2. ETICHETTE DEI PULSANTI
// =====================================================

const buttonLabels: Record<
  AccountsState['status'],
  string
> = {
  loading: 'Caricamento...',
  success: 'Aggiorna conti',
  error: 'Riprova',
}

// =====================================================
// 3. FORMATTAZIONE DEL TIPO DI CONTO
// =====================================================

function getAccountTypeLabel(
  accountType: string,
): string {
  if (accountType === 'CHECKING') {
    return 'Conto corrente'
  }

  return `Tipo di conto: ${accountType}`
}

// =====================================================
// 4. FORMATTAZIONE DELLO STATO
// =====================================================

function getAccountStatusLabel(
  status: string,
): string {
  switch (status) {
    case 'ACTIVE':
      return 'Attivo'

    case 'BLOCKED':
      return 'Bloccato'

    case 'CLOSED':
      return 'Chiuso'

    default:
      return 'Stato non riconosciuto'
  }
}

// =====================================================
// 5. COMPONENTE DI PRESENTAZIONE
// =====================================================

function CustomerAccountsPanel({
  state,
  onReload,
}: CustomerAccountsPanelProps) {
  return (
    <section
      className="summary-panel dashboard-accounts-panel"
      aria-labelledby="accounts-preview-title"
      aria-busy={state.status === 'loading'}
    >
      <h2 id="accounts-preview-title">
        I tuoi conti
      </h2>

      <div
        className="summary-feedback"
        aria-live="polite"
      >
        {state.status === 'loading' && (
          <p className="summary-description">
            Caricamento dei conti bancari...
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
            {state.data.length === 0 && (
              <p className="summary-description">
                Non hai ancora conti bancari.
              </p>
            )}

            {state.data.length > 0 && (
              <div className="summary-metrics">
                {state.data.slice(0, 3).map(
                  (account) => (
                    <article
                      key={account.id}
                      className="summary-metric dashboard-account-card"
                    >
                      <h3>
                        {getAccountTypeLabel(
                          account.accountType,
                        )}
                      </h3>

                      <p>
                        IBAN {maskIban(account.iban)}
                      </p>

                      <strong>
                        {formatBalance(
                          account.balance,
                          account.currency,
                        )}
                      </strong>

                      <p>
                        Valuta: {account.currency}
                      </p>

                      <p
                        className={
                          `account-status account-status-${account.status.toLowerCase()}`
                        }
                      >
                        {getAccountStatusLabel(
                          account.status,
                        )}
                      </p>
                    </article>
                  ),
                )}
              </div>
            )}

            {state.data.length > 3 && (
              <p className="summary-description">
                Anteprima di 3 conti su{' '}
                {state.data.length}.
              </p>
            )}
          </>
        )}
      </div>

      <button
        type="button"
        className="summary-button"
        onClick={onReload}
        disabled={state.status === 'loading'}
      >
        {buttonLabels[state.status]}
      </button>
    </section>
  )
}

export default CustomerAccountsPanel
