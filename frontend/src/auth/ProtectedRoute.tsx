import {
  Navigate,
  Outlet,
  useLocation,
} from 'react-router'

import { useAuth } from './AuthContext'

// =====================================================
// 1. COMPONENTE DI PROTEZIONE DELLE ROTTE
// =====================================================

function ProtectedRoute() {
  const {
    state,
    refreshSession,
  } = useAuth()

  const location = useLocation()

  // ===================================================
  // 2. CLIENTE AUTENTICATO
  // ===================================================

  if (state.status === 'authenticated') {
    return <Outlet />
  }

  // ===================================================
  // 3. CLIENTE NON AUTENTICATO
  // ===================================================

  if (state.status === 'anonymous') {
    return (
      <Navigate
        to="/login"
        replace
        state={{
          returnTo: location.pathname,
        }}
      />
    )
  }

  // ===================================================
  // 4. VERIFICA IN CORSO
  // ===================================================

  if (state.status === 'checking') {
    return (
      <main className="login-page">
        <section
          className="login-card"
          aria-labelledby="session-check-title"
        >
          <header className="login-header">
            <div className="login-brand">
              VallaBank
            </div>

            <p className="login-subtitle">
              Digital Banking
            </p>
          </header>

          <div className="login-introduction">
            <h1 id="session-check-title">
              Verifica della sessione
            </h1>

            <output className="login-security">
              Verifica in corso...
            </output>
          </div>
        </section>
      </main>
    )
  }

  // ===================================================
  // 5. RIPETIZIONE DELLA VERIFICA
  // ===================================================

  function handleRetry(): void {
    void refreshSession().catch(() => {
      // Una verifica annullata non deve modificare
      // lo stato dell'applicazione.
    })
  }

  // ===================================================
  // 6. ERRORE DI COMUNICAZIONE CON IL BACKEND
  // ===================================================

  return (
    <main className="login-page">
      <section
        className="login-card"
        aria-labelledby="session-error-title"
      >
        <header className="login-header">
          <div className="login-brand">
            VallaBank
          </div>

          <p className="login-subtitle">
            Digital Banking
          </p>
        </header>

        <div className="login-introduction">
          <h1 id="session-error-title">
            Sessione non verificabile
          </h1>

          <p>
            Non è stato possibile verificare
            la tua sessione.
          </p>
        </div>

        <div
          className="login-error"
          role="alert"
        >
          {state.message}
        </div>

        <div className="registration-navigation">
          <button
            className="login-button"
            type="button"
            onClick={handleRetry}
          >
            Riprova
          </button>
        </div>

        <footer className="login-footer">
          VallaBank è una piattaforma bancaria
          dimostrativa.
        </footer>
      </section>
    </main>
  )
}

export default ProtectedRoute