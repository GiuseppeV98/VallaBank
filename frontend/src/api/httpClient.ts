import { ApiError, getHttpErrorMessage } from './ApiError'

import {
  captureSessionUnauthorized,
} from '../auth/sessionEvents'

// =====================================================
// 1. TIPO PER L'HEADER CSRF
// =====================================================

interface CsrfHeader {
  headerName: string
  token: string
}

// =====================================================
// 2. VALIDAZIONE DEL PERCORSO API
// =====================================================

function validateApiPath(path: string): URL {
  let url: URL

  try {
    url = new URL(path, window.location.origin)
  } catch {
    throw new ApiError(
      'INVALID_PATH',
      'Percorso API non valido.',
    )
  }

  if (
    url.origin !== window.location.origin ||
    !url.pathname.startsWith('/api/')
  ) {
    throw new ApiError(
      'INVALID_PATH',
      'Percorso API non valido.',
    )
  }

  return url
}

// =====================================================
// 3. RICONOSCIMENTO DELLE RICHIESTE ANNULLATE
// =====================================================

function isAbortError(
  error: unknown,
  signal?: AbortSignal,
): boolean {
  return (
    signal?.aborted === true ||
    (
      error instanceof DOMException &&
      error.name === 'AbortError'
    )
  )
}

// =====================================================
// 4. IDENTIFICAZIONE DELLE RICHIESTE BANCARIE
// =====================================================

function isProtectedBankingPath(
  pathname: string,
): boolean {
  return (
    pathname !== '/api/me' &&
    !pathname.startsWith('/api/auth/') &&
    !pathname.startsWith('/api/onboarding/')
  )
}

// =====================================================
// 5. METODO HTTP CENTRALIZZATO
// =====================================================

async function apiRequest(
  path: string,
  options: RequestInit,
  signal?: AbortSignal,
): Promise<Response> {
  const url = validateApiPath(path)

  const notifyUnauthorized =
    isProtectedBankingPath(url.pathname)
      ? captureSessionUnauthorized()
      : null

  let response: Response

  try {
    response = await fetch(url.pathname + url.search, {
      ...options,

      credentials: 'same-origin',

      cache: 'no-store',

      redirect: 'error',

      signal,
    })
  } catch (error) {
    if (isAbortError(error, signal)) {
      throw error
    }

    throw new ApiError(
      'NETWORK',
      'Impossibile completare la richiesta al server.',
    )
  }

  if (!response.ok) {
    // Notifica una possibile sessione scaduta
    // soltanto per le richieste bancarie protette.

    if (
      response.status === 401 &&
      signal?.aborted !== true
    ) {
      notifyUnauthorized?.()
    }

    throw new ApiError(
      'HTTP',
      getHttpErrorMessage(response.status),
      response.status,
    )
  }

  return response
}

// =====================================================
// 6. RICHIESTE HTTP GET
// =====================================================

export async function apiGet(
  path: string,
  signal?: AbortSignal,
): Promise<Response> {
  return apiRequest(
    path,
    {
      method: 'GET',

      headers: {
        Accept: 'application/json',
      },
    },
    signal,
  )
}

// =====================================================
// 7. RICHIESTE HTTP GET CON RISPOSTA JSON
// =====================================================

export async function apiGetJson(
  path: string,
  signal?: AbortSignal,
): Promise<unknown> {
  const response = await apiGet(path, signal)

  const contentType =
    response.headers
      .get('content-type')
      ?.split(';')[0]
      ?.trim()
      .toLowerCase() ?? ''

  const isJson =
    contentType === 'application/json' ||
    contentType.endsWith('+json')

  if (!isJson) {
    throw new ApiError(
      'INVALID_RESPONSE',
      'Il server non ha restituito una risposta JSON.',
      response.status,
    )
  }

  try {
    const data: unknown = await response.json()

    return data
  } catch (error) {
    if (isAbortError(error, signal)) {
      throw error
    }

    throw new ApiError(
      'INVALID_RESPONSE',
      'Impossibile leggere la risposta del server.',
      response.status,
    )
  }
}

// =====================================================
// 8. COSTRUZIONE DEGLI HEADER PER LE RICHIESTE POST
// =====================================================

function createFormHeaders(
  csrf: CsrfHeader,
): Headers {
  if (
    csrf.headerName.toLowerCase() !== 'x-csrf-token' ||
    csrf.token.trim().length === 0
  ) {
    throw new ApiError(
      'INVALID_RESPONSE',
      'Informazioni CSRF non valide.',
    )
  }

  const headers = new Headers({
    Accept: 'application/json',

    'Content-Type':
      'application/x-www-form-urlencoded;charset=UTF-8',
  })

  try {
    headers.set(
      csrf.headerName,
      csrf.token,
    )
  } catch {
    throw new ApiError(
      'INVALID_RESPONSE',
      'Informazioni CSRF non valide.',
    )
  }

  return headers
}

// =====================================================
// 9. RICHIESTE HTTP POST FORM-URLENCODED
// =====================================================

export async function apiPostForm(
  path: string,
  form: URLSearchParams,
  csrf: CsrfHeader,
  signal?: AbortSignal,
): Promise<Response> {
  const headers = createFormHeaders(csrf)

  return apiRequest(
    path,
    {
      method: 'POST',

      headers,

      body: form,
    },
    signal,
  )
}

// =====================================================
// 10. RICHIESTE JSON PER L'ONBOARDING
// =====================================================

export async function apiPostOnboarding(
  path: '/api/onboarding/register' | '/api/onboarding/activate',
  data: Record<string, string>,
  signal?: AbortSignal,
): Promise<Response> {
  if (
    path !== '/api/onboarding/register' &&
    path !== '/api/onboarding/activate'
  ) {
    throw new ApiError(
      'INVALID_PATH',
      'Percorso di onboarding non valido.',
    )
  }

  return apiRequest(
    path,
    {
      method: 'POST',

      headers: {
        Accept: 'application/json',
        'Content-Type': 'application/json',
      },

      body: JSON.stringify(data),
    },
    signal,
  )
}