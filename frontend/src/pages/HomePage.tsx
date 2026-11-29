import { Link } from 'react-router'

import CustomerSummaryPanel
  from '../components/CustomerSummaryPanel'

interface HomeFeature {
  title: string
  description: string
  path: string
}

const features: HomeFeature[] = [
  {
    title: 'Conti bancari',
    description: 'Consulta e gestisci i tuoi conti.',
    path: '/accounts',
  },
  {
    title: 'Bonifici',
    description: 'Trasferisci denaro tra conti.',
    path: '/transfers',
  },
  {
    title: 'Movimenti',
    description: 'Consulta lo storico delle operazioni.',
    path: '/transactions',
  },
  {
    title: 'Sicurezza',
    description: 'Gestisci la sicurezza del tuo profilo.',
    path: '/profile',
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

      <CustomerSummaryPanel />

      <div className="features-grid">
        {features.map((feature) => (
          <Link
            key={feature.path}
            to={feature.path}
            className="feature-card feature-link"
          >
            <h2>{feature.title}</h2>

            <p>{feature.description}</p>

            <span
              className="feature-action"
              aria-hidden="true"
            >
              Accedi &rarr;
            </span>
          </Link>
        ))}
      </div>

      <p className="demo-notice">
        Progetto dimostrativo — Nessuna operazione bancaria reale.
      </p>
    </section>
  )
}

export default HomePage
