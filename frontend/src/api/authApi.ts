import { ApiError } from './ApiError'

import {
  apiGetJson,
  apiPostForm,
} from './httpClient'

import type {
  CsrfResponse,
  LoginRequest,
} from '../types/auth'

import type {
  CustomerProfileResponse,
} from '../types/customer'

// =====================================================
// 1. VALIDAZIONE DEI DATI
// =====================================================

function isRecord(
  value: unknown,
): value is Record<string, unknown> {
  return (
    typeof value === 'object' &&
    value !== null &&
    !Array.isArray(value)
  )
}

function isNonEmptyString(
  value: unknown,
): value is string {
  return (
    typeof value === 'string' &&
    value.trim().length > 0
  )
}

function isUuid(
  value: unknown,
): value is string {
  return (
    typeof value === 'string' &&
    /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
      .test(value)
  )
}

// =====================================================
// 2. VALIDAZIONE DELLA RISPOSTA CSRF
// =====================================================

export function parseCsrfResponse(
  data: unknown,
): CsrfResponse {
  if (!isRecord(data)) {
    throw new ApiError(
      'INVALID_RESPONSE',
      'La risposta CSRF non è valida.',
    )
  }

  const headerName = data.headerName
  const parameterName = data.parameterName
  const token = data.token

  if (
    !isNonEmptyString(headerName) ||
    headerName.toLowerCase() !== 'x-csrf-token' ||
    !isNonEmptyString(parameterName) ||
    parameterName !== '_csrf' ||
    !isNonEmptyString(token) ||
    !/^[\x21-\x7E]+$/.test(token)
  ) {
    throw new ApiError(
      'INVALID_RESPONSE',
      'Le informazioni CSRF ricevute non sono valide.',
    )
  }

  return {
    headerName,
    parameterName,
    token,
  }
}

// =====================================================
// 3. VALIDAZIONE DEL PROFILO CLIENTE
// =====================================================

export function parseCustomerProfile(
  data: unknown,
): CustomerProfileResponse {
  if (!isRecord(data)) {
    throw new ApiError(
      'INVALID_RESPONSE',
      'Il profilo del cliente non è valido.',
    )
  }

  const id = data.id
  const firstName = data.firstName
  const lastName = data.lastName
  const email = data.email

  if (
    !isUuid(id) ||
    !isNonEmptyString(firstName) ||
    !isNonEmptyString(lastName) ||
    !isNonEmptyString(email)
  ) {
    throw new ApiError(
      'INVALID_RESPONSE',
      'Il profilo del cliente contiene dati non validi.',
    )
  }

  return {
    id,
    firstName,
    lastName,
    email,
  }
}

// =====================================================
// 4. CONTROLLO DELLA RISPOSTA HTTP 204
// =====================================================

function expectNoContent(
  response: Response,
): void {
  if (response.status !== 204) {
    throw new ApiError(
      'INVALID_RESPONSE',
      'Il server ha restituito una risposta inattesa.',
      response.status,
    )
  }
}

// =====================================================
// 5. RECUPERO DEL TOKEN CSRF
// =====================================================

export async function getCsrfToken(
  signal?: AbortSignal,
): Promise<CsrfResponse> {
  const data = await apiGetJson(
    '/api/auth/csrf',
    signal,
  )

  return parseCsrfResponse(data)
}

// =====================================================
// 6. AUTENTICAZIONE DEL CLIENTE
// =====================================================

export async function login(
  credentials: LoginRequest,
  signal?: AbortSignal,
): Promise<void> {
  const csrf = await getCsrfToken(signal)

  const form = new URLSearchParams()

  form.set('email', credentials.email)
  form.set('password', credentials.password)

  const response = await apiPostForm(
    '/api/auth/login',
    form,
    csrf,
    signal,
  )

  expectNoContent(response)
}

// =====================================================
// 7. RECUPERO DEL CLIENTE AUTENTICATO
// =====================================================

export async function getCurrentCustomer(
  signal?: AbortSignal,
): Promise<CustomerProfileResponse> {
  const data = await apiGetJson(
    '/api/me',
    signal,
  )

  return parseCustomerProfile(data)
}

// =====================================================
// 8. CHIUSURA DELLA SESSIONE
// =====================================================

export async function logout(
  signal?: AbortSignal,
): Promise<void> {
  const csrf = await getCsrfToken(signal)

  const form = new URLSearchParams()

  const response = await apiPostForm(
    '/api/auth/logout',
    form,
    csrf,
    signal,
  )

  expectNoContent(response)
}