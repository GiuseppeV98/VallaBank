import { Route, Routes } from 'react-router'

import MainLayout from './layouts/MainLayout'

import HomePage from './pages/HomePage'
import AccountsPage from './pages/AccountsPage'
import TransactionsPage from './pages/TransactionsPage'
import TransfersPage from './pages/TransfersPage'
import ProfilePage from './pages/ProfilePage'
import NotFoundPage from './pages/NotFoundPage'

import './App.css'

function App() {
  return (
    <Routes>
      <Route path="/" element={<MainLayout />}>
        <Route
          index
          element={<HomePage />}
        />

        <Route
          path="accounts"
          element={<AccountsPage />}
        />

        <Route
          path="transactions"
          element={<TransactionsPage />}
        />

        <Route
          path="transfers"
          element={<TransfersPage />}
        />

        <Route
          path="profile"
          element={<ProfilePage />}
        />

        <Route
          path="*"
          element={<NotFoundPage />}
        />
      </Route>
    </Routes>
  )
}

export default App
