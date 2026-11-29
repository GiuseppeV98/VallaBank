import { ApiError } from './ApiError'
import { apiGetJson } from './httpClient'

import type {
  CurrencyBalanceResponse,
  CustomerSummaryResponse,
} from '../types/customer'

function isRecord(
  value: unknown,
): value is Record<string, unknown> {
  return (
    typeof value === 'object' &&
    value !== null &&
    !Array.isArray(value)
  )
}

function isNonNegativeInteger(
  value: unknown,
): value is number {
  return (
    typeof value === 'number' &&
    Number.isSafeInteger(value) &&
    value >= 0
  )
}

function isCurrencyBalance(
  value: unknown,
): value is CurrencyBalanceResponse {
  if (!isRecord(value)) {
    return false
  }

  return (
    typeof value.currency === 'string' &&
    value.currency.trim().length > 0 &&
    isNonNegativeInteger(value.accounts) &&
    typeof value.totalBalance === 'number' &&
    Number.isFinite(value.totalBalance)
  )
}

export function parseCustomerSummary(
  data: unknown,
): CustomerSummaryResponse {
  if (!isRecord(data)) {
    throw new ApiError(
      'INVALID_RESPONSE',
      'Il riepilogo del cliente non è valido.',
    )
  }

  const accountsCount = data.accountsCount
  const activeAccounts = data.activeAccounts
  const balancesByCurrency = data.balancesByCurrency

  if (
    !isNonNegativeInteger(accountsCount) ||
    !isNonNegativeInteger(activeAccounts) ||
    activeAccounts > accountsCount ||
    !Array.isArray(balancesByCurrency) ||
    !balancesByCurrency.every(isCurrencyBalance)
  ) {
    throw new ApiError(
      'INVALID_RESPONSE',
      'Il riepilogo del cliente contiene dati non validi.',
    )
  }

  return {
    accountsCount,
    activeAccounts,
    balancesByCurrency,
  }
}

export async function getCustomerSummary(
  signal?: AbortSignal,
): Promise<CustomerSummaryResponse> {
  const data = await apiGetJson(
    '/api/me/summary',
    signal,
  )

  return parseCustomerSummary(data)
}
