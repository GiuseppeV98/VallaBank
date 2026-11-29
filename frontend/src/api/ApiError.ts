export type ApiErrorKind =
  | 'HTTP'
  | 'NETWORK'
  | 'INVALID_RESPONSE'
  | 'INVALID_PATH'

export class ApiError extends Error {
  readonly kind: ApiErrorKind
  readonly status: number | null

  constructor(
    kind: ApiErrorKind,
    message: string,
    status: number | null = null,
  ) {
    super(message)

    this.name = 'ApiError'
    this.kind = kind
    this.status = status
  }
}

export function getHttpErrorMessage(status: number): string {
  switch (status) {
    case 400:
      return 'La richiesta contiene dati non validi.'

    case 401:
      return 'Autenticazione necessaria o non valida.'

    case 403:
      return 'Non sei autorizzato a eseguire questa operazione.'

    case 404:
      return 'La risorsa richiesta non è stata trovata.'

    case 409:
      return 'L’operazione è in conflitto con lo stato attuale della risorsa.'

    case 422:
      return 'I dati della richiesta non possono essere elaborati.'

    case 429:
      return 'Troppe richieste. Riprova tra poco.'

    default:
      if (status >= 500) {
        return 'Si è verificato un problema sul server.'
      }

      return `Richiesta non riuscita (HTTP ${status}).`
  }
}
