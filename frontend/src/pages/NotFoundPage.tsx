import { Link } from 'react-router'

function NotFoundPage() {
  return (
    <section className="welcome-card">
      <span className="eyebrow">
        Errore 404
      </span>

      <h1>Pagina non trovata</h1>

      <p className="welcome-description">
        La pagina richiesta non esiste oppure
        non è più disponibile.
      </p>

      <Link to="/" className="primary-link">
        Torna alla panoramica
      </Link>
    </section>
  )
}

export default NotFoundPage