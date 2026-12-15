import {
  useEffect,
  useRef,
  useState,
} from 'react'

import type { SubmitEvent } from 'react'

import { Link } from 'react-router'

import { ApiError } from '../api/ApiError'

import {
  registerCustomer,
  activateCustomer,
} from '../api/onboardingApi'

import type {
  RegisterCustomerRequest,
} from '../api/onboardingApi'

import './LoginPage.css'

// =====================================================
// 1. FASI DELL'ONBOARDING
// =====================================================

type RegistrationStage =
  | 'register'
  | 'activate'
  | 'completed'

// =====================================================
// 2. CONTENUTI DELLE SCHERMATE
// =====================================================

const STAGE_CONTENT = {
  register: {
    title: 'Crea il tuo account',

    description:
      'Inserisci i tuoi dati per registrarti su VallaBank.',

    buttonLabel: 'Registrati',
  },

  activate: {
    title: 'Attiva il tuo account',

    description:
      'Se la registrazione è stata accettata, ' +
      'riceverai un codice di attivazione via email.',

    buttonLabel: 'Attiva account',
  },

  completed: {
    title: 'Account attivato',

    description:
      'Ora puoi accedere alla tua area personale.',

    buttonLabel: '',
  },
} satisfies Record<
  RegistrationStage,
  {
    title: string
    description: string
    buttonLabel: string
  }
>

// =====================================================
// 3. GESTIONE DEGLI ERRORI
// =====================================================

function getRegistrationError(
  error: unknown,
  stage: RegistrationStage,
): string {
  if (error instanceof ApiError) {
    if (error.kind === 'HTTP') {
      switch (error.status) {
        case 400:
          return stage === 'activate'
            ? 'Codice di attivazione non valido o scaduto.'
            : 'Controlla i dati inseriti.'

        case 409:
          return 'Non è stato possibile completare la richiesta.'

        case 429:
          return 'Troppe richieste. Riprova più tardi.'
      }
    }

    return error.message
  }

  return 'Si è verificato un errore imprevisto.'
}

// =====================================================
// 4. LETTURA DEI CAMPI DEL FORM
// =====================================================

function readField(
  data: FormData,
  name: string,
): string {
  const value = data.get(name)

  return typeof value === 'string'
    ? value
    : ''
}

// =====================================================
// 5. PULIZIA DEI CAMPI SENSIBILI
// =====================================================

function clearField(
  form: HTMLFormElement,
  name: string,
): void {
  const input = form.elements.namedItem(name)

  if (input instanceof HTMLInputElement) {
    input.value = ''
  }
}

// =====================================================
// 6. COSTRUZIONE DELLA RICHIESTA
// =====================================================

function readRegistrationRequest(
  data: FormData,
): RegisterCustomerRequest {
  return {
    firstName: readField(data, 'firstName').trim(),

    lastName: readField(data, 'lastName').trim(),

    email: readField(data, 'email').trim(),

    password: readField(data, 'password'),
  }
}

// =====================================================
// 7. VALIDAZIONE DELLA REGISTRAZIONE
// =====================================================

function validateRegistration(
  request: RegisterCustomerRequest,
  confirmPassword: string,
): string | null {
  if (
    !request.firstName ||
    !request.lastName ||
    !request.email ||
    !request.password
  ) {
    return 'Compila tutti i campi obbligatori.'
  }

  if (request.password.length < 12) {
    return 'La password deve contenere almeno 12 caratteri.'
  }

  const passwordBytes =
    new TextEncoder().encode(request.password).length

  if (passwordBytes > 72) {
    return 'La password supera la lunghezza consentita.'
  }

  if (request.password !== confirmPassword) {
    return 'Le password inserite non coincidono.'
  }

  return null
}

// =====================================================
// 8. COMPONENTE REGISTRAZIONE
// =====================================================

