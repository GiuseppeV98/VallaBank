export interface AccountResponse {
  id: string
  customerId: string
  iban: string
  accountType: string
  currency: string
  balance: number
  status: string
}

export interface AccountStatusEventResponse {
  id: number
  oldStatus: string
  newStatus: string
  occurredAt: string
}

export interface AccountStatusHistoryResponse {
  events: AccountStatusEventResponse[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface AccountReconciliationResponse {
  accountId: string
  currency: string
  accountStatus: string
  movementCount: number
  totalCredits: number
  totalDebits: number
  calculatedBalance: number
  recordedBalance: number
  difference: number
  consistent: boolean
}
