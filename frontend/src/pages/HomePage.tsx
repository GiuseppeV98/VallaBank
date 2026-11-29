const features = [
  {
    title: 'Conti bancari',
    description: 'Consulta e gestisci i tuoi conti.',
  },
  {
    title: 'Bonifici',
    description: 'Trasferisci denaro tra conti.',
  },
  {
    title: 'Movimenti',
    description: 'Consulta lo storico delle operazioni.',
  },
  {
    title: 'Sicurezza',
    description: 'Gestisci la sicurezza del tuo profilo.',
  },
]

function HomePage() {
  return (
    <section className="welcome-card">
      <span className="eyebrow">
        La tua banca digitale
      </span>

      <h1>Benvenuto in VallaBank</h1>

      <p className="welcome-description">
        Gestisci i tuoi conti, consulta i movimenti ed effettua
        operazioni bancarie in un unico spazio.
      </p>

      <div className="features-grid">
        {features.map((feature) => (
          <article
            className="feature-card"
            key={feature.title}
          >
            <h2>{feature.title}</h2>
            <p>{feature.description}</p>
          </article>
        ))}
      </div>

      <p className="demo-notice">
        Progetto dimostrativo — Nessuna operazione bancaria reale.
      </p>
    </section>
  )
}

export default HomePage
