
import { Link } from 'react-router'

import { useAuth } from '../auth/AuthContext'

import {
  useCustomerAccounts,
} from '../hooks/useCustomerAccounts'

import CustomerSummaryPanel
  from '../components/CustomerSummaryPanel'

import CustomerAccountsPanel
  from '../components/CustomerAccountsPanel'

import CustomerTransactionsPanel
  from '../components/CustomerTransactionsPanel'

import type {
  CustomerProfileResponse,
} from '../types/customer'

import './Dashboard.css'

// =====================================================
// 1. COLLEGAMENTI ALLE FUNZIONALITÀ BANCARIE
// =====================================================

interface HomeFeature {
  title: string
  description: string
  path: string
}

const features: HomeFeature[] = [
  {
    title: 'I miei conti',
    description: 'Consulta i tuoi conti bancari.',
    path: '/accounts',
  },
  {
    title: 'Bonifici',
    description: 'Accedi alla sezione bonifici.',
    path: '/transfers',
  },
  {
    title: 'Movimenti',
    description: 'Consulta le tue operazioni.',
    path: '/transactions',
  },
  {
    title: 'Il mio profilo',
    description: 'Gestisci la tua area personale.',
    path: '/profile',
  },
]

// =====================================================
// 2. PROPRIETÀ DELLA DASHBOARD AUTENTICATA
// =====================================================

interface DashboardContentProps {
  customer: CustomerProfileResponse
}

// =====================================================
// 3. CONTENUTO DELLA DASHBOARD
// =====================================================

function DashboardContent({
  customer,
}: DashboardContentProps) {
  const accounts =
    useCustomerAccounts(customer.id)

  return (
    <section
      className="dashboard"
      aria-labelledby="dashboard-title"
    >
      <header className="dashboard-heading">
        <span className="eyebrow">
          La tua banca digitale
        </span>

        <h1 id="dashboard-title">
          Bentornato, {customer.firstName}
        </h1>

        <p>
          Ecco la panoramica della tua
          situazione bancaria.
        </p>
      </header>

      <CustomerSummaryPanel />

      <section
        className="dashboard-actions"
        aria-labelledby="dashboard-actions-title"
      >
        <h2 id="dashboard-actions-title">
          Operazioni rapide
        </h2>

        <div className="dashboard-actions-grid">
          {features.map((feature) => (
            <Link
              key={feature.path}
              to={feature.path}
              className="dashboard-action"
            >
              <div className="dashboard-action-heading">
                <h3>{feature.title}</h3>

                <span aria-hidden="true">
                  &rarr;
                </span>
              </div>

              <p>{feature.description}</p>
            </Link>
          ))}
        </div>
      </section>

      <div className="dashboard-panels">
        <CustomerAccountsPanel
          state={accounts.state}
          onReload={accounts.reload}
        />

        <CustomerTransactionsPanel
          accountsState={accounts.state}
        />
      </div>

      <p className="dashboard-notice">
        Progetto dimostrativo —
        Nessuna operazione bancaria reale.
      </p>
    </section>
  )
}

// =====================================================
// 4. HOMEPAGE PROTETTA
// =====================================================

function HomePage() {
  const { state } = useAuth()

  if (state.status !== 'authenticated') {
    return null
  }

  return (
    <DashboardContent
      key={state.customer.id}
      customer={state.customer}
    />
  )
}

export default HomePage
