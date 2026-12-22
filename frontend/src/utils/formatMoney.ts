// =====================================================
// FORMATTAZIONE DEGLI IMPORTI MONETARI
// =====================================================

export function formatBalance(
  amount: number,
  currency: string,
  signDisplay: 'auto' | 'always' = 'auto',
): string {
  // Limite prudenziale per la rappresentazione
  // di importi con precisione al centesimo.

  if (Math.abs(amount) >= 2 ** 46) {
    return 'Importo non visualizzabile con precisione'
  }

  return new Intl.NumberFormat('it-IT', {
    style: 'currency',
    currency,
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
    useGrouping: true,
    signDisplay,
  }).format(amount)
}