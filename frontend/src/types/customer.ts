import type {
  TransactionItemResponse,
  TransactionListResponse,
} from './transaction'

export interface CustomerProfileResponse {
  id: string
  firstName: string
  lastName: string
  email: string
}

export interface CurrencyBalanceResponse {
  currency: string
  accounts: number
  totalBalance: number
}

export interface CustomerSummaryResponse {
  accountsCount: number
  activeAccounts: number
  balancesByCurrency: CurrencyBalanceResponse[]
}

export interface CustomerTransactionResponse
  extends TransactionItemResponse {
  accountId: string
  iban: string
}

export interface CustomerTransactionsResponse
  extends TransactionListResponse<CustomerTransactionResponse> {}
