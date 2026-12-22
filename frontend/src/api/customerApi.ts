
import { ApiError } from './ApiError'
import { apiGetJson } from './httpClient'

import type {
  CurrencyBalanceResponse,
  CustomerSummaryResponse,
  CustomerTransactionResponse,
  CustomerTransactionsResponse,
} from '../types/customer'

import type {
  AccountResponse,
} from '../types/account'

// =====================================================
// 1. VALIDAZIONE DEGLI OGGETTI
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

// =====================================================
// 2. VALIDAZIONE DEI NUMERI INTERI
// =====================================================

function isNonNegativeInteger(
  value: unknown,
): value is number {
  return (
    typeof value === 'number' &&
    Number.isSafeInteger(value) &&
    value >= 0
  )
}

// =====================================================
// 3. VALIDAZIONE DEL CODICE VALUTA
// =====================================================

function isCurrencyCode(
  value: unknown,
): value is string {
  return (
    typeof value === 'string' &&
    value.length === 3 &&
    /^[A-Z]{3}$/.test(value)
  )
}

// =====================================================
// 4. VALIDAZIONE DELLE STRINGHE
// =====================================================

function isNonEmptyString(
  value: unknown,
): value is string {
  return (
    typeof value === 'string' &&
    value.trim().length > 0
  )
}

// =====================================================
// 5. VALIDAZIONE DEGLI UUID
// =====================================================

function isUuid(
  value: unknown,
): value is string {
  return (
    typeof value === 'string' &&
    value.length === 36 &&
    /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
      .test(value)
  )
}

// =====================================================
// 6. VALIDAZIONE DEL SALDO PER VALUTA
// =====================================================

function isCurrencyBalance(
  value: unknown,
): value is CurrencyBalanceResponse {
  if (!isRecord(value)) {
    return false
  }

  return (
    isCurrencyCode(value.currency) &&
    isNonNegativeInteger(value.accounts) &&
    value.accounts > 0 &&
    typeof value.totalBalance === 'number' &&
    Number.isFinite(value.totalBalance)
  )
}

// =====================================================
// 7. VALIDAZIONE DEL RIEPILOGO BANCARIO
// =====================================================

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

  const currencies = new Set<string>()

  let remainingAccounts = accountsCount

  for (const balance of balancesByCurrency) {
    if (currencies.has(balance.currency)) {
      throw new ApiError(
        'INVALID_RESPONSE',
        'Il riepilogo contiene valute duplicate.',
      )
    }

    currencies.add(balance.currency)

    remainingAccounts -= balance.accounts

    if (remainingAccounts < 0) {
      throw new ApiError(
        'INVALID_RESPONSE',
        'Il numero dei conti per valuta non è coerente.',
      )
    }
  }

  if (remainingAccounts !== 0) {
    throw new ApiError(
      'INVALID_RESPONSE',
      'Il numero dei conti per valuta non è coerente.',
    )
  }

  return {
    accountsCount,
    activeAccounts,
    balancesByCurrency,
  }
}

// =====================================================
// 8. RECUPERO DEL RIEPILOGO DAL BACKEND
// =====================================================

export async function getCustomerSummary(
  signal?: AbortSignal,
): Promise<CustomerSummaryResponse> {
  const data = await apiGetJson(
    '/api/me/summary',
    signal,
  )

  return parseCustomerSummary(data)
}

// =====================================================
// 9. VALIDAZIONE DELLO STATO DEL CONTO
// =====================================================

function isAccountStatus(
  value: unknown,
): value is 'ACTIVE' | 'BLOCKED' | 'CLOSED' {
  return (
    value === 'ACTIVE' ||
    value === 'BLOCKED' ||
    value === 'CLOSED'
  )
}

// =====================================================
// 10. VALIDAZIONE DEL SINGOLO CONTO
// =====================================================

function isAccountResponse(
  value: unknown,
): value is AccountResponse {
  if (!isRecord(value)) {
    return false
  }

  return (
    isUuid(value.id) &&
    isUuid(value.customerId) &&
    isNonEmptyString(value.iban) &&
    isNonEmptyString(value.accountType) &&
    isCurrencyCode(value.currency) &&
    typeof value.balance === 'number' &&
    Number.isFinite(value.balance) &&
    isAccountStatus(value.status)
  )
}

// =====================================================
// 11. VALIDAZIONE DELL'ELENCO DEI CONTI
// =====================================================

export function parseCustomerAccounts(
  data: unknown,
  expectedCustomerId: string,
): AccountResponse[] {
  if (
    !isUuid(expectedCustomerId) ||
    !Array.isArray(data) ||
    !data.every(isAccountResponse)
  ) {
    throw new ApiError(
      'INVALID_RESPONSE',
      'L’elenco dei conti contiene dati non validi.',
    )
  }

  const accountIds = new Set<string>()

  for (const account of data) {
    if (
      account.customerId.toLowerCase() !==
      expectedCustomerId.toLowerCase()
    ) {
      throw new ApiError(
        'INVALID_RESPONSE',
        'L’elenco dei conti non è coerente con il cliente autenticato.',
      )
    }

    const normalizedId =
      account.id.toLowerCase()

    if (accountIds.has(normalizedId)) {
      throw new ApiError(
        'INVALID_RESPONSE',
        'L’elenco contiene conti duplicati.',
      )
    }

    accountIds.add(normalizedId)
  }

  return data.map((account) => ({
    id: account.id,
    customerId: account.customerId,
    iban: account.iban,
    accountType: account.accountType,
    currency: account.currency,
    balance: account.balance,
    status: account.status,
  }))
}

// =====================================================
// 12. RECUPERO DEI CONTI DAL BACKEND
// =====================================================

