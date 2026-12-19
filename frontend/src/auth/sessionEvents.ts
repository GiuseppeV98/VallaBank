// =====================================================
// 1. TIPO DEL LISTENER
// =====================================================

type SessionUnauthorizedListener = () => void

// =====================================================
// 2. LISTENER ATTUALMENTE REGISTRATO
// =====================================================

let currentListener:
  SessionUnauthorizedListener | null = null

// =====================================================
// 3. REGISTRAZIONE DEL LISTENER
// =====================================================

export function subscribeToSessionUnauthorized(
  listener: SessionUnauthorizedListener,
): () => void {
  currentListener = listener

  return () => {
    if (currentListener === listener) {
      currentListener = null
    }
  }
}

// =====================================================
// 4. ACQUISIZIONE DEL LISTENER
// =====================================================

export function captureSessionUnauthorized():
  SessionUnauthorizedListener | null {
  const listener = currentListener

  if (listener === null) {
    return null
  }

  return () => {
    // Una vecchia richiesta non deve notificare
    // un listener appartenente a uno stato successivo.

    if (currentListener === listener) {
      listener()
    }
  }
}