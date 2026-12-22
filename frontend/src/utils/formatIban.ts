// =====================================================
// OSCURAMENTO PARZIALE DELL'IBAN
// =====================================================

export function maskIban(iban: string): string {
  const normalizedIban =
    iban.replace(/\s/g, '')

  if (normalizedIban.length <= 4) {
    return 'IBAN non disponibile'
  }

  return `•••• ${normalizedIban.slice(-4)}`
}