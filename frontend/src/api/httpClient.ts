import { ApiError, getHttpErrorMessage } from './ApiError'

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

export async function apiGet(
  path: string,
  signal?: AbortSignal,
): Promise<Response> {
  const url = validateApiPath(path)

  let response: Response

  try {
    response = await fetch(url.pathname + url.search, {
      method: 'GET',

      headers: {
        Accept: 'application/json',
      },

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
    throw new ApiError(
      'HTTP',
      getHttpErrorMessage(response.status),
      response.status,
    )
  }

  return response
}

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