function RegisterPage() {
  const [stage, setStage] =
    useState<RegistrationStage>('register')

  const [isSubmitting, setIsSubmitting] =
    useState(false)

  const [errorMessage, setErrorMessage] =
    useState<string | null>(null)

  const activeRequest =
    useRef<AbortController | null>(null)

  const content = STAGE_CONTENT[stage]

  const buttonLabel = isSubmitting
    ? 'Operazione in corso...'
    : content.buttonLabel

  const loginLinkLabel = stage === 'completed'
    ? 'Accedi a VallaBank'
    : 'Torna alla pagina di accesso'

  // ===================================================
  // 9. CLEANUP
  // ===================================================

  useEffect(() => {
    return () => {
      activeRequest.current?.abort()
      activeRequest.current = null
    }
  }, [])

  // ===================================================
  // 10. CAMBIO DELLA FASE
  // ===================================================

  function changeStage(
    nextStage: RegistrationStage,
  ): void {
    if (activeRequest.current !== null) {
      return
    }

    setErrorMessage(null)
    setStage(nextStage)
  }

  // ===================================================
  // 11. ESECUZIONE DELLA REGISTRAZIONE
  // ===================================================

  async function submitRegistration(
    form: HTMLFormElement,
    data: FormData,
    signal: AbortSignal,
  ): Promise<void> {
    const request = readRegistrationRequest(data)

    const confirmPassword =
      readField(data, 'confirmPassword')

    const validationError = validateRegistration(
      request,
      confirmPassword,
    )

    if (validationError !== null) {
      setErrorMessage(validationError)
      return
    }

    clearField(form, 'password')
    clearField(form, 'confirmPassword')

    await registerCustomer(
      request,
      signal,
    )

    if (!signal.aborted) {
      setStage('activate')
    }
  }

  // ===================================================
  // 12. ESECUZIONE DELL'ATTIVAZIONE
  // ===================================================

  async function submitActivation(
    form: HTMLFormElement,
    data: FormData,
    signal: AbortSignal,
  ): Promise<void> {
    const token =
      readField(data, 'token').trim()

    if (!token) {
      setErrorMessage(
        'Inserisci il codice di attivazione.',
      )

      return
    }

    clearField(form, 'token')

    await activateCustomer(
      token,
      signal,
    )

    if (!signal.aborted) {
      setStage('completed')
    }
  }

  // ===================================================
  // 13. GESTIONE DELL'INVIO DEL FORM
  // ===================================================

  async function handleSubmit(
    event: SubmitEvent<HTMLFormElement>,
  ): Promise<void> {
    event.preventDefault()

    if (
      activeRequest.current !== null ||
      stage === 'completed'
    ) {
      return
    }

    setErrorMessage(null)

    const form = event.currentTarget
    const data = new FormData(form)

    const controller = new AbortController()

    const currentStage = stage

    activeRequest.current = controller
    setIsSubmitting(true)

    try {
      if (currentStage === 'register') {
        await submitRegistration(
          form,
          data,
          controller.signal,
        )
      } else {
        await submitActivation(
          form,
          data,
          controller.signal,
        )
      }
    } catch (error) {
      if (!controller.signal.aborted) {
        setErrorMessage(
          getRegistrationError(
            error,
            currentStage,
          ),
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
  // 14. INTERFACCIA GRAFICA
  // ===================================================

  return (
    <main className="login-page">
      <section
        className="login-card"
        aria-labelledby="registration-title"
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
          <h1 id="registration-title">
            {content.title}
          </h1>

          <p>
            {content.description}
          </p>
        </div>

        {stage !== 'completed' && (
          <form
            key={stage}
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
              {stage === 'register' && (
                <>
                  <div className="login-field">
                    <label htmlFor="register-first-name">
                      Nome
                    </label>

                    <input
                      id="register-first-name"
                      name="firstName"
                      type="text"
                      autoComplete="given-name"
                      required
                    />
                  </div>

                  <div className="login-field">
                    <label htmlFor="register-last-name">
                      Cognome
                    </label>

                    <input
                      id="register-last-name"
                      name="lastName"
                      type="text"
                      autoComplete="family-name"
                      required
                    />
                  </div>

                  <div className="login-field">
                    <label htmlFor="register-email">
                      Indirizzo email
                    </label>

                    <input
                      id="register-email"
                      name="email"
                      type="email"
                      autoComplete="username"
                      required
                    />
                  </div>

                  <div className="login-field">
                    <label htmlFor="register-password">
                      Password
                    </label>

                    <input
                      id="register-password"
                      name="password"
                      type="password"
                      autoComplete="new-password"
                      minLength={12}
                      required
                    />

                    <p className="registration-hint">
                      Almeno 12 caratteri.
                    </p>
                  </div>

                  <div className="login-field">
                    <label htmlFor="register-confirm-password">
                      Conferma password
                    </label>

                    <input
                      id="register-confirm-password"
                      name="confirmPassword"
                      type="password"
                      autoComplete="new-password"
                      minLength={12}
                      required
                    />
                  </div>
                </>
              )}

              {stage === 'activate' && (
                <div className="login-field">
                  <label htmlFor="activation-token">
                    Codice di attivazione
                  </label>

                  <input
                    id="activation-token"
                    name="token"
                    type="password"
                    autoComplete="off"
                    required
                  />
                </div>
              )}

              <button
                className="login-button"
                type="submit"
                disabled={isSubmitting}
              >
                {buttonLabel}
              </button>
            </fieldset>
          </form>
        )}

        {stage === 'completed' && (
          <output className="registration-success">
            Attivazione completata con successo.
          </output>
        )}

        <div className="registration-navigation">
          {stage === 'register' && (
            <button
              type="button"
              className="registration-text-button"
              disabled={isSubmitting}
              onClick={() => changeStage('activate')}
            >
              Hai già un codice di attivazione?
            </button>
          )}

          {stage === 'activate' && (
            <button
              type="button"
              className="registration-text-button"
              disabled={isSubmitting}
              onClick={() => changeStage('register')}
            >
              Torna alla registrazione
            </button>
          )}

          <Link
            className="registration-link"
            to="/login"
          >
            {loginLinkLabel}
          </Link>
        </div>

        <footer className="login-footer">
          VallaBank è una piattaforma bancaria
          dimostrativa.
        </footer>
      </section>
    </main>
  )
}

export default RegisterPage