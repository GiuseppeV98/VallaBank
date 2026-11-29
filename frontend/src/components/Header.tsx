import { Link } from 'react-router'

function Header() {
  return (
    <header className="app-header">
      <div className="header-content">
        <Link to="/" className="brand">
          VallaBank
        </Link>

        <span className="brand-subtitle">
          Digital Banking
        </span>
      </div>
    </header>
  )
}

export default Header
