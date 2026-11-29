function TransfersPage() {
  return (
    <section className="welcome-card">
      <span className="eyebrow">
        Operazioni bancarie
      </span>

      <h1>Bonifici</h1>

      <p className="welcome-description">
        Trasferisci denaro tra i conti dimostrativi
        disponibili in VallaBank.
      </p>

      <div className="features-grid">
        <article className="feature-card">
          <h2>Nuovo bonifico</h2>
          <p>
            Seleziona il conto di origine, il destinatario
            e l'importo da trasferire.
          </p>
        </article>

        <article className="feature-card">
          <h2>Storico bonifici</h2>
          <p>
            Consulta i movimenti relativi ai bonifici
            ricevuti ed effettuati.
          </p>
        </article>
      </div>

      <p className="demo-notice">
        L'esecuzione dei bonifici non è ancora disponibile
        nel frontend.
      </p>
    </section>
  )
}

export default TransfersPage
