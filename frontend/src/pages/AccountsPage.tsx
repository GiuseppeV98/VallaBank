function AccountsPage() {
  return (
    <section className="welcome-card">
      <span className="eyebrow">
        Area personale
      </span>

      <h1>I miei conti</h1>

      <p className="welcome-description">
        In questa sezione potrai consultare e gestire
        i tuoi conti bancari VallaBank.
      </p>

      <div className="features-grid">
        <article className="feature-card">
          <h2>Conti correnti</h2>
          <p>Consulta i tuoi conti e i relativi saldi.</p>
        </article>

        <article className="feature-card">
          <h2>Apertura conto</h2>
          <p>Apri un nuovo conto bancario dimostrativo.</p>
        </article>
      </div>

      <p className="demo-notice">
        Funzionalità non ancora collegate al backend.
      </p>
    </section>
  )
}

export default AccountsPage