export async function getCustomerAccounts(
  customerId: string,
  signal?: AbortSignal,
): Promise<AccountResponse[]> {
  const data = await apiGetJson(
    '/api/me/accounts',
    signal,
  )

  return parseCustomerAccounts(
    data,
    customerId,
  )
}

// =====================================================
// 13. VALIDAZIONE DELLA TIPOLOGIA DI MOVIMENTO
// =====================================================

function isTransactionType(
  value: unknown,
): value is
  | 'DEPOSIT'
  | 'WITHDRAWAL'
  | 'TRANSFER_IN'
  | 'TRANSFER_OUT' {
  return (
    value === 'DEPOSIT' ||
    value === 'WITHDRAWAL' ||
    value === 'TRANSFER_IN' ||
    value === 'TRANSFER_OUT'
  )
}

// =====================================================
// 14. VALIDAZIONE DELLA DATA DEL MOVIMENTO
// =====================================================

function isTransactionDate(
  value: unknown,
): value is string {
  if (typeof value !== 'string') {
    return false
  }

  const isoDatePattern =
    /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,9})?(?:Z|[+-]\d{2}:\d{2})$/

  return (
    isoDatePattern.test(value) &&
    Number.isFinite(Date.parse(value))
  )
}

// =====================================================
// 15. COERENZA DELL'IDENTIFICATIVO DEL BONIFICO
// =====================================================

function isValidTransferReference(
  type: string,
  transferId: unknown,
): boolean {
  if (
    type === 'TRANSFER_IN' ||
    type === 'TRANSFER_OUT'
  ) {
    return isUuid(transferId)
  }

  return transferId === null
}

// =====================================================
// 16. VALIDAZIONE DEL SINGOLO MOVIMENTO
// =====================================================

function isCustomerTransaction(
  value: unknown,
): value is CustomerTransactionResponse {
  if (!isRecord(value)) {
    return false
  }

  return (
    isUuid(value.transactionId) &&
    isUuid(value.accountId) &&
    isNonEmptyString(value.iban) &&
    isTransactionType(value.type) &&
    typeof value.amount === 'number' &&
    Number.isFinite(value.amount) &&
    value.amount > 0 &&
    typeof value.balanceAfter === 'number' &&
    Number.isFinite(value.balanceAfter) &&
    isTransactionDate(value.createdAt) &&
    isValidTransferReference(
      value.type,
      value.transferId,
    )
  )
}

// =====================================================
// 17. VALIDAZIONE DEI PARAMETRI DI PAGINAZIONE
// =====================================================

function isValidPagination(
  page: unknown,
  size: unknown,
): boolean {
  return (
    isNonNegativeInteger(page) &&
    page <= 10000 &&
    isNonNegativeInteger(size) &&
    size >= 1 &&
    size <= 100
  )
}

// =====================================================
// 18. VALIDAZIONE DELLA RISPOSTA PAGINATA
// =====================================================

export function parseCustomerTransactions(
  data: unknown,
  expectedPage: number,
  expectedSize: number,
): CustomerTransactionsResponse {
  if (!isRecord(data)) {
    throw new ApiError(
      'INVALID_RESPONSE',
      'La risposta dei movimenti non è valida.',
    )
  }

  const transactions = data.transactions
  const page = data.page
  const size = data.size
  const totalElements = data.totalElements
  const totalPages = data.totalPages

  if (
    !Array.isArray(transactions) ||
    !transactions.every(isCustomerTransaction) ||
    !isNonNegativeInteger(page) ||
    !isNonNegativeInteger(size) ||
    !isNonNegativeInteger(totalElements) ||
    !isNonNegativeInteger(totalPages)
  ) {
    throw new ApiError(
      'INVALID_RESPONSE',
      'Lo storico contiene dati non validi.',
    )
  }

  if (
    !isValidPagination(page, size) ||
    page !== expectedPage ||
    size !== expectedSize
  ) {
    throw new ApiError(
      'INVALID_RESPONSE',
      'La paginazione dei movimenti non è coerente.',
    )
  }

  if (
    transactions.length > size ||
    transactions.length > totalElements ||
    totalPages !== Math.ceil(totalElements / size)
  ) {
    throw new ApiError(
      'INVALID_RESPONSE',
      'I conteggi dei movimenti non sono coerenti.',
    )
  }

  const transactionIds = new Set<string>()

  for (const transaction of transactions) {
    const normalizedId =
      transaction.transactionId.toLowerCase()

    if (transactionIds.has(normalizedId)) {
      throw new ApiError(
        'INVALID_RESPONSE',
        'Lo storico contiene movimenti duplicati.',
      )
    }

    transactionIds.add(normalizedId)
  }

  return {
    transactions: transactions.map(
      (transaction) => ({
        transactionId: transaction.transactionId,
        accountId: transaction.accountId,
        iban: transaction.iban,
        type: transaction.type,
        amount: transaction.amount,
        balanceAfter: transaction.balanceAfter,
        createdAt: transaction.createdAt,
        transferId: transaction.transferId,
      }),
    ),
    page,
    size,
    totalElements,
    totalPages,
  }
}

// =====================================================
// 19. RECUPERO DEI MOVIMENTI DAL BACKEND
// =====================================================

export async function getCustomerTransactions(
  page = 0,
  size = 20,
  signal?: AbortSignal,
): Promise<CustomerTransactionsResponse> {
  if (!isValidPagination(page, size)) {
    throw new RangeError(
      'Parametri di paginazione non validi.',
    )
  }

  const params = new URLSearchParams({
    page: String(page),
    size: String(size),
  })

  const data = await apiGetJson(
    `/api/me/transactions?${params.toString()}`,
    signal,
  )

  return parseCustomerTransactions(
    data,
    page,
    size,
  )
}
