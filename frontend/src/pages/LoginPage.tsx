import {
  useEffect,
  useRef,
  useState,
} from 'react'

import type { SubmitEvent } from 'react'

import {
  Link,
  useLocation,
  useNavigate,
} from 'react-router'

import { ApiError } from '../api/ApiError'

import { login } from '../api/authApi'

import { useAuth } from '../auth/AuthContext'

import './LoginPage.css'

// =====================================================
// 1. GESTIONE DEI MESSAGGI DI ERRORE
// =====================================================

function getLoginErrorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.kind === 'HTTP') {
      switch (error.status) {
        case 401:
          return 'Email o password non validi.'

        case 403:
          return 'La richiesta di accesso non è valida. Riprova.'

        case 429:
          return 'Troppi tentativi di accesso. Riprova più tardi.'
      }
    }

    return error.message
  }

  return 'Si è verificato un errore imprevisto.'
}

// =====================================================
// 2. VALIDAZIONE DELLA DESTINAZIONE DOPO IL LOGIN
// =====================================================

function getReturnPath(value: unknown): string {
  if (
    typeof value !== 'object' ||
    value === null ||
    !('returnTo' in value)
  ) {
    return '/'
  }

  switch (value.returnTo) {
    case '/':
    case '/accounts':
    case '/transactions':
    case '/transfers':
    case '/profile':
      return value.returnTo

    default:
      return '/'
  }
}

// =====================================================
// 3. COMPONENTE LOGIN
// =====================================================

function LoginPage() {
  const navigate = useNavigate()

  const location = useLocation()

  const returnPath =
    getReturnPath(location.state)

  const {
    state,
    refreshSession,
  } = useAuth()

  const [isSubmitting, setIsSubmitting] =
    useState(false)

  const [errorMessage, setErrorMessage] =
    useState<string | null>(null)

  const passwordInputRef =
    useRef<HTMLInputElement>(null)

  const activeRequest =
    useRef<AbortController | null>(null)

  const showForm =
    state.status === 'anonymous' ||
    isSubmitting

  // ===================================================
  // 4. CLEANUP DELLE RICHIESTE
  // ===================================================

  useEffect(() => {
    return () => {
      activeRequest.current?.abort()
      activeRequest.current = null
    }
  }, [])

  // ===================================================
  // 5. NUOVA VERIFICA DELLA SESSIONE
  // ===================================================

  function handleRetry(): void {
    setErrorMessage(null)

    void refreshSession().catch(() => {
      // La verifica può essere annullata.
    })
  }

  // ===================================================
  // 6. INVIO DEL FORM
  // ===================================================

  async function handleSubmit(
    event: SubmitEvent<HTMLFormElement>,
  ): Promise<void> {
    event.preventDefault()

    if (activeRequest.current !== null) {
      return
    }

    setErrorMessage(null)

    const formData = new FormData(
      event.currentTarget,
    )

    const email = formData.get('email')
    const password = formData.get('password')

    if (
      typeof email !== 'string' ||
      typeof password !== 'string' ||
      email.length === 0 ||
      password.length === 0
    ) {
      setErrorMessage(
        'Inserisci email e password.',
      )

      return
    }

    const controller = new AbortController()

    activeRequest.current = controller

    setIsSubmitting(true)

    if (passwordInputRef.current) {
      passwordInputRef.current.value = ''
    }

    let loginCompleted = false

    try {
      // 1. Autenticazione presso Spring Security.

      await login(
        {
          email,
          password,
        },
        controller.signal,
      )

      loginCompleted = true

      // 2. Aggiornamento dello stato condiviso.

      const result = await refreshSession()

      if (controller.signal.aborted) {
        return
      }

      // 3. Accesso alla pagina richiesta.

      if (result.status === 'authenticated') {
        void navigate(returnPath, {
          replace: true,
        })

        return
      }

      setErrorMessage(
        'Non è stato possibile confermare la sessione.',
      )
    } catch (error) {
      if (controller.signal.aborted) {
        return
      }

      if (loginCompleted) {
        setErrorMessage(
          'Accesso ricevuto dal server, ma non è stato ' +
          'possibile verificare il profilo. Riprova.',
        )
      } else {
        setErrorMessage(
          getLoginErrorMessage(error),
        )
      }
    } finally {
      if (activeRequest.current === controller) {
        activeRequest.current = null

        setIsSubmitting(false)
      }
    }
  }

  // ===================================================
  // 7. INTERFACCIA GRAFICA
  // ===================================================

  return (
    <main className="login-page">
      <section
        className="login-card"
        aria-labelledby="login-title"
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
          <h1 id="login-title">
            Accedi al tuo conto
          </h1>

          <p>
            Accedi alla tua area personale
            di VallaBank.
          </p>
        </div>

        {/* =========================================
            VERIFICA INIZIALE DELLA SESSIONE
            ========================================= */}

        {state.status === 'checking' &&
          !isSubmitting && (
            <output className="login-security">
              Verifica della sessione in corso...
            </output>
          )}

        {/* =========================================
            CLIENTE GIÀ AUTENTICATO
            ========================================= */}

        {state.status === 'authenticated' &&
          !isSubmitting && (
            <>
              <output className="registration-success">
                Bentornato, {state.customer.firstName}!
                La tua sessione è già attiva.
              </output>

              <div className="registration-navigation">
                <Link
                  className="primary-link"
                  to={returnPath}
                  replace
                >
                  Vai all&apos;area personale
                </Link>
              </div>
            </>
          )}

        {/* =========================================
            ERRORE DI VERIFICA DELLA SESSIONE
            ========================================= */}

        {state.status === 'error' &&
          !isSubmitting && (
            <>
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
            </>
          )}

        {/* =========================================
            FORM DI AUTENTICAZIONE
            ========================================= */}

        {showForm && (
          <>
            <form
              className="login-form"
              method="post"
              onSubmit={handleSubmit}
              aria-busy={isSubmitting}
            >
              {errorMessage !== null && (
                <div
                  className="login-error"
                  role="alert"
                >
                  {errorMessage}
                </div>
              )}

              <fieldset
                className="login-fields"
                disabled={isSubmitting}
              >
                <div className="login-field">
                  <label htmlFor="login-email">
                    Indirizzo email
                  </label>

                  <input
                    id="login-email"
                    name="email"
                    type="email"
                    autoComplete="username"
                    placeholder="nome@esempio.it"
                    required
                  />
                </div>

                <div className="login-field">
                  <label htmlFor="login-password">
                    Password
                  </label>

                  <input
                    ref={passwordInputRef}
                    id="login-password"
                    name="password"
                    type="password"
                    autoComplete="current-password"
                    placeholder="Inserisci la password"
                    required
                  />
                </div>

                <button
                  className="login-button"
                  type="submit"
                  disabled={isSubmitting}
                >
                  {isSubmitting
                    ? 'Accesso in corso...'
                    : 'Accedi'}
                </button>
              </fieldset>
            </form>

            <div className="registration-navigation">
              <p>
                Non hai ancora un account?
              </p>

              <Link
                className="registration-link"
                to="/register"
              >
                Registrati
              </Link>
            </div>
          </>
        )}

        <p className="login-security">
          Accesso tramite sessione protetta
        </p>

        <footer className="login-footer">
          VallaBank è una piattaforma bancaria
          dimostrativa.
        </footer>
      </section>
    </main>
  )
}

export default LoginPage