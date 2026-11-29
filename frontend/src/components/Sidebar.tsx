import { NavLink } from 'react-router'

const navigationItems = [
  {
    label: 'Panoramica',
    path: '/',
    end: true,
  },
  {
    label: 'I miei conti',
    path: '/accounts',
    end: false,
  },
  {
    label: 'Movimenti',
    path: '/transactions',
    end: false,
  },
  {
    label: 'Bonifici',
    path: '/transfers',
    end: false,
  },
  {
    label: 'Il mio profilo',
    path: '/profile',
    end: false,
  },
]

function Sidebar() {
  return (
    <aside className="app-sidebar">
      <div className="sidebar-content">
        <p className="sidebar-title">
          Area personale
        </p>

        <nav
          className="sidebar-navigation"
          aria-label="Navigazione principale"
        >
          {navigationItems.map((item) => (
            <NavLink
              key={item.path}
              to={item.path}
              end={item.end}
              className="sidebar-link"
            >
              {item.label}
            </NavLink>
          ))}
        </nav>
      </div>

      <div className="sidebar-bottom">
        <span className="demo-indicator"></span>
        Ambiente demo
      </div>
    </aside>
  )
}

export default Sidebar
