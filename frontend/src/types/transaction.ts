export interface TransactionItemResponse {
  transactionId: string
  type: string
  amount: number
  balanceAfter: number
  createdAt: string
  transferId: string | null
}

export interface TransactionListResponse<T> {
  transactions: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface TransactionHistoryResponse
  extends TransactionListResponse<TransactionItemResponse> {
  accountId: string
}

export interface DepositResponse {
  transactionId: string
  accountId: string
  type: string
  amount: number
  balanceAfter: number
  createdAt: string
}

export type WithdrawalResponse = DepositResponse
