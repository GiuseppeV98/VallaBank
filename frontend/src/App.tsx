import HomePage from './pages/HomePage'
import './App.css'

function App() {
  return (
    <div className="app">
      <header className="app-header">
        <div className="header-content">
          <span className="brand">VallaBank</span>
          <span className="brand-subtitle">Digital Banking</span>
        </div>
      </header>

      <main className="app-main">
        <HomePage />
      </main>

      <footer className="app-footer">
        VallaBank — Digital Banking
      </footer>
    </div>
  )
}

export default App
