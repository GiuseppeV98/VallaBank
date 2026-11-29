function TransactionsPage() {
  return (
    <section className="welcome-card">
      <span className="eyebrow">
        Operazioni bancarie
      </span>

      <h1>Movimenti</h1>

      <p className="welcome-description">
        Consulta lo storico delle operazioni effettuate
        sui tuoi conti bancari.
      </p>

      <div className="features-grid">
        <article className="feature-card">
          <h2>Entrate</h2>
          <p>
            Consulta i depositi e i bonifici ricevuti.
          </p>
        </article>

        <article className="feature-card">
          <h2>Uscite</h2>
          <p>
            Consulta i prelievi e i bonifici effettuati.
          </p>
        </article>
      </div>

      <p className="demo-notice">
        Lo storico dei movimenti non è ancora collegato
        al backend.
      </p>
    </section>
  )
}

export default TransactionsPage
