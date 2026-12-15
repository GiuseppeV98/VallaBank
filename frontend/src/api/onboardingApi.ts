import { ApiError } from './ApiError'

import {
  apiPostOnboarding,
} from './httpClient'

// =====================================================
// 1. DATI DELLA REGISTRAZIONE
// =====================================================

export interface RegisterCustomerRequest {
  firstName: string
  lastName: string
  email: string
  password: string
}

// =====================================================
// 2. REGISTRAZIONE DEL CLIENTE
// =====================================================

export async function registerCustomer(
  request: RegisterCustomerRequest,
  signal?: AbortSignal,
): Promise<void> {
  const response = await apiPostOnboarding(
    '/api/onboarding/register',
    {
      firstName: request.firstName,
      lastName: request.lastName,
      email: request.email,
      password: request.password,
    },
    signal,
  )

  if (response.status !== 202) {
    throw new ApiError(
      'INVALID_RESPONSE',
      'Risposta di registrazione inattesa.',
      response.status,
    )
  }
}

// =====================================================
// 3. ATTIVAZIONE DEL CLIENTE
// =====================================================

export async function activateCustomer(
  token: string,
  signal?: AbortSignal,
): Promise<void> {
  const response = await apiPostOnboarding(
    '/api/onboarding/activate',
    { token },
    signal,
  )

  if (response.status !== 204) {
    throw new ApiError(
      'INVALID_RESPONSE',
      'Risposta di attivazione inattesa.',
      response.status,
    )
  }
}