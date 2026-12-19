import { useAuth } from '../auth/AuthContext'

import './HeaderSessionControls.css'

// =====================================================
// 1. CONTROLLI DELLA SESSIONE
// =====================================================

function HeaderSessionControls() {
  const {
    state,
    signOut,
  } = useAuth()

  if (state.status !== 'authenticated') {
    return null
  }

  const { customer } = state

  // ===================================================
  // 2. LOGOUT
  // ===================================================

  function handleLogout(): void {
    void signOut()
  }

  // ===================================================
  // 3. INTERFACCIA GRAFICA
  // ===================================================

  return (
    <div className="header-session">
      <div className="header-customer">
        <p className="header-customer-name">
          {customer.firstName} {customer.lastName}
        </p>

        <p className="header-customer-subtitle">
          Area personale
        </p>
      </div>

      <button
        className="header-logout-button"
        type="button"
        onClick={handleLogout}
      >
        Esci
      </button>
    </div>
  )
}

export default HeaderSessionControls