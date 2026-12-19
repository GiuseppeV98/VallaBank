import {
  Route,
  Routes,
} from 'react-router'

import ProtectedRoute from './auth/ProtectedRoute'

import MainLayout from './layouts/MainLayout'

import HomePage from './pages/HomePage'
import AccountsPage from './pages/AccountsPage'
import TransactionsPage from './pages/TransactionsPage'
import TransfersPage from './pages/TransfersPage'
import ProfilePage from './pages/ProfilePage'
import NotFoundPage from './pages/NotFoundPage'
import LoginPage from './pages/LoginPage'
import RegisterPage from './pages/RegisterPage'

import './App.css'

function App() {
  return (
    <Routes>

      {/* =====================================
          PAGINE PUBBLICHE
          ===================================== */}

      <Route
        path="/login"
        element={<LoginPage />}
      />

      <Route
        path="/register"
        element={<RegisterPage />}
      />

      {/* =====================================
          PROTEZIONE DELL'AREA BANCARIA
          ===================================== */}

      <Route element={<ProtectedRoute />}>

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

      </Route>

    </Routes>
  )
}

export default App