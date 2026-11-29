function ProfilePage() {
  return (
    <section className="welcome-card">
      <span className="eyebrow">
        Impostazioni personali
      </span>

      <h1>Il mio profilo</h1>

      <p className="welcome-description">
        Consulta le tue informazioni personali e
        gestisci la sicurezza del tuo accesso.
      </p>

      <div className="features-grid">
        <article className="feature-card">
          <h2>Dati personali</h2>
          <p>
            Consulta il tuo nome, cognome e indirizzo email.
          </p>
        </article>

        <article className="feature-card">
          <h2>Sicurezza</h2>
          <p>
            Gestisci la password del tuo account VallaBank.
          </p>
        </article>
      </div>

      <p className="demo-notice">
        Le informazioni personali saranno disponibili
        dopo l'integrazione dell'autenticazione.
      </p>
    </section>
  )
}

export default ProfilePage